package com.devprep.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.*;

@Component
public class KnowledgeBaseSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(KnowledgeBaseSeeder.class);
    private static final String COLLECTION_NAME = "devprep_knowledge";

    private final QdrantService qdrantService;
    private final EmbeddingService embeddingService;
    private final ObjectMapper objectMapper;

    public KnowledgeBaseSeeder(QdrantService qdrantService, EmbeddingService embeddingService, ObjectMapper objectMapper) {
        this.qdrantService = qdrantService;
        this.embeddingService = embeddingService;
        this.objectMapper = objectMapper;
    }

    @Override
    public void run(String... args) throws Exception {
        log.info("Checking Qdrant connection and verifying collection '{}'...", COLLECTION_NAME);
        try {
            boolean exists = qdrantService.collectionExists(COLLECTION_NAME);
            if (!exists) {
                log.info("Collection '{}' does not exist. Creating it...", COLLECTION_NAME);
                qdrantService.createCollection(COLLECTION_NAME);
                log.info("Collection '{}' created successfully.", COLLECTION_NAME);
                
                log.info("Seeding knowledge base from resources...");
                seedData();
            } else {
                log.info("Collection '{}' already exists. Skipping seeding.", COLLECTION_NAME);
            }
        } catch (Exception e) {
            log.error("Failed to connect or seed Qdrant. The application will run, but database operations will fail until Qdrant is configured and reachable. Error: {}", e.getMessage());
        }
    }

    private void seedData() throws Exception {
        try (InputStream inputStream = getClass().getResourceAsStream("/knowledge_base.json")) {
            if (inputStream == null) {
                log.error("Could not find knowledge_base.json in resources!");
                return;
            }
            List<ConceptSeed> seeds = objectMapper.readValue(inputStream, new TypeReference<List<ConceptSeed>>() {});
            
            for (ConceptSeed seed : seeds) {
                log.info("Indexing topic: {}", seed.getTopic());
                
                // Construct rich content containing explanation, key points, and ideal answers
                StringBuilder contentBuilder = new StringBuilder();
                contentBuilder.append("Topic: ").append(seed.getTopic()).append("\n\n");
                contentBuilder.append("Explanation: ").append(seed.getExplanation()).append("\n\n");
                contentBuilder.append("Key Points:\n");
                for (String kp : seed.getKeyPoints()) {
                    contentBuilder.append("- ").append(kp).append("\n");
                }
                contentBuilder.append("\nIdeal Answers:\n");
                for (String ia : seed.getIdealAnswers()) {
                    contentBuilder.append("- ").append(ia).append("\n");
                }
                
                String richContent = contentBuilder.toString();
                float[] vector = embeddingService.embed(richContent);
                
                Map<String, String> payload = new HashMap<>();
                payload.put("topic", seed.getTopic());
                payload.put("difficulty", seed.getDifficulty());
                payload.put("content", richContent);
                payload.put("type", "concept");
                
                qdrantService.upsertPoint(COLLECTION_NAME, UUID.randomUUID(), vector, payload);
            }
            log.info("Successfully seeded {} topics into Qdrant.", seeds.size());
        }
    }

    public static class ConceptSeed {
        private String topic;
        private String difficulty;
        private String explanation;
        private List<String> keyPoints;
        private List<String> sampleQuestions;
        private List<String> idealAnswers;
        private String type;

        public String getTopic() { return topic; }
        public void setTopic(String topic) { this.topic = topic; }

        public String getDifficulty() { return difficulty; }
        public void setDifficulty(String difficulty) { this.difficulty = difficulty; }

        public String getExplanation() { return explanation; }
        public void setExplanation(String explanation) { this.explanation = explanation; }

        public List<String> getKeyPoints() { return keyPoints; }
        public void setKeyPoints(List<String> keyPoints) { this.keyPoints = keyPoints; }

        public List<String> getSampleQuestions() { return sampleQuestions; }
        public void setSampleQuestions(List<String> sampleQuestions) { this.sampleQuestions = sampleQuestions; }

        public List<String> getIdealAnswers() { return idealAnswers; }
        public void setIdealAnswers(List<String> idealAnswers) { this.idealAnswers = idealAnswers; }

        public String getType() { return type; }
        public void setType(String type) { this.type = type; }
    }
}
