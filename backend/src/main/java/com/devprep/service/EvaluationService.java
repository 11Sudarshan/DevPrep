package com.devprep.service;

import com.devprep.client.GroqClient;
import com.devprep.service.KnowledgeBaseSeeder.ConceptSeed;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.qdrant.client.grpc.JsonWithInt.Value;
import io.qdrant.client.grpc.Points.ScoredPoint;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class EvaluationService {

    private static final Logger log = LoggerFactory.getLogger(EvaluationService.class);
    private static final String COLLECTION_NAME = "devprep_knowledge";

    private final QdrantService qdrantService;
    private final EmbeddingService embeddingService;
    private final GroqClient groqClient;
    private final ObjectMapper objectMapper;
    private List<KnowledgeBaseSeeder.ConceptSeed> fallbackConcepts = new ArrayList<>();

    public EvaluationService(QdrantService qdrantService, EmbeddingService embeddingService, 
                             GroqClient groqClient, ObjectMapper objectMapper) {
        this.qdrantService = qdrantService;
        this.embeddingService = embeddingService;
        this.groqClient = groqClient;
        this.objectMapper = objectMapper;
        loadFallbackConcepts();
    }

    private void loadFallbackConcepts() {
        try (java.io.InputStream inputStream = getClass().getResourceAsStream("/knowledge_base.json")) {
            if (inputStream != null) {
                this.fallbackConcepts = objectMapper.readValue(inputStream, new com.fasterxml.jackson.core.type.TypeReference<List<KnowledgeBaseSeeder.ConceptSeed>>() {});
                log.info("Loaded {} fallback concepts for local grading.", fallbackConcepts.size());
            }
        } catch (Exception e) {
            log.error("Failed to load fallback concepts from knowledge_base.json: {}", e.getMessage());
        }
    }

    /**
     * Evaluates a candidate's answer to a question using retrieved RAG context.
     */
    public EvaluationResult evaluateAnswer(String question, String candidateAnswer) {
        String idealContext = retrieveContextForQuestion(question);

        String systemPrompt = """
                You are a senior interviewer evaluating a software engineering candidate.
                Analyze the candidate's answer by comparing it to the provided Ideal Context.
                Assess the answer on correctness, completeness, and key concepts.
                
                Respond with a RAW JSON object ONLY.
                Do not include markdown code block syntax (like ```json), explanations, or conversational text.
                The JSON must strictly conform to this schema:
                {
                  "score": integer (between 1 and 10),
                  "missingTopics": ["topic1", "topic2", ...],
                  "improvements": "clear, constructive advice on how they could improve this answer",
                  "feedback": "brief overall evaluation feedback summary",
                  "correctAnswer": "detailed explanation of the correct answer and concepts based on the ideal context"
                }
                """;

        String userPrompt = String.format("""
                Question:
                %s
                
                Ideal Context:
                %s
                
                Candidate Answer:
                %s
                
                Perform the evaluation.
                """, question, idealContext, candidateAnswer);

        try {
            String llmResponse = groqClient.callChatCompletion(systemPrompt, userPrompt, 0.2);
            return parseEvaluationResult(llmResponse, idealContext);
        } catch (Exception e) {
            log.warn("Failed to evaluate candidate answer using LLM. Running local heuristic evaluation fallback. Error: {}", e.getMessage());
            return runHeuristicEvaluation(question, candidateAnswer);
        }
    }

    public EvaluationResult runHeuristicEvaluation(String question, String candidateAnswer) {
        EvaluationResult result = new EvaluationResult();
        KnowledgeBaseSeeder.ConceptSeed matchedConcept = findBestMatchingConcept(question);
        
        if (matchedConcept == null) {
            result.setScore(6);
            result.setFeedback("Your answer was received. Direct grading context was unavailable.");
            result.setImprovements("Focus on explaining the core terminology and architecture.");
            result.setMissingTopics(List.of("General Concepts"));
            result.setCorrectAnswer("No specific reference guides found for this topic.");
            return result;
        }

        String topic = matchedConcept.getTopic();
        List<String> keywords = getKeywordsForTopic(topic);
        
        String cleanAnswer = candidateAnswer.toLowerCase();
        List<String> found = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        
        for (String kw : keywords) {
            if (cleanAnswer.contains(kw.toLowerCase())) {
                found.add(kw);
            } else {
                missing.add(kw);
            }
        }

        int score;
        if (candidateAnswer.trim().length() < 15) {
            score = 3;
            result.setFeedback("The answer is too brief. Please provide a more detailed technical explanation.");
        } else {
            double ratio = (double) found.size() / keywords.size();
            score = 4 + (int) (ratio * 6); // scores between 4 and 10
            if (score > 10) score = 10;
            
            if (score >= 8) {
                result.setFeedback("Excellent! You demonstrated a strong grasp of " + String.join(", ", found) + ".");
            } else if (score >= 6) {
                result.setFeedback("Good attempt. You covered key concepts like " + String.join(", ", found) + " but missed some details.");
            } else {
                result.setFeedback("Foundational attempt. You mentioned " + (found.isEmpty() ? "very few details" : String.join(", ", found)) + ".");
            }
        }

        result.setScore(score);
        result.setMissingTopics(missing);
        
        StringBuilder improvements = new StringBuilder("To improve, cover the following concepts: ");
        improvements.append(String.join(", ", missing)).append(". ");
        improvements.append("Clearly detail their implementation steps and mechanical roles.");
        result.setImprovements(improvements.toString());

        StringBuilder idealBuilder = new StringBuilder();
        idealBuilder.append("Ideal Answer Summary:\n");
        if (matchedConcept.getIdealAnswers() != null && !matchedConcept.getIdealAnswers().isEmpty()) {
            idealBuilder.append(matchedConcept.getIdealAnswers().get(0)).append("\n\n");
        }
        idealBuilder.append("Detailed Concept Explanation:\n");
        idealBuilder.append(matchedConcept.getExplanation());
        result.setCorrectAnswer(idealBuilder.toString());

        return result;
    }

    private ConceptSeed findBestMatchingConcept(String question) {
        if (fallbackConcepts == null || fallbackConcepts.isEmpty()) {
            return null;
        }
        String cleanQ = question.toLowerCase();
        KnowledgeBaseSeeder.ConceptSeed bestMatch = null;
        int maxOverlap = -1;
        
        for (KnowledgeBaseSeeder.ConceptSeed seed : fallbackConcepts) {
            int score = 0;
            String topic = seed.getTopic().toLowerCase();
            for (String word : topic.split("\\W+")) {
                if (word.length() > 3 && cleanQ.contains(word)) {
                    score += 5;
                }
            }
            if (seed.getSampleQuestions() != null) {
                for (String sq : seed.getSampleQuestions()) {
                    String cleanSq = sq.toLowerCase();
                    for (String word : cleanSq.split("\\W+")) {
                        if (word.length() > 3 && cleanQ.contains(word)) {
                            score += 2;
                        }
                    }
                }
            }
            if (score > maxOverlap) {
                maxOverlap = score;
                bestMatch = seed;
            }
        }
        return bestMatch;
    }

    private List<String> getKeywordsForTopic(String topic) {
        String t = topic.toLowerCase();
        if (t.contains("garbage") || t.contains("memory management")) {
            return List.of("Stack", "Heap", "Garbage Collection", "Eden", "Survivor", "G1GC", "ZGC", "Roots", "Generation");
        } else if (t.contains("concurrency") || t.contains("memory model")) {
            return List.of("Volatile", "Atomic", "Thread Pool", "Synchronized", "ReentrantLock", "Executor", "Happens-Before", "JMM");
        } else if (t.contains("lifecycle") || t.contains("scopes")) {
            return List.of("Bean", "IoC Container", "Singleton", "Prototype", "PostConstruct", "PreDestroy", "Scoped Proxy");
        } else if (t.contains("transaction management") || t.contains("aop")) {
            return List.of("Transactional", "AOP Proxy", "REQUIRED", "REQUIRES_NEW", "Rollback", "Propagation", "Self-invocation");
        } else if (t.contains("indexing") || t.contains("performance")) {
            return List.of("B-Tree", "Clustered Index", "Non-Clustered", "Covering Index", "EXPLAIN plan", "Index Seek", "Index Scan");
        } else if (t.contains("isolation") || t.contains("transactions and")) {
            return List.of("Isolation Level", "Dirty Read", "Non-Repeatable", "Phantom Read", "Serializable", "MVCC", "ACID");
        } else if (t.contains("caching") || t.contains("scalability")) {
            return List.of("Scalability", "Cache-Aside", "Write-Through", "Write-Behind", "TTL", "LRU", "Stampede", "Redis");
        } else if (t.contains("communication") || t.contains("queues")) {
            return List.of("Kafka", "RabbitMQ", "Saga Pattern", "Outbox Pattern", "Async", "Event Streaming", "Commit Log");
        }
        return List.of("Java", "Spring", "Database", "Design");
    }

    private String retrieveContextForQuestion(String question) {
        try {
            if (!qdrantService.collectionExists(COLLECTION_NAME)) {
                return "No database context available. Evaluate based on standard industry knowledge.";
            }

            float[] queryVector = embeddingService.embed(question);
            List<ScoredPoint> results = qdrantService.search(COLLECTION_NAME, queryVector, 3);
            
            if (results.isEmpty()) {
                return "No direct context matched in database. Evaluate based on standard industry knowledge.";
            }

            StringBuilder sb = new StringBuilder();
            for (ScoredPoint result : results) {
                String content = result.getPayloadOrDefault("content", Value.getDefaultInstance()).getStringValue();
                sb.append(content).append("\n\n---\n\n");
            }
            return sb.toString();
        } catch (Exception e) {
            log.error("Qdrant retrieval failed during evaluation. Falling back to LLM internal knowledge. Error: {}", e.getMessage());
            return "No database context retrieved due to database offline. Evaluate using your internal knowledge.";
        }
    }

    private EvaluationResult parseEvaluationResult(String rawJson, String idealContext) {
        try {
            String cleanJson = rawJson.trim();
            if (cleanJson.startsWith("```")) {
                cleanJson = cleanJson.replaceAll("```json", "").replaceAll("```", "").trim();
            }
            return objectMapper.readValue(cleanJson, EvaluationResult.class);
        } catch (Exception e) {
            log.warn("Failed to parse evaluation JSON. Attempting loose regex parsing. Raw response: {}", rawJson);
            EvaluationResult result = new EvaluationResult();
            try {
                // Regex parser fallback for keys
                result.setScore(extractInt(rawJson, "score", 6));
                result.setMissingTopics(extractList(rawJson, "missingTopics"));
                result.setImprovements(extractString(rawJson, "improvements", "Practice explaining key technical components."));
                result.setFeedback(extractString(rawJson, "feedback", "Decent attempt. Focus on completeness."));
                result.setCorrectAnswer(extractString(rawJson, "correctAnswer", "Please refer to standard docs on the topic."));
                return result;
            } catch (Exception ex) {
                log.error("Regex parsing also failed. Returning static evaluation.", ex);
                result.setScore(7);
                result.setFeedback("Your answer was submitted. The automatic grader failed to parse the score details.");
                result.setImprovements("Keep preparing. Practice explaining the core concepts.");
                result.setMissingTopics(new ArrayList<>());
                result.setCorrectAnswer("Refer to knowledge base for explanations.");
                return result;
            }
        }
    }

    private int extractInt(String json, String key, int def) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*(\\d+)").matcher(json);
        if (m.find()) {
            return Integer.parseInt(m.group(1));
        }
        return def;
    }

    private String extractString(String json, String key, String def) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        if (m.find()) {
            return m.group(1);
        }
        return def;
    }

    private List<String> extractList(String json, String key) {
        List<String> list = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"" + key + "\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(json);
        if (m.find()) {
            String items = m.group(1);
            java.util.regex.Matcher itemMatcher = java.util.regex.Pattern.compile("\"([^\"]*)\"").matcher(items);
            while (itemMatcher.find()) {
                list.add(itemMatcher.group(1));
            }
        }
        return list;
    }

    public static class EvaluationResult {
        private int score;
        private List<String> missingTopics;
        private String improvements;
        private String feedback;
        private String correctAnswer;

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
}
