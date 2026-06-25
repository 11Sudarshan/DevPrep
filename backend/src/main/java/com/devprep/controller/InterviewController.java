package com.devprep.controller;

import com.devprep.service.InterviewSessionService;
import com.devprep.service.JobDescriptionService;
import com.devprep.service.QuestionGeneratorService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*") // Allows React frontend to communicate with backend
@Validated
public class InterviewController {

    private final JobDescriptionService jobDescriptionService;
    private final InterviewSessionService interviewSessionService;
    private final QuestionGeneratorService questionGeneratorService;

    public InterviewController(JobDescriptionService jobDescriptionService, 
                               InterviewSessionService interviewSessionService,
                               QuestionGeneratorService questionGeneratorService) {
        this.jobDescriptionService = jobDescriptionService;
        this.interviewSessionService = interviewSessionService;
        this.questionGeneratorService = questionGeneratorService;
    }

    /**
     * Retrieves the list of default technical skills supported by the system.
     */
    @GetMapping("/skills")
    public ResponseEntity<List<String>> getSkills() {
        List<String> defaultSkills = List.of(
            "Java", "Spring Boot", "SQL", "Kafka", "RabbitMQ", 
            "System Design", "Microservices", "Concurrency", 
            "Garbage Collection", "Caching"
        );
        return ResponseEntity.ok(defaultSkills);
    }

    /**
     * Generates a study guide of technical interview questions, answers, and explanations.
     */
    @PostMapping("/questions/generate")
    public ResponseEntity<List<QuestionGeneratorService.QuestionAnswer>> generateQuestions(
            @Valid @RequestBody StartInterviewRequest request) {
        List<QuestionGeneratorService.QuestionAnswer> questions = 
                questionGeneratorService.generateQuestionsAndAnswers(request.getSkills());
        return ResponseEntity.ok(questions);
    }

    /**
     * Extracts skills from the uploaded Job Description.
     */
    @PostMapping("/jd/upload")
    public ResponseEntity<JdUploadResponse> uploadJd(@Valid @RequestBody JdUploadRequest request) {
        List<String> skills = jobDescriptionService.extractSkills(request.getText());
        JdUploadResponse response = new JdUploadResponse();
        response.setSkills(skills);
        return ResponseEntity.ok(response);
    }

    /**
     * Starts the interview session and generates questions.
     */
    @PostMapping("/interview/start")
    public ResponseEntity<StartInterviewResponse> startInterview(@Valid @RequestBody StartInterviewRequest request) {
        InterviewSessionService.InterviewSession session = interviewSessionService.startSession(request.getSkills());
        
        StartInterviewResponse response = new StartInterviewResponse();
        response.setSessionId(session.getSessionId());
        response.setSkills(session.getSkills());
        response.setFirstQuestion(session.getQuestions().get(0));
        return ResponseEntity.ok(response);
    }

    /**
     * Gets the current question for the session.
     */
    @GetMapping("/interview/question")
    public ResponseEntity<QuestionResponse> getQuestion(@RequestParam @NotBlank String sessionId) {
        InterviewSessionService.InterviewSession session = interviewSessionService.getSession(sessionId);
        int currentIndex = session.getCurrentQuestionIndex();
        
        QuestionResponse response = new QuestionResponse();
        if (currentIndex >= session.getQuestions().size()) {
            response.setQuestion(null);
            response.setCurrentQuestionIndex(currentIndex);
            response.setCompleted(true);
        } else {
            response.setQuestion(session.getQuestions().get(currentIndex));
            response.setCurrentQuestionIndex(currentIndex);
            response.setCompleted(false);
        }
        response.setTotalQuestions(session.getQuestions().size());
        return ResponseEntity.ok(response);
    }

    /**
     * Submits an answer to the current question, evaluates it, and gets the next question.
     */
    @PostMapping("/interview/answer")
    public ResponseEntity<InterviewSessionService.AnswerSubmissionResponse> submitAnswer(
            @Valid @RequestBody AnswerRequest request) {
        
        InterviewSessionService.AnswerSubmissionResponse response = 
                interviewSessionService.submitAnswer(request.getSessionId(), request.getAnswer());
        return ResponseEntity.ok(response);
    }

    /**
     * Compiles and retrieves the final feedback report.
     */
    @GetMapping("/interview/feedback")
    public ResponseEntity<InterviewSessionService.FeedbackReport> getFeedback(@RequestParam @NotBlank String sessionId) {
        InterviewSessionService.FeedbackReport report = interviewSessionService.getFeedbackReport(sessionId);
        return ResponseEntity.ok(report);
    }

    // --- Request / Response Payloads ---

    public static class JdUploadRequest {
        @NotBlank(message = "Job description text must not be empty.")
        private String text;

        public String getText() { return text; }
        public void setText(String text) { this.text = text; }
    }

    public static class JdUploadResponse {
        private List<String> skills;

        public List<String> getSkills() { return skills; }
        public void setSkills(List<String> skills) { this.skills = skills; }
    }

    public static class StartInterviewRequest {
        @NotEmpty(message = "Skills list must contain at least one skill.")
        private List<String> skills;

        public List<String> getSkills() { return skills; }
        public void setSkills(List<String> skills) { this.skills = skills; }
    }

    public static class StartInterviewResponse {
        private String sessionId;
        private List<String> skills;
        private String firstQuestion;

        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }

        public List<String> getSkills() { return skills; }
        public void setSkills(List<String> skills) { this.skills = skills; }

        public String getFirstQuestion() { return firstQuestion; }
        public void setFirstQuestion(String firstQuestion) { this.firstQuestion = firstQuestion; }
    }

    public static class QuestionResponse {
        private String question;
        private int currentQuestionIndex;
        private int totalQuestions;
        private boolean completed;

        public String getQuestion() { return question; }
        public void setQuestion(String question) { this.question = question; }

        public int getCurrentQuestionIndex() { return currentQuestionIndex; }
        public void setCurrentQuestionIndex(int currentQuestionIndex) { this.currentQuestionIndex = currentQuestionIndex; }

        public int getTotalQuestions() { return totalQuestions; }
        public void setTotalQuestions(int totalQuestions) { this.totalQuestions = totalQuestions; }

        public boolean isCompleted() { return completed; }
        public void setCompleted(boolean completed) { this.completed = completed; }
    }

    public static class AnswerRequest {
        @NotBlank(message = "Session ID is required.")
        private String sessionId;

        @NotBlank(message = "Answer cannot be blank.")
        private String answer;

        public String getSessionId() { return sessionId; }
        public void setSessionId(String sessionId) { this.sessionId = sessionId; }

        public String getAnswer() { return answer; }
        public void setAnswer(String answer) { this.answer = answer; }
    }
}
