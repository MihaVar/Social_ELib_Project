package org.mvar.social_elib_project.service;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.mvar.social_elib_project.model.Item;
import org.mvar.social_elib_project.model.Role;
import org.mvar.social_elib_project.model.User;
import org.mvar.social_elib_project.payload.request.item.AddItemRequest;
import org.mvar.social_elib_project.payload.request.item.UpdateItemRequest;
import org.mvar.social_elib_project.payload.response.AnalysisResult;
import org.mvar.social_elib_project.repository.CommentRepository;
import org.mvar.social_elib_project.repository.ItemRepository;
import org.mvar.social_elib_project.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ItemService {
    private final ItemRepository itemRepository;
    private final UserRepository userRepository;
    private final CommentRepository commentRepository;
    private final IdCounterService idCounterService;
    private final ImageService imageService;
    private final FileUploadService fileUploadService;
    private final AuthService authService;
    private final TextExtractorService textExtractorService;
    private final DocumentAnalysisService documentAnalysisService;
    private final AIScoreService aiScoreService;

    public Item createNewItem(AddItemRequest request, MultipartFile image, MultipartFile pdf) throws IOException {
        User user = authService.getAuthenticatedUser();
        String materialLink;
        if (pdf != null && !pdf.isEmpty()) {
            materialLink = fileUploadService.savePdf(pdf);
        } else if (request.materialLink() != null && !request.materialLink().isBlank()) {
            materialLink = request.materialLink();
        } else {
            throw new IllegalArgumentException("Either PDF file or materialLink must be provided");
        }

        if (itemRepository.findItemByMaterialLink(materialLink).isPresent()) {
            throw new IllegalArgumentException("Material with the same PDF link already exists");
        }

        String imageUrl = (image != null && !image.isEmpty()) ? imageService.saveImage(image) : null;

        Item.ItemBuilder itemBuilder = Item.builder()
                .name(request.name())
                .author(request.author())
                .description(request.description())
                .category(request.category())
                .publishDate(request.publishDate())
                .materialLink(materialLink)
                .image(imageUrl)
                .user(user.getUsersname())
                .usersWhoVoted(new HashSet<>())
                .expertComment(new HashSet<>())
                .expertSentimentRating(null)
                .sentimentRating(null);

        if(pdf != null && !pdf.isEmpty()) {
            try {
                String extractedText = textExtractorService.extractText(pdf);
                if (!extractedText.isBlank()) {
                    AnalysisResult analysis = documentAnalysisService.analyzeDocument(
                            request.name(),
                            request.category(),
                            request.description(),
                            extractedText
                    );
                    itemBuilder
                            .noveltyScore(analysis.noveltyScore())
                            .usefulnessScore(analysis.usefulnessScore())
                            .aiSummary(analysis.summary())
                            .noveltyReasoning(analysis.noveltyReasoning())
                            .usefulnessReasoning(analysis.usefulnessReasoning());
                }
            } catch (Exception ex) {
                // Логуємо помилку, але не блокуємо створення предмета
                System.out.println("Failed to analyze PDF for item " + request.name() + "\n\n" + ex.getMessage());
            }
        }

        Item item = itemBuilder.build();
        item.setCreationDate(LocalDateTime.now());
        item.setItemId(idCounterService.generateSequence("items_sequence"));
        itemRepository.save(item);
        aiScoreService.setAIScore(item.getItemId());
        return itemRepository.findItemByItemId(item.getItemId()).orElse(item);
    }


    public void deleteItem(Long id) {
        Item item = itemRepository.findItemByItemId(id)
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + id));
        User user = authService.getAuthenticatedUser();
        if (!item.getUser().equals(user.getUsersname())) {
            throw new IllegalArgumentException("User not authorized to perform action");
        }
        itemRepository.deleteByItemId(id);
        commentRepository.deleteAllByItemId(id);
    }

    public List<Item> getAllItems() {
        return itemRepository.findAll();
    }

    public Optional<Item> getItemByItemId(Long id) {
        return itemRepository.findItemByItemId(id);
    }

    public List<Item> getItemsByUser(String username) { return itemRepository.findItemsByUser(username); }

    public List<Item> getFavouredItemsByUser(String username) {
        User user = userRepository.findUserByUsersname(username).orElseThrow();
        Set<Long> favouredItemIds = user.getFavouredItems();
        System.out.println(favouredItemIds);
        if (favouredItemIds == null || favouredItemIds.isEmpty()) {
            return Collections.emptyList();
        }
        System.out.println(itemRepository.findItemsByItemId(favouredItemIds));
        return itemRepository.findAllByItemIdIn(favouredItemIds);
    }

    public List<Item> getItemsByCategory(String category) {
        return itemRepository.findItemsByCategory(category);
    }

    @Transactional
    public Item updateItem(UpdateItemRequest updateItemRequest, long itemId, MultipartFile image) throws IOException {
        Item item = itemRepository.findItemByItemId(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found"));
        if(!checkUserItemPermission(itemId)) {
            throw new IllegalArgumentException("You do not have permission to perform action");
        }
        if (updateItemRequest != null) {
            if (updateItemRequest.name() != null) {
                item.setName(updateItemRequest.name());
            }
            if (updateItemRequest.author() != null) {
                item.setAuthor(updateItemRequest.author());
            }
            if (updateItemRequest.description() != null) {
                item.setDescription(updateItemRequest.description());
            }
            if (updateItemRequest.category() != null) {
                item.setCategory(updateItemRequest.category());
            }
            if (updateItemRequest.publishDate() != null) {
                item.setPublishDate(updateItemRequest.publishDate());
            }
            if (updateItemRequest.materialLink() != null) {
                item.setMaterialLink(updateItemRequest.materialLink());
            }
        }
        if (image != null && !image.isEmpty()) {
            String imageUrl = imageService.saveImage(image);
            item.setImage(imageUrl);
        }

        return itemRepository.save(item);
    }



    public boolean checkUserItemPermission(Long itemId) {
        Item item = itemRepository.findItemByItemId(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + itemId));
        User user = authService.getAuthenticatedUser();
        return item.getUser().equals(user.getUsersname());
    }

    public Item voteItem(Long itemId, String user, int vote) {
        Item item = itemRepository.findItemByItemId(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + itemId));
        User author = userRepository.findUserByUsersname(item.getUser())
                .orElseThrow(() -> new IllegalArgumentException("Item creator not found: " + item.getUser()));
        if (item.getUsersWhoVoted().contains(user)) {
            throw new IllegalStateException("User has already voted for this item");
        }
        if (vote != 1 && vote != -1) {
            throw new IllegalArgumentException("Invalid vote value. Must be 1 or -1");
        }
        item.getUsersWhoVoted().add(user);
        author.setUserRating(author.getUserRating() + vote);
        if(author.getUserRating() > 50) {
            author.setRole(Role.RESPECTED_USER);
        }
        if(author.getUserRating() == 50 && vote == -1) {
            author.setRole(Role.USER);
        }
        userRepository.save(author);
        item.setRating(item.getRating() + vote);
        itemRepository.save(item);
        aiScoreService.setAIScore(itemId);
        return itemRepository.save(item);
    }

    public Item unvoteItem(Long itemId, String username) {
        Item item = itemRepository.findItemByItemId(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + itemId));
        if (!item.getUsersWhoVoted().contains(username)) {
            throw new IllegalStateException("User has not voted for this item");
        }
        item.setRating(item.getRating() - (Integer.compare(item.getRating(), 0)));
        item.getUsersWhoVoted().remove(username);
        itemRepository.save(item);
        aiScoreService.setAIScore(itemId);
        return itemRepository.save(item);
    }

    public boolean checkIfUserVoted(Long itemId) {
        Item item = itemRepository.findItemByItemId(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + itemId));
        User user = authService.getAuthenticatedUser();
        return item.getUsersWhoVoted().contains(user.getEmail());
    }

    /* public void setAIScore(Long itemId) {
        Item item = itemRepository.findItemByItemId(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found: " + itemId));
        System.out.println(item.getItemId());
        BigDecimal sentiment = BigDecimal.valueOf(item.getSentimentRating())
                .multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP);
        System.out.println(sentiment);
        BigDecimal expertSentiment = BigDecimal.valueOf(item.getExpertSentimentRating())
                .multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP);
        System.out.println(expertSentiment);
        double result = 1+0.99*(0.1*item.getRating()+0.2*item.getNoveltyScore()+0.35*item.getUsefulnessScore()+0.25*sentiment.doubleValue()+0.2* expertSentiment.doubleValue());
        System.out.println(result);
        BigDecimal roundResult = BigDecimal.valueOf(result)
                .setScale(0, RoundingMode.HALF_UP);
        System.out.println(roundResult.intValue());
        item.setSocioScientificScore(roundResult.intValue());
        itemRepository.save(item);
    }*/
}

