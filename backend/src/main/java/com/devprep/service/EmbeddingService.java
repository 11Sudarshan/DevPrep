package com.devprep.service;

import dev.langchain4j.model.embedding.onnx.allminilml6v2.AllMiniLmL6V2EmbeddingModel;
import org.springframework.stereotype.Service;

@Service
public class EmbeddingService {

    private final AllMiniLmL6V2EmbeddingModel model;

    public EmbeddingService() {
        // This downloads/loads the small model file (~90MB) on the first initialization
        // and runs it in-memory via ONNX Runtime.
        this.model = new AllMiniLmL6V2EmbeddingModel();
    }

    /**
     * Generates a 384-dimensional vector embedding for a given text.
     */
    public float[] embed(String text) {
        if (text == null || text.trim().isEmpty()) {
            return new float[384]; // default size for all-MiniLM-L6-v2
        }
        return model.embed(text).content().vector();
    }
}
