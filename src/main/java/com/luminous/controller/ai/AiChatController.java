package com.luminous.controller.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.luminous.dto.ProductCard;
import com.luminous.dto.ai.CartAddRequest;
import com.luminous.dto.ai.ChatRequest;
import com.luminous.dto.ai.ChatResponse;
import com.luminous.dto.ai.DraftResponse;
import com.luminous.model.User;
import com.luminous.security.CustomUserDetails;
import com.luminous.service.ai.AiChatHistoryService;
import com.luminous.service.ai.AiChatHistoryService.ChatTurn;
import com.luminous.service.ai.AiChatService;
import com.luminous.service.ai.AiChatService.ChatReply;
import com.luminous.service.ai.AiImageService;
import com.luminous.service.ai.AiImageService.ImageData;
import com.luminous.service.ai.AiOrderDraftService;
import com.luminous.service.ai.AiOrderDraftService.DraftView;
import com.luminous.service.ai.AiVectorService;
import com.luminous.service.product.ProductService;
import com.luminous.service.shop.CartService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Tag(name = "AI Chat", description = "Tro ly AI: chat, lich su, them gio hang, don nhap")
public class AiChatController {

    private final AiChatService chatService;
    private final AiChatHistoryService historyService;
    private final AiVectorService vectorService;
    private final AiOrderDraftService draftService;
    private final AiImageService imageService;
    private final ProductService productService;
    private final CartService cartService;
    private final ObjectMapper objectMapper;

