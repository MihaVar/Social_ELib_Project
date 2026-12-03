package org.mvar.social_elib_project.service;

import lombok.RequiredArgsConstructor;
import org.mvar.social_elib_project.model.Item;
import org.mvar.social_elib_project.repository.CommentRepository;
import org.mvar.social_elib_project.repository.ItemRepository;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AIScoreService {

    private final ItemRepository itemRepository;
    private final CommentRepository commentRepository;

    public void setAIScore(Long itemId) {
        Item item = itemRepository.findItemByItemId(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + itemId));

        List<WeightedMetric> activeMetrics = new ArrayList<>();

        // Базові метрики предмета (перевіряємо на null, якщо поля обгорткові)
        addIfPresent(activeMetrics, (double) item.getRating(), 0.05);
        addIfPresent(activeMetrics, (double) item.getNoveltyScore(), 0.2);
        addIfPresent(activeMetrics, (double) item.getUsefulnessScore(), 0.35);

        // Звичайні коментарі: враховуємо лише якщо є коментарі та наявна оцінка
        boolean hasComments = commentRepository.existsByItemId(itemId); // або перевірка списку/рейтингу
        if (hasComments && item.getSentimentRating() != null) {
            double sentimentValue = BigDecimal.valueOf(item.getSentimentRating())
                    .multiply(BigDecimal.valueOf(100))
                    .setScale(0, RoundingMode.HALF_UP)
                    .doubleValue();
            activeMetrics.add(new WeightedMetric(sentimentValue, 0.25));
        }

        // Експертні коментарі: враховуємо лише якщо є експертні коментарі та наявна оцінка
        boolean hasExpertComments = item.getExpertComment() != null && !item.getExpertComment().isEmpty();
        if (hasExpertComments && item.getExpertSentimentRating() != null) {
            double expertSentimentValue = BigDecimal.valueOf(item.getExpertSentimentRating())
                    .multiply(BigDecimal.valueOf(100))
                    .setScale(0, RoundingMode.HALF_UP)
                    .doubleValue();
            activeMetrics.add(new WeightedMetric(expertSentimentValue, 0.2));
        }

        double weightedSum = calculateWeightedSum(activeMetrics);
        double result = 1.0 + 0.99 * weightedSum;

        int roundResult = BigDecimal.valueOf(result)
                .setScale(0, RoundingMode.HALF_UP)
                .intValue();

        item.setSocioScientificScore(roundResult);
        itemRepository.save(item);
    }

    private void addIfPresent(List<WeightedMetric> target, Double value, double baseWeight) {
        if (value != null) {
            target.add(new WeightedMetric(value, baseWeight));
        }
    }

    private double calculateWeightedSum(List<WeightedMetric> activeMetrics) {
        if (activeMetrics.isEmpty()) {
            return 0.0;
        }

        // Загальна сума всіх базових ваг (0.05 + 0.2 + 0.35 + 0.25 + 0.15 = 1)
        double totalBaseWeight = 0.05 + 0.2 + 0.35 + 0.25 + 0.15;

        double activeWeightSum = 0.0;
        for (WeightedMetric metric : activeMetrics) {
            activeWeightSum += metric.weight();
        }

        if (activeWeightSum <= 0.0) {
            return 0.0;
        }

        double scaleFactor = totalBaseWeight / activeWeightSum;
        double sum = 0.0;

        for (WeightedMetric metric : activeMetrics) {
            double adjustedWeight = metric.weight() * scaleFactor;
            sum += adjustedWeight * metric.value();
        }

        return sum;
    }

    private record WeightedMetric(double value, double weight) {}
}
