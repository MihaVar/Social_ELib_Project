package org.mvar.social_elib_project.service;

import org.mvar.social_elib_project.payload.response.AnalysisResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
public class DocumentAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(DocumentAnalysisService.class);

    private final ChatClient chatClient;

    public DocumentAnalysisService(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    public AnalysisResult analyzeDocument(
            String itemName,
            String category,
            String description,
            String documentText
    ) {
        long startNs = System.nanoTime();
        log.info("AI analysis started: item='{}', category='{}', textLength={}",
                itemName, category, documentText != null ? documentText.length() : 0);

        String systemPrompt = """
            Ти — експерт з оцінки навчальних та науково-практичних матеріалів.
            Проаналізуй метадані предмета та фрагмент тексту документа.
            Оціни:
            1. noveltyScore (1-100): наскільки матеріал свіжий, оригінальний і не є банальним переказом.
            ДЛЯ ОГЛЯДОВИХ РОБІТ СТАВ У ДІАПАЗОНІ 30-40.
            2. noveltyReasoning: стисле обґрунтування оцінки новизни українською мовою.
            НЕ ЗГАДУЙ ПРО ЩО ТЕБЕ ПРОСИЛИ У ПУНКТІ 1.
            3. usefulnessScore (1-100): наскільки він практичний, структурований і корисний для вивчення/застосування.
            4. usefulnessReasoning: стисле обґрунтування оцінки корисності українською мовою.
            5. summary: коротке резюме українською мовою.
            Відповідай виключно у заданій структурі та не дублюй однакові ключі JSON.
            """;

        String userPrompt = """
                Назва предмета: %s
                Категорія: %s
                Опис: %s

                Текст документа:
                %s
                """.formatted(
                nullToEmpty(itemName),
                nullToEmpty(category),
                nullToEmpty(description),
                nullToEmpty(documentText)
        );

        long llmStartNs = System.nanoTime();
        log.debug("Sending prompt to AI model for item='{}'", itemName);

        try {
            AnalysisResult result = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .entity(AnalysisResult.class);

            long llmMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - llmStartNs);
            long totalMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);

            log.info("AI analysis finished: item='{}', llmTimeMs={}, totalTimeMs={}, novelty={}, usefulness={}",
                    itemName, llmMs, totalMs,
                    result != null ? result.noveltyScore() : null,
                    result != null ? result.usefulnessScore() : null);

            return result;
        } catch (Exception ex) {
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
            log.error("AI analysis failed after {} ms for item='{}': {}",
                    elapsedMs, itemName, ex.getMessage(), ex);
            throw ex;
        }
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