    @Operation(summary = "Chat voi tro ly AI (JSON)", description = "Tin nhan trong hoac anh loi: 400. Thanh cong: 200 kem ChatResponse.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Tra loi thanh cong"),
            @ApiResponse(responseCode = "400", description = "Thieu tin nhan/anh hoac anh loi")
    })
    @PostMapping(value = "/chat", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ChatResponse> chatJson(@RequestBody ChatRequest request, Authentication auth, HttpSession session) {
        String message = request == null || request.message() == null ? "" : request.message().trim();
        ImageData image = null;
        try {
            if (request != null && request.imageUrl() != null && !request.imageUrl().isBlank()) {
                image = imageService.downloadFromUrl(request.imageUrl());
            }
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ChatResponse.error(e.getMessage()));
        }
        ResolvedInput input = resolveInput(message, image);
        if (input.text().isBlank() && input.image() == null) {
            return ResponseEntity.badRequest()
                    .body(ChatResponse.error("Hãy nhập tin nhắn hoặc đính kèm ảnh để trợ lý hỗ trợ bạn."));
        }
        ChatReply reply = chatService.processMessage(currentUser(auth), session, input.text(), input.image());
        return ResponseEntity.ok(ChatResponse.ok(reply.reply(), reply.products(),
                toDraftResponse(reply.draft()), reply.fallback()));
    }

    @Operation(summary = "Chat voi tro ly AI (multipart, kem anh upload)")
    @PostMapping(value = "/chat", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ChatResponse> chatMultipart(@RequestParam(value = "message", required = false) String message,
                                      @RequestPart(value = "image", required = false) MultipartFile image,
                                      Authentication auth, HttpSession session) {
        String text = message == null ? "" : message.trim();
        ImageData imageData = null;
        try {
            if (image != null && !image.isEmpty()) {
                imageData = imageService.readUpload(image);
            }
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ChatResponse.error(e.getMessage()));
        }
        ResolvedInput input = resolveInput(text, imageData);
        if (input.text().isBlank() && input.image() == null) {
            return ResponseEntity.badRequest()
                    .body(ChatResponse.error("Hãy nhập tin nhắn hoặc đính kèm ảnh để trợ lý hỗ trợ bạn."));
        }
        ChatReply reply = chatService.processMessage(currentUser(auth), session, input.text(), input.image());
        return ResponseEntity.ok(ChatResponse.ok(reply.reply(), reply.products(),
                toDraftResponse(reply.draft()), reply.fallback()));
    }

    @PostMapping(value = "/chat/stream", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chatStream(@RequestBody ChatRequest request, Authentication auth, HttpSession session) {
        SseEmitter emitter = new SseEmitter(120_000L);
        emitter.onTimeout(emitter::complete);
        String message = request == null || request.message() == null ? "" : request.message().trim();
        ImageData image = null;
        try {
            if (request != null && request.imageUrl() != null && !request.imageUrl().isBlank()) {
                image = imageService.downloadFromUrl(request.imageUrl());
            }
        } catch (Exception e) {
            sendStreamError(emitter, e.getMessage());
            return emitter;
        }
        ResolvedInput input = resolveInput(message, image);
        if (input.text().isBlank() && input.image() == null) {
            sendStreamError(emitter, "Hãy nhập tin nhắn hoặc đính kèm ảnh để trợ lý hỗ trợ bạn.");
            return emitter;
        }
        chatService.streamMessage(currentUser(auth), session, input.text(), input.image(), emitter);
        return emitter;
    }

    /** Tin nhan + anh dinh kem sau khi xu ly: anh co san thi giu, chua co thi tim link anh dan thang trong tin nhan. */
    private record ResolvedInput(String text, ImageData image) {
    }

    private ResolvedInput resolveInput(String message, ImageData explicitImage) {
        if (explicitImage != null) {
            return new ResolvedInput(message, explicitImage);
        }
        AiImageService.ExtractedImage extracted = imageService.extractImageFromText(message);
        return new ResolvedInput(extracted.message(), extracted.image());
    }

    private void sendStreamError(SseEmitter emitter, String error) {
        try {
            Map<String, Object> done = new HashMap<>();
            done.put("error", error);
            done.put("fallback", false);
            emitter.send(SseEmitter.event().name("done").data(objectMapper.writeValueAsString(done)));
        } catch (Exception ignored) {
        }
        emitter.complete();
    }

    @Operation(summary = "Lay lich su chat (20 tin gan nhat)")
    @GetMapping("/history")
    public ResponseEntity<Map<String, Object>> history(Authentication auth, HttpSession session) {
        User user = currentUser(auth);
        Integer userId = user != null ? user.getId() : null;
        List<ChatTurn> turns = historyService.history(userId, session.getId(), 20);
        List<Map<String, String>> messages = turns.stream()
                .map(t -> Map.of("role", t.role(), "content", t.content()))
                .toList();
        Map<String, Object> body = new HashMap<>();
        body.put("ok", true);
        body.put("messages", messages);
        return ResponseEntity.ok(body);
    }

    @Operation(summary = "Trang thai AI (bat/tat, gemini hay fallback)")
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> status() {
        Map<String, Object> body = new HashMap<>();
        body.put("ok", true);
        body.put("aiEnabled", chatService.isAiEnabled());
        body.put("aiAvailable", chatService.isAiAvailable());
        body.put("mode", chatService.isAiAvailable() ? "gemini" : "fallback");
        body.put("lastError", chatService.getLastGeminiError());
        return ResponseEntity.ok(body);
    }

    @Operation(summary = "Xoa lich su chat")
    @DeleteMapping("/history")
    public ResponseEntity<Map<String, Object>> clearHistory(Authentication auth, HttpSession session) {
        User user = currentUser(auth);
        Integer userId = user != null ? user.getId() : null;
        historyService.clear(userId, session.getId());
        Map<String, Object> body = new HashMap<>();
        body.put("ok", true);
        return ResponseEntity.ok(body);
    }

    @Operation(summary = "Reindex tai lieu AI (ADMIN)", description = "Loi reindex: 500.")
    @ApiResponse(responseCode = "500", description = "Reindex that bai")
    @PostMapping("/reindex")
    public ResponseEntity<Map<String, Object>> reindex() {
        Map<String, Object> body = new HashMap<>();
        try {
            int count = vectorService.rebuildAll();
            body.put("ok", true);
            body.put("indexed", count);
            body.put("ready", vectorService.isReady());
        } catch (Exception e) {
            body.put("ok", false);
            body.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
        }
        return ResponseEntity.ok(body);
    }

    @Operation(summary = "Them san pham vao gio qua AI", description = "Thieu productId: 400. Khong tim thay SP: 404. Het hang: 409. quantity vang thi mac dinh 1.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Them vao gio thanh cong"),
            @ApiResponse(responseCode = "400", description = "Thieu productId"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay san pham"),
            @ApiResponse(responseCode = "409", description = "San pham het hang")
    })
    @PostMapping("/cart/add")
    public ResponseEntity<Map<String, Object>> addToCart(@Valid @RequestBody CartAddRequest request, Authentication auth, HttpSession session) {
        Map<String, Object> body = new HashMap<>();
        if (request == null || request.productId() == null) {
            body.put("ok", false);
            body.put("error", "Thiếu sản phẩm cần thêm vào giỏ.");
            return ResponseEntity.badRequest().body(body);
        }
        Optional<ProductCard> card = productService.detailCard(request.productId());
        if (card.isEmpty()) {
            body.put("ok", false);
            body.put("error", "Không tìm thấy sản phẩm trong shop.");
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
        }
        ProductCard chosen = null;
        for (ProductCard variantCard : productService.activeVariantCards(request.productId())) {
            Integer stock = variantCard.stockQuantity();
            if (stock != null && stock > 0) {
                chosen = variantCard;
                break;
            }
        }
        if (chosen == null) {
            body.put("ok", false);
            body.put("error", "Sản phẩm \"" + card.get().name() + "\" hiện đã hết hàng.");
            return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
        }
        User user = currentUser(auth);
        int qty = request.quantity() == null ? 1 : Math.max(1, request.quantity());
        boolean added = user != null
                ? cartService.addItem(user, chosen.variantId(), qty)
                : cartService.addGuestItem(session, chosen.variantId(), qty);
        body.put("ok", added);
        if (added) {
            body.put("productName", card.get().name());
            body.put("cartCount", user != null
                    ? cartService.countItems(user)
                    : cartService.countGuestItems(session));
            return ResponseEntity.ok(body);
        }
        body.put("error", "Không thêm được san pham vao gio hang.");
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @Operation(summary = "Lay don nhap theo id", description = "Khong thay hoac het han: 404.")
    @ApiResponse(responseCode = "404", description = "Khong tim thay don nhap")
    @GetMapping("/draft/{id}")
    public ResponseEntity<Map<String, Object>> getDraft(@PathVariable Long id, Authentication auth, HttpSession session) {
        User user = currentUser(auth);
        Integer userId = user != null ? user.getId() : null;
        Optional<DraftView> draft = draftService.findDraft(id, userId, session.getId());
        Map<String, Object> body = new HashMap<>();
        if (draft.isEmpty()) {
            body.put("ok", false);
            body.put("error", "Không tìm thấy đơn nháp hoặc đơn nháp đã hết hạn.");
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(body);
        }
        body.put("ok", true);
        body.put("draft", toDraftResponse(draft.get()));
        return ResponseEntity.ok(body);
    }

    @Operation(summary = "Xac nhan don nhap, mo trang thanh toan", description = "Khong thay: 404. Het han/khong con hieu luc: 409.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Mo duoc trang thanh toan"),
            @ApiResponse(responseCode = "404", description = "Khong tim thay don nhap"),
            @ApiResponse(responseCode = "409", description = "Don nhap het han")
    })
    @PostMapping("/draft/{id}/confirm")
    public ResponseEntity<Map<String, Object>> confirmDraft(@PathVariable Long id, Authentication auth, HttpSession session) {
        Map<String, Object> body = new HashMap<>();
        try {
            DraftView draft = draftService.confirmDraft(id, currentUser(auth), session);
            body.put("ok", true);
            body.put("draft", toDraftResponse(draft));
            body.put("redirectUrl", "/checkout?draftId=" + id);
            return ResponseEntity.ok(body);
        } catch (IllegalStateException e) {
            body.put("ok", false);
            body.put("error", e.getMessage());
            HttpStatus status = e.getMessage() != null && e.getMessage().contains("Không tìm thấy")
                    ? HttpStatus.NOT_FOUND : HttpStatus.CONFLICT;
            return ResponseEntity.status(status).body(body);
        } catch (Exception e) {
            body.put("ok", false);
            body.put("error", e.getMessage());
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
        }
    }

    private DraftResponse toDraftResponse(DraftView draft) {
        if (draft == null) {
            return null;
        }
        return DraftResponse.from(draft, variantId -> productService.findVariant(variantId)
                .map(v -> v.getProduct().getName())
                .orElse("Sản phẩm"));
    }

    private User currentUser(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getUser();
        }
        return null;
    }
}
