package com.devprep.service;

import com.devprep.client.GroqClient;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class JobDescriptionService {

    private static final Logger log = LoggerFactory.getLogger(JobDescriptionService.class);
    private final GroqClient groqClient;
    private final ObjectMapper objectMapper;

    public JobDescriptionService(GroqClient groqClient, ObjectMapper objectMapper) {
        this.groqClient = groqClient;
        this.objectMapper = objectMapper;
    }

    /**
     * Extracts and normalizes technical skills from the given Job Description text.
     */
    public List<String> extractSkills(String jdText) {
        if (jdText == null || jdText.trim().isEmpty()) {
            throw new IllegalArgumentException("Job Description text cannot be empty.");
        }

        String systemPrompt = """
                You are a professional recruiting assistant.
                Extract all core technical skills and technologies (e.g. Java, Spring Boot, SQL, Kafka, System Design, React, Microservices) from the provided job description.
                Respond with a raw JSON array of strings ONLY.
                Do not include markdown code block syntax (like ```json), explanations, or conversational text.
                Example output:
                ["Java", "Spring Boot", "SQL", "Kafka"]
                """;

        String userPrompt = "Extract all technical skills from this job description:\n\n" + jdText;

        try {
            String response = groqClient.callChatCompletion(systemPrompt, userPrompt, 0.2);
            return parseJsonArray(response);
        } catch (Exception e) {
            log.error("Failed to extract skills using LLM. Returning fallback generic skills. Error: {}", e.getMessage());
            return List.of("Java", "Spring Boot", "SQL", "System Design"); // default fallback
        }
    }

    private List<String> parseJsonArray(String json) {
        try {
            String cleanJson = json.trim();
            if (cleanJson.startsWith("```")) {
                cleanJson = cleanJson.replaceAll("```json", "").replaceAll("```", "").trim();
            }
            return objectMapper.readValue(cleanJson, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            log.warn("Failed to parse JSON array from Groq output. Falling back to regex parser. Raw: {}", json);
            List<String> list = new ArrayList<>();
            Pattern pattern = Pattern.compile("\"([^\"]*)\"");
            Matcher matcher = pattern.matcher(json);
            while (matcher.find()) {
                String skill = matcher.group(1).trim();
                if (!skill.isEmpty()) {
                    list.add(skill);
                }
            }
            if (list.isEmpty()) {
                // If regex failed, split by commas and strip characters
                String[] split = json.replaceAll("[\\[\\]\"'{}]", "").split(",");
                for (String s : split) {
                    String clean = s.trim();
                    if (!clean.isEmpty()) {
                        list.add(clean);
                    }
                }
            }
            return list.isEmpty() ? List.of("Java", "Spring Boot", "SQL", "System Design") : list;
        }
    }
}
