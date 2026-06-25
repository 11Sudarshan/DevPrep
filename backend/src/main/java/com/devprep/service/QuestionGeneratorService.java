package com.devprep.service;

import com.devprep.client.GroqClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.qdrant.client.grpc.JsonWithInt.Value;
import io.qdrant.client.grpc.Points.ScoredPoint;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.*;

@Service
public class QuestionGeneratorService {

    private static final Logger log = LoggerFactory.getLogger(QuestionGeneratorService.class);
    private static final String COLLECTION_NAME = "devprep_knowledge";

    private final QdrantService qdrantService;
    private final EmbeddingService embeddingService;
    private final GroqClient groqClient;
    private final ObjectMapper objectMapper;
    private List<KnowledgeBaseSeeder.ConceptSeed> fallbackConcepts = new ArrayList<>();

    public QuestionGeneratorService(QdrantService qdrantService, EmbeddingService embeddingService,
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
                log.info("Loaded {} fallback concepts for local study guide generation.", fallbackConcepts.size());
            }
        } catch (Exception e) {
            log.error("Failed to load fallback concepts in QuestionGeneratorService: {}", e.getMessage());
        }
    }

    /**
     * Generates a list of interview questions, answers, and explanations based on selected skills.
     */
    public List<QuestionAnswer> generateQuestionsAndAnswers(List<String> skills) {
        String skillsText = String.join(", ", skills);
        log.info("Generating Q&A study guide for skills: {}", skillsText);

        String contextText = retrieveContextForSkills(skillsText);

        String systemPrompt = """
                You are a senior technical interviewer.
                Based on the provided candidate skills and the reference context from the knowledge base, generate between 5 to 8 important technical interview questions.
                
                For each question, provide:
                1. The Question.
                2. A clear, concise Answer suitable for an interview response.
                3. A deeper Explanation explaining the underlying design decisions, trade-offs, or mechanics.
                4. A Code Example illustrating the concept in Java, SQL, or JavaScript (only if applicable, otherwise set to null). Do not wrap code examples in markdown syntax inside the JSON string itself, just provide the raw code with appropriate newlines.
                
                Respond with a RAW JSON array of objects ONLY.
                Do not include markdown code block wrapping (like ```json), explanations outside JSON, or conversational text.
                The JSON array must strictly conform to this schema:
                [
                  {
                    "question": "The interview question string",
                    "answer": "The ideal answer string",
                    "explanation": "Detailed conceptual explanation",
                    "codeExample": "Raw code snippet or null if not applicable"
                  }
                ]
                """;

        String userPrompt = String.format("""
                Candidate Skills: %s
                
                Reference Context from Knowledge Base:
                %s
                
                Generate the Q&A study guide matching the JSON schema.
                """, skillsText, contextText);

        try {
            String llmResponse = groqClient.callChatCompletion(systemPrompt, userPrompt, 0.4);
            return parseJsonQAs(llmResponse, skills);
        } catch (Exception e) {
            log.warn("Failed to generate study guide questions using LLM. Running local dynamic fallback. Error: {}", e.getMessage());
            return generateFallbackQAs(skills);
        }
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
            log.error("Qdrant retrieval failed during Q&A generation. Error: {}", e.getMessage());
            return "";
        }
    }

    private List<QuestionAnswer> parseJsonQAs(String json, List<String> skills) {
        try {
            String cleanJson = json.trim();
            if (cleanJson.startsWith("```")) {
                cleanJson = cleanJson.replaceAll("```json", "").replaceAll("```", "").trim();
            }
            return objectMapper.readValue(cleanJson, new TypeReference<List<QuestionAnswer>>() {});
        } catch (Exception e) {
            log.warn("Failed to parse JSON study guide from Groq output. Falling back to regex parser. Raw: {}", json);
            return generateFallbackQAs(skills);
        }
    }

    private List<QuestionAnswer> generateFallbackQAs(List<String> skills) {
        List<QuestionAnswer> list = new ArrayList<>();
        
        for (String skill : skills) {
            String sLower = skill.toLowerCase();
            for (KnowledgeBaseSeeder.ConceptSeed seed : fallbackConcepts) {
                if (seed.getTopic().toLowerCase().contains(sLower) || 
                    seed.getExplanation().toLowerCase().contains(sLower)) {
                    
                    QuestionAnswer qa = new QuestionAnswer();
                    String q = (seed.getSampleQuestions() != null && !seed.getSampleQuestions().isEmpty()) 
                            ? seed.getSampleQuestions().get(0) 
                            : "Explain the implementation and core mechanics of " + seed.getTopic();
                    qa.setQuestion(q);
                    
                    String a = (seed.getIdealAnswers() != null && !seed.getIdealAnswers().isEmpty())
                            ? seed.getIdealAnswers().get(0)
                            : "Provide a direct response explaining the " + seed.getTopic() + " component details.";
                    qa.setAnswer(a);
                    
                    qa.setExplanation(seed.getExplanation());
                    qa.setCodeExample(getFallbackCodeForTopic(seed.getTopic()));
                    
                    list.add(qa);
                }
            }
        }
        
        List<QuestionAnswer> uniqueList = new ArrayList<>();
        Set<String> questions = new HashSet<>();
        for (QuestionAnswer qa : list) {
            if (!questions.contains(qa.getQuestion())) {
                questions.add(qa.getQuestion());
                uniqueList.add(qa);
            }
        }
        
        if (uniqueList.isEmpty()) {
            uniqueList.addAll(getDefaultFallbackQAs());
        }
        
        return uniqueList;
    }

    private List<QuestionAnswer> getDefaultFallbackQAs() {
        List<QuestionAnswer> fallbacks = new ArrayList<>();
        
        QuestionAnswer q1 = new QuestionAnswer();
        q1.setQuestion("Explain how JVM Garbage Collection works under the hood.");
        q1.setAnswer("JVM Garbage Collection automatically manages memory by reclaiming heap space from unreachable objects. It splits the heap into Young and Old Generations and performs garbage collection using roots like active thread stacks or static variables.");
        q1.setExplanation("The young generation handles short-lived objects using Eden and Survivor spaces. Modern collectors like G1 divide the heap into virtual regions and collect them incrementally based on garbage density, while ZGC runs concurrently using colored pointers to keep pause times under 1 millisecond.");
        q1.setCodeExample("""
            public class GCDemo {
                public static void main(String[] args) {
                    Object obj = new Object(); // Allocated in Eden Space
                    obj = null; // Eligible for Garbage Collection
                    System.gc(); // Explicit hint to JVM
                }
            }
            """);
        fallbacks.add(q1);

        QuestionAnswer q2 = new QuestionAnswer();
        q2.setQuestion("What is the difference between @Transactional REQUIRED and REQUIRES_NEW in Spring Boot?");
        q2.setAnswer("REQUIRED joins the current transaction or starts a new one if none exists. REQUIRES_NEW suspends the current transaction and starts a completely new physical transaction.");
        q2.setExplanation("When using REQUIRES_NEW, the inner transaction commits or rolls back independently of the outer transaction. If the outer transaction rolls back later, the committed inner transaction remains committed. Also note that self-invocation within the same bean bypasses the AOP proxy, disabling transactional attributes.");
        q2.setCodeExample("""
            @Service
            public class UserService {
                @Transactional(propagation = Propagation.REQUIRES_NEW)
                public void createAuditLog(String action) {
                    // This runs in a new suspended transaction
                }
            }
            """);
        fallbacks.add(q2);

        return fallbacks;
    }

    private String getFallbackCodeForTopic(String topic) {
        String t = topic.toLowerCase();
        if (t.contains("garbage") || t.contains("memory management")) {
            return """
                public class GCDemo {
                    public static void main(String[] args) {
                        Object obj = new Object(); // Allocated on Heap Eden
                        obj = null; // Eligible for Garbage Collection
                        System.gc(); // Suggest JVM to trigger garbage collection
                    }
                }
                """;
        } else if (t.contains("concurrency") || t.contains("memory model")) {
            return """
                public class VolatileFlag implements Runnable {
                    private volatile boolean active = true; // Visibility guarantee across threads
                    public void run() {
                        while (active) {
                            // Concurrent processing loop
                        }
                    }
                    public void stop() { active = false; }
                }
                """;
        } else if (t.contains("lifecycle") || t.contains("scopes")) {
            return """
                @Component
                @Scope("prototype")
                public class CustomPrototypeBean {
                    @PostConstruct
                    public void init() {
                        System.out.println("Prototype bean initialized");
                    }
                    @PreDestroy
                    public void destroy() {
                        System.out.println("Destroy callback (not called automatically for prototype scope)");
                    }
                }
                """;
        } else if (t.contains("transaction management") || t.contains("aop")) {
            return """
                @Service
                public class OrderService {
                    @Autowired private PaymentService paymentService;
                    
                    @Transactional(propagation = Propagation.REQUIRED)
                    public void processOrder(Order order) {
                        saveOrder(order);
                        // paymentService will run in the transaction. Auto rollback on exception.
                        paymentService.charge(order.getPaymentDetails());
                    }
                }
                """;
        } else if (t.contains("indexing") || t.contains("performance")) {
            return """
                -- Creating a composite covering index to optimize queries
                CREATE INDEX idx_users_email_names ON users(email, first_name, last_name);
                
                -- Query executing solely on index leaves (no bookmarked table row lookups)
                SELECT first_name, last_name FROM users WHERE email = 'candidate@devprep.com';
                
                -- Verify paths using EXPLAIN command
                EXPLAIN SELECT first_name FROM users WHERE email = 'candidate@devprep.com';
                """;
        } else if (t.contains("isolation") || t.contains("transactions and")) {
            return """
                -- Set transaction isolation level to Repeatable Read
                SET TRANSACTION ISOLATION LEVEL REPEATABLE READ;
                
                START TRANSACTION;
                SELECT balance FROM accounts WHERE id = 123;
                -- Reading values holds locks or versions managed via MVCC to prevent dirty/non-repeatable reads
                COMMIT;
                """;
        } else if (t.contains("caching") || t.contains("scalability")) {
            return """
                @Service
                public class ProductService {
                    @Autowired private RedisTemplate<String, Object> redisTemplate;
                    
                    public Product getProduct(String id) {
                        // Cache-Aside Caching Pattern
                        Product p = (Product) redisTemplate.opsForValue().get("product:" + id);
                        if (p == null) {
                            p = db.getProduct(id); // database lookup on cache miss
                            redisTemplate.opsForValue().set("product:" + id, p, 10, TimeUnit.MINUTES); // seed cache with TTL
                        }
                        return p;
                    }
                }
                """;
        } else if (t.contains("communication") || t.contains("queues")) {
            return """
                // Outbox pattern for message publishing reliability in microservices
                @Transactional
                public void createOrder(Order order) {
                    orderRepository.save(order); // database domain save
                    
                    OutboxEvent event = new OutboxEvent("OrderCreated", objectMapper.writeValueAsString(order));
                    outboxRepository.save(event); // saved in the same local transaction
                }
                """;
        }
        return null;
    }

    public static class QuestionAnswer {
        private String question;
        private String answer;
        private String explanation;
        private String codeExample;

        public String getQuestion() { return question; }
        public void setQuestion(String question) { this.question = question; }

        public String getAnswer() { return answer; }
        public void setAnswer(String answer) { this.answer = answer; }

        public String getExplanation() { return explanation; }
        public void setExplanation(String explanation) { this.explanation = explanation; }

        public String getCodeExample() { return codeExample; }
        public void setCodeExample(String codeExample) { this.codeExample = codeExample; }
    }
}
