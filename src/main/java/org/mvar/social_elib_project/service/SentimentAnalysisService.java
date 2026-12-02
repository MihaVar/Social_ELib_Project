package org.mvar.social_elib_project.service;

import ai.djl.Device;
import ai.djl.inference.Predictor;
import ai.djl.modality.Classifications.Classification;
import ai.djl.modality.Classifications;
import ai.djl.repository.zoo.Criteria;
import ai.djl.repository.zoo.ZooModel;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SentimentAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(SentimentAnalysisService.class);

    private ZooModel<String, Classifications> model;

    @PostConstruct
    public void init() {
        try {
            Criteria<String, Classifications> criteria = Criteria.builder()
                    .setTypes(String.class, Classifications.class)
                    // Вказуємо конкретну модель (наприклад, DistilBERT/BERT з DJL Zoo або локальний шлях/URL до моделі)
                    .optModelUrls("djl://ai.djl.huggingface.pytorch/nlptown/bert-base-multilingual-uncased-sentiment")
                    .optEngine("PyTorch")
                    .optDevice(Device.cpu()) // За потреби можна змінити на Device.gpu()
                    .build();

            this.model = criteria.loadModel();
            log.info("BERT sentiment model loaded successfully.");
        } catch (Exception e) {
            log.error("Failed to load BERT sentiment model", e);
            throw new IllegalStateException("Cannot initialize BERT sentiment analysis model", e);
        }
    }

    /**
     * Повертає числову оцінку сентименту в діапазоні [0.0, 1.0]:
     * ближче до 0.0 — негативний текст, ~0.5 — нейтральний/невизначений, ближче до 1.0 — позитивний.
     */
    public double analyzeSentiment(String text) {
        if (text == null || text.isBlank()) {
            return 0.5;
        }

        try (Predictor<String, Classifications> predictor = model.newPredictor()) {
            Classifications classifications = predictor.predict(text);
            return mapToSentimentScore(classifications);
        } catch (Exception e) {
            log.error("Error running BERT sentiment inference", e);
            return 0.5;
        }
    }

    private double mapToSentimentScore(Classifications classifications) {
        double score = 0.0;
        for (Classification item : classifications.items()) {
            String label = item.getClassName().toLowerCase();
            double prob = item.getProbability();

            if (label.startsWith("1")) {
                score += prob * 0.0;   // 1 зірка -> 0.0
            } else if (label.startsWith("2")) {
                score += prob * 0.25;  // 2 зірки -> 0.25
            } else if (label.startsWith("3")) {
                score += prob * 0.5;   // 3 зірки -> 0.5
            } else if (label.startsWith("4")) {
                score += prob * 0.75;  // 4 зірки -> 0.75
            } else if (label.startsWith("5")) {
                score += prob * 1.0;   // 5 зірок -> 1.0
            }
        }
        return score;
    }

    @PreDestroy
    public void cleanup() {
        if (this.model != null) {
            this.model.close();
        }
    }
}