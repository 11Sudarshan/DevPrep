package com.devprep.service;

import com.devprep.client.GroqClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import io.qdrant.client.grpc.JsonWithInt.Value;
import io.qdrant.client.grpc.Points.ScoredPoint;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class InterviewSessionService {

    private static final Logger log = LoggerFactory.getLogger(InterviewSessionService.class);
    private static final String COLLECTION_NAME = "devprep_knowledge";

    private final QdrantService qdrantService;
    private final EmbeddingService embeddingService;
    private final EvaluationService evaluationService;
    private final GroqClient groqClient;
    private final ObjectMapper objectMapper;

    private final Map<String, InterviewSession> sessionStore = new ConcurrentHashMap<>();
    private List<KnowledgeBaseSeeder.ConceptSeed> fallbackConcepts = new ArrayList<>();

    public InterviewSessionService(QdrantService qdrantService, EmbeddingService embeddingService,
                                   EvaluationService evaluationService, GroqClient groqClient, 
                                   ObjectMapper objectMapper) {
        this.qdrantService = qdrantService;
        this.embeddingService = embeddingService;
        this.evaluationService = evaluationService;
        this.groqClient = groqClient;
        this.objectMapper = objectMapper;
        loadFallbackConcepts();
    }

    private void loadFallbackConcepts() {
        try (java.io.InputStream inputStream = getClass().getResourceAsStream("/knowledge_base.json")) {
            if (inputStream != null) {
                this.fallbackConcepts = objectMapper.readValue(inputStream, new com.fasterxml.jackson.core.type.TypeReference<List<KnowledgeBaseSeeder.ConceptSeed>>() {});
                log.info("Loaded {} fallback concepts for local question generation.", fallbackConcepts.size());
            }
        } catch (Exception e) {
            log.error("Failed to load fallback concepts in InterviewSessionService: {}", e.getMessage());
        }
    }

    /**
     * Starts an interview session by generating 5 questions based on the candidate's skills and RAG context.
     */
    public InterviewSession startSession(List<String> skills) {
        String sessionId = UUID.randomUUID().toString();
        log.info("Starting new interview session {} for skills: {}", sessionId, skills);

        List<String> questions = generateQuestionsForSkills(skills);
        
        InterviewSession session = new InterviewSession();
        session.setSessionId(sessionId);
        session.setSkills(skills);
        session.setQuestions(questions);
        session.setCurrentQuestionIndex(0);
        session.setCompleted(false);

        sessionStore.put(sessionId, session);
        return session;
    }

    /**
     * Gets the current session by ID.
     */
    public InterviewSession getSession(String sessionId) {
        InterviewSession session = sessionStore.get(sessionId);
        if (session == null) {
            throw new IllegalArgumentException("Session ID " + sessionId + " does not exist.");
        }
        return session;
    }

    /**
     * Processes candidate's answer to the current question, evaluates it, and advances index.
     */
    public AnswerSubmissionResponse submitAnswer(String sessionId, String answer) {
        InterviewSession session = getSession(sessionId);
        if (session.isCompleted()) {
            throw new IllegalStateException("This interview session has already been completed.");
        }

        int currentIndex = session.getCurrentQuestionIndex();
        String currentQuestion = session.getQuestions().get(currentIndex);

        log.info("Session {} - Evaluating answer for question index {}", sessionId, currentIndex);
        EvaluationService.EvaluationResult evalResult = evaluationService.evaluateAnswer(currentQuestion, answer);

        AnswerEvaluation eval = new AnswerEvaluation();
        eval.setQuestion(currentQuestion);
        eval.setUserAnswer(answer);
        eval.setScore(evalResult.getScore());
        eval.setMissingTopics(evalResult.getMissingTopics());
        eval.setImprovements(evalResult.getImprovements());
        eval.setFeedback(evalResult.getFeedback());
        eval.setCorrectAnswer(evalResult.getCorrectAnswer());

        session.getEvaluations().add(eval);
        
        // Advance to next question
        int nextIndex = currentIndex + 1;
        session.setCurrentQuestionIndex(nextIndex);

        AnswerSubmissionResponse response = new AnswerSubmissionResponse();
        response.setScore(eval.getScore());
        response.setMissingTopics(eval.getMissingTopics());
        response.setImprovements(eval.getImprovements());
        response.setFeedback(eval.getFeedback());
        response.setCorrectAnswer(eval.getCorrectAnswer());

        if (nextIndex >= session.getQuestions().size()) {
            session.setCompleted(true);
            response.setNextQuestion(null);
            log.info("Session {} - All questions answered. Interview complete.", sessionId);
        } else {
            response.setNextQuestion(session.getQuestions().get(nextIndex));
        }

        return response;
    }

    /**
     * Compiles and retrieves the final feedback report.
     */
    public FeedbackReport getFeedbackReport(String sessionId) {
        InterviewSession session = getSession(sessionId);
        if (session.getEvaluations().isEmpty()) {
            throw new IllegalStateException("Cannot compile report for a session with no answers.");
        }

        log.info("Session {} - Compiling final feedback report", sessionId);

        double totalScore = 0;
        for (AnswerEvaluation eval : session.getEvaluations()) {
            totalScore += eval.getScore();
        }
        double overallScore = totalScore / session.getEvaluations().size();
        session.setOverallScore(overallScore);

        // Compile history to ask Groq for insights on weak topics and a learning plan
        StringBuilder historyBuilder = new StringBuilder();
        for (int i = 0; i < session.getEvaluations().size(); i++) {
            AnswerEvaluation eval = session.getEvaluations().get(i);
            historyBuilder.append("Q").append(i+1).append(": ").append(eval.getQuestion()).append("\n");
            historyBuilder.append("Candidate Answer: ").append(eval.getUserAnswer()).append("\n");
            historyBuilder.append("Score: ").append(eval.getScore()).append("/10\n");
            historyBuilder.append("Feedback: ").append(eval.getFeedback()).append("\n");
            historyBuilder.append("Missing Topics: ").append(String.join(", ", eval.getMissingTopics())).append("\n\n");
        }

        String systemPrompt = """
                You are a senior technical mentor compiling an interview preparation report.
                Analyze the candidate's performance across the mock interview.
                Provide a summary report which must include:
                1. A listing of weak topics/areas where the candidate missed details or scored poorly.
                2. A personalized study and action plan with concrete concepts, topics, and suggestions to read up on.
                
                Respond with a RAW JSON object ONLY.
                Do not include markdown code block syntax (like ```json), explanations, or conversational text.
                The JSON must strictly conform to this schema:
                {
                  "weakTopics": ["topic1", "topic2", ...],
                  "personalizedPlan": "detailed action plan written in Markdown format, with bullet points, resource recommendations, and practice tips."
                }
                """;

        String userPrompt = "Performance logs:\n\n" + historyBuilder.toString();

        List<String> weakTopics = new ArrayList<>();
        String personalizedPlan = "Practice coding core exercises and review missing database and system components.";

        try {
            String llmResponse = groqClient.callChatCompletion(systemPrompt, userPrompt, 0.3);
            String cleanJson = llmResponse.trim();
            if (cleanJson.startsWith("```")) {
                cleanJson = cleanJson.replaceAll("```json", "").replaceAll("```", "").trim();
            }
            JsonNode root = objectMapper.readTree(cleanJson);
            
            JsonNode weakNode = root.path("weakTopics");
            if (weakNode.isArray()) {
                for (JsonNode item : weakNode) {
                    weakTopics.add(item.asText());
                }
            }
            personalizedPlan = root.path("personalizedPlan").asText(personalizedPlan);
        } catch (Exception e) {
            log.error("Failed to generate personalized plan via LLM. Using fallback. Error: {}", e.getMessage());
            // Basic fallback based on low scores
            for (AnswerEvaluation eval : session.getEvaluations()) {
                if (eval.getScore() < 7) {
                    weakTopics.addAll(eval.getMissingTopics());
                }
            }
        }

        FeedbackReport report = new FeedbackReport();
        report.setSessionId(sessionId);
        report.setOverallScore(overallScore);
        report.setEvaluations(session.getEvaluations());
        report.setWeakTopics(weakTopics.stream().distinct().toList());
        report.setPersonalizedPlan(personalizedPlan);

        return report;
    }

    private List<String> generateQuestionsForSkills(List<String> skills) {
        String skillsText = String.join(", ", skills);
        String contextText = retrieveContextForSkills(skillsText);

        String systemPrompt = """
                You are a senior technical interviewer.
                Generate exactly 5 interview questions based on the candidate's skills and the provided reference contexts.
                
                Create a structured progression:
                - Questions 1 & 2: Beginner concepts (definition, core rules)
                - Questions 3 & 4: Intermediate concepts (implementation, application logic)
                - Question 5: Advanced concept (system architecture, trade-offs, debugging, internals)
                
                Respond with a RAW JSON array of strings ONLY.
                Do not include markdown code block syntax (like ```json), explanations, or conversational text.
                Example output:
                [
                  "Explain HashMap working principles in Java.",
                  "What is dependency injection?",
                  "Compare join queries and subqueries in SQL.",
                  "Explain how transactional rollback works in Spring Boot.",
                  "Design a caching strategy to resolve cache stampede."
                ]
                """;

        String userPrompt = String.format("""
                Candidate Skills: %s
                
                Reference Context from Knowledge Base:
                %s
                
                Generate the 5 questions.
                """, skillsText, contextText);

        try {
            String response = groqClient.callChatCompletion(systemPrompt, userPrompt, 0.4);
            return parseJsonQuestions(response);
        } catch (Exception e) {
            log.warn("Failed to generate questions using LLM. Running local skill-based fallback questions. Error: {}", e.getMessage());
            return generateLocalFallbackQuestions(skills);
        }
    }

    private List<String> generateLocalFallbackQuestions(List<String> skills) {
        List<String> pool = new ArrayList<>();
        
        for (String skill : skills) {
            String sLower = skill.toLowerCase();
            for (KnowledgeBaseSeeder.ConceptSeed seed : fallbackConcepts) {
                if (seed.getTopic().toLowerCase().contains(sLower) || 
                    seed.getExplanation().toLowerCase().contains(sLower)) {
                    if (seed.getSampleQuestions() != null) {
                        pool.addAll(seed.getSampleQuestions());
                    }
                }
            }
        }
        
        List<String> uniquePool = new ArrayList<>(new LinkedHashSet<>(pool));
        
        List<String> generic = List.of(
            "Explain the difference between Stack and Heap memory in Java.",
            "How does Spring's dependency injection work, and what is the benefit of constructor injection?",
            "What is a database index, and how does a clustered index differ from a non-clustered index?",
            "What are database transaction isolation levels, and what is a phantom read?",
            "Design a distributed system caching architecture. How do you handle cache invalidation and database synchronization?"
        );
        
        for (String q : generic) {
            if (uniquePool.size() >= 5) break;
            if (!uniquePool.contains(q)) {
                uniquePool.add(q);
            }
        }
        
        return uniquePool.subList(0, Math.min(uniquePool.size(), 5));
    }

    private String retrieveContextForSkills(String skillsText) {
        try {
            if (!qdrantService.collectionExists(COLLECTION_NAME)) {
                return "";
            }
            float[] queryVector = embeddingService.embed(skillsText);
            List<ScoredPoint> results = qdrantService.search(COLLECTION_NAME, queryVector, 4);
            StringBuilder sb = new StringBuilder();
            for (ScoredPoint result : results) {
                String content = result.getPayloadOrDefault("content", Value.getDefaultInstance()).getStringValue();
                sb.append(content).append("\n\n---\n\n");
            }
            return sb.toString();
        } catch (Exception e) {
            log.error("Qdrant query failed during question generation. Falling back to LLM internal knowledge. Error: {}", e.getMessage());
            return "";
        }
    }

    private List<String> parseJsonQuestions(String json) {
        try {
            String cleanJson = json.trim();
            if (cleanJson.startsWith("```")) {
                cleanJson = cleanJson.replaceAll("```json", "").replaceAll("```", "").trim();
            }
            return objectMapper.readValue(cleanJson, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.warn("Failed to parse JSON array for questions. Using regex fallback. Raw: {}", json);
            List<String> list = new ArrayList<>();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"([^\"]*)\"").matcher(json);
            while (m.find()) {
                String q = m.group(1).trim();
                if (!q.isEmpty() && q.length() > 10) {
                    list.add(q);
                }
            }
            if (list.size() < 5) {
                return List.of(
                    "Explain the difference between Stack and Heap memory in Java.",
                    "How does Spring's dependency injection work, and what is the benefit of constructor injection?",
                    "What is a database index, and how does a clustered index differ from a non-clustered index?",
                    "What are database transaction isolation levels, and what is a phantom read?",
                    "Design a distributed system caching architecture. How do you handle cache invalidation and database synchronization?"
                );
            }
            return list.subList(0, Math.min(list.size(), 5));
        }
    }

    public static class InterviewSession {
        private String sessionId;
        private List<String> skills;
        private List<String> questions;
        private List<AnswerEvaluation> evaluations = new ArrayList<>();
        private int currentQuestionIndex;
        private boolean completed;
        private double overallScore;

        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }

        public List<String> getSkills() { return skills; }
        public void setSkills(List<String> skills) { this.skills = skills; }

        public List<String> getQuestions() { return questions; }
        public void setQuestions(List<String> questions) { this.questions = questions; }

        public List<AnswerEvaluation> getEvaluations() { return evaluations; }
        public void setEvaluations(List<AnswerEvaluation> evaluations) { this.evaluations = evaluations; }

        public int getCurrentQuestionIndex() { return currentQuestionIndex; }
        public void setCurrentQuestionIndex(int currentQuestionIndex) { this.currentQuestionIndex = currentQuestionIndex; }

        public boolean isCompleted() { return completed; }
        public void setCompleted(boolean completed) { this.completed = completed; }

        public double getOverallScore() { return overallScore; }
        public void setOverallScore(double overallScore) { this.overallScore = overallScore; }
    }

    public static class AnswerEvaluation {
        private String question;
        private String userAnswer;
        private int score;
        private List<String> missingTopics;
        private String improvements;
        private String feedback;
        private String correctAnswer;

        public String getQuestion() { return question; }
        public void setQuestion(String question) { this.question = question; }

        public String getUserAnswer() { return userAnswer; }
        public void setUserAnswer(String userAnswer) { this.userAnswer = userAnswer; }

        public int getScore() { return score; }
        public void setScore(int score) { this.score = score; }

        public List<String> getMissingTopics() { return missingTopics; }
        public void setMissingTopics(List<String> missingTopics) { this.missingTopics = missingTopics; }

        public String getImprovements() { return improvements; }
        public void setImprovements(String improvements) { this.improvements = improvements; }

        public String getFeedback() { return feedback; }
        public void setFeedback(String feedback) { this.feedback = feedback; }

        public String getCorrectAnswer() { return correctAnswer; }
        public void setCorrectAnswer(String correctAnswer) { this.correctAnswer = correctAnswer; }
    }

    public static class AnswerSubmissionResponse {
        private int score;
        private List<String> missingTopics;
        private String improvements;
        private String feedback;
        private String correctAnswer;
        private String nextQuestion;

        public int getScore() { return score; }
        public void setScore(int score) { this.score = score; }

        public List<String> getMissingTopics() { return missingTopics; }
        public void setMissingTopics(List<String> missingTopics) { this.missingTopics = missingTopics; }

        public String getImprovements() { return improvements; }
        public void setImprovements(String improvements) { this.improvements = improvements; }

        public String getFeedback() { return feedback; }
        public void setFeedback(String feedback) { this.feedback = feedback; }

        public String getCorrectAnswer() { return correctAnswer; }
        public void setCorrectAnswer(String correctAnswer) { this.correctAnswer = correctAnswer; }

        public String getNextQuestion() { return nextQuestion; }
        public void setNextQuestion(String nextQuestion) { this.nextQuestion = nextQuestion; }
    }

    public static class FeedbackReport {
        private String sessionId;
        private double overallScore;
        private List<AnswerEvaluation> evaluations;
        private List<String> weakTopics;
        private String personalizedPlan;

        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }

        public double getOverallScore() { return overallScore; }
        public void setOverallScore(double overallScore) { this.overallScore = overallScore; }

        public List<AnswerEvaluation> getEvaluations() { return evaluations; }
        public void setEvaluations(List<AnswerEvaluation> evaluations) { this.evaluations = evaluations; }

        public List<String> getWeakTopics() { return weakTopics; }
        public void setWeakTopics(List<String> weakTopics) { this.weakTopics = weakTopics; }

        public String getPersonalizedPlan() { return personalizedPlan; }
        public void setPersonalizedPlan(String personalizedPlan) { this.personalizedPlan = personalizedPlan; }
    }
}
