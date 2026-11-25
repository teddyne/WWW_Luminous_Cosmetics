package com.luminous.service.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.luminous.dto.CartLine;
import com.luminous.dto.ProductCard;
import com.luminous.model.AiOrderDraft;
import com.luminous.model.ProductVariant;
import com.luminous.model.User;
import com.luminous.repository.ai.AiOrderDraftRepository;
import com.luminous.service.product.ProductService;
import com.luminous.service.shop.CheckoutService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AiOrderDraftService {

    public record DraftItem(Integer variantId, int quantity, BigDecimal unitPrice) {
    }

    public record DraftView(Long id, List<DraftItem> items, BigDecimal subtotal,
                            BigDecimal shippingFee, BigDecimal total,
                            LocalDateTime expiresAt, String status) {
    }

    private static final Logger log = LoggerFactory.getLogger(AiOrderDraftService.class);

    private final AiOrderDraftRepository repository;
    private final ProductService productService;
    private final ObjectMapper objectMapper;

    @Value("${app.ai.draft.ttl-minutes:30}")
    private int ttlMinutes;

    @Transactional
    public DraftView createDraft(Integer userId, String sessionId, List<DraftItem> requested) {
        List<DraftItem> items = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (DraftItem wanted : requested) {
            if (wanted == null || wanted.variantId() == null || wanted.quantity() <= 0) {
                continue;
            }
            Optional<ProductVariant> variant = productService.findVariant(wanted.variantId());
            if (variant.isEmpty() || !Boolean.TRUE.equals(variant.get().getIsActive())) {
                continue;
            }
            ProductVariant v = variant.get();
            int stock = v.getStockQuantity() == null ? 0 : v.getStockQuantity();
            if (stock <= 0) {
                continue;
            }
            int qty = Math.min(wanted.quantity(), stock);
            BigDecimal unitPrice = v.displayPrice();
            items.add(new DraftItem(v.getId(), qty, unitPrice));
            subtotal = subtotal.add(unitPrice.multiply(BigDecimal.valueOf(qty)));
        }
        if (items.isEmpty()) {
            throw new IllegalStateException("Không có sản phẩm nào còn hàng để soạn đơn nháp");
        }
        BigDecimal shippingFee = CheckoutService.SHIPPING_FEE;
        AiOrderDraft draft = new AiOrderDraft();
        draft.setUserId(userId);
        draft.setSessionId(sessionId);
        draft.setItemsJson(toJson(items));
        draft.setSubtotal(subtotal);
        draft.setShippingFee(shippingFee);
        draft.setTotal(subtotal.add(shippingFee));
        draft.setStatus(AiOrderDraft.STATUS_DRAFT);
        draft.setExpiresAt(LocalDateTime.now().plusMinutes(ttlMinutes));
        repository.save(draft);
        return toView(draft, items);
    }

    @Transactional(readOnly = true)
    public Optional<DraftView> findDraft(Long id, Integer userId, String sessionId) {
        Optional<AiOrderDraft> found = findOwnedDraft(id, userId, sessionId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        AiOrderDraft draft = found.get();
        if (draft.isExpired(LocalDateTime.now())) {
            return Optional.empty();
        }
        return Optional.of(toView(draft, parseItems(draft.getItemsJson())));
    }

    /**
     * Khach bam nut Dat hang o chat AI: chi kiem tra don nhap con hieu luc
     * (cua dung nguoi/phien, chua het han 30 phut, chua dung de dat hang),
     * khong them mon vao gio hang — trang thanh toan doc thang tu don nhap.
     */
    @Transactional
    public DraftView confirmDraft(Long id, User user, HttpSession session) {
        AiOrderDraft draft = loadDraftOrThrow(id, user, session);
        return toView(draft, parseItems(draft.getItemsJson()));
    }

    /**
     * Nap don nhap de mo trang thanh toan: chi don DRAFT con han moi dung
     * duoc; het han thi danh dau EXPIRED roi bao loi ro.
     */
    @Transactional
    public DraftView loadForCheckout(Long id, User user, HttpSession session) {
        AiOrderDraft draft = loadDraftOrThrow(id, user, session);
        return toView(draft, parseItems(draft.getItemsJson()));
    }

    /** Cac dong hang de hien o trang thanh toan: gia hien tai nhu dong gio hang, chi dong con hang. */
    @Transactional(readOnly = true)
    public List<CartLine> draftLines(DraftView draft) {
        if (draft == null) {
            return List.of();
        }
        List<CartLine> lines = new ArrayList<>();
        for (DraftItem item : draft.items()) {
            Optional<ProductVariant> variant = productService.findVariant(item.variantId());
            if (variant.isEmpty() || !Boolean.TRUE.equals(variant.get().getIsActive())) {
                continue;
            }
            ProductVariant v = variant.get();
            int stock = v.getStockQuantity() == null ? 0 : v.getStockQuantity();
            if (stock <= 0) {
                continue;
            }
            ProductCard card = productService.cardForVariant(v);
            BigDecimal unit = card.displayPrice() != null ? card.displayPrice() : BigDecimal.ZERO;
            lines.add(new CartLine(card, item.quantity(), unit.multiply(BigDecimal.valueOf(item.quantity()))));
        }
        return lines;
    }

    /** Don that da tao xong tu don nhap: danh dau CONFIRMED de khong dung lai lan 2. */
    @Transactional
    public void markConfirmed(Long id, User user, HttpSession session) {
        AiOrderDraft draft = loadDraftOrThrow(id, user, session);
        draft.setStatus(AiOrderDraft.STATUS_CONFIRMED);
        repository.save(draft);
    }

    /**
     * Tim don nhap cua dung nguoi (neu da dang nhap) hoac dung phien chat:
     * don tao luc khach vang lai van tim duoc sau khi khach dang nhap.
     */
    private Optional<AiOrderDraft> findOwnedDraft(Long id, Integer userId, String sessionId) {
        if (userId != null) {
            Optional<AiOrderDraft> byUser = repository.findByIdAndUserId(id, userId);
            if (byUser.isPresent()) {
                return byUser;
            }
        }
        if (sessionId != null) {
            return repository.findByIdAndSessionId(id, sessionId);
        }
        return Optional.empty();
    }

    private AiOrderDraft loadDraftOrThrow(Long id, User user, HttpSession session) {
        Integer userId = user != null ? user.getId() : null;
        String sessionId = session != null ? session.getId() : null;
        AiOrderDraft draft = findOwnedDraft(id, userId, sessionId)
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy đơn nháp"));
        if (draft.isExpired(LocalDateTime.now())) {
            draft.setStatus(AiOrderDraft.STATUS_EXPIRED);
            repository.save(draft);
            throw new IllegalStateException("Đơn nháp đã hết hạn sau 30 phút, vui lòng soạn đơn mới");
        }
        if (!AiOrderDraft.STATUS_DRAFT.equals(draft.getStatus())) {
            throw new IllegalStateException("Đơn nháp này không còn hiệu lực");
        }
        return draft;
    }

    @Scheduled(fixedDelay = 300000)
    @Transactional
    public void cleanupExpiredDrafts() {
        int marked = repository.markExpired(LocalDateTime.now());
        if (marked > 0) {
            log.info("Đã đánh dấu hết hạn {} đơn nháp AI", marked);
        }
    }

    private DraftView toView(AiOrderDraft draft, List<DraftItem> items) {
        return new DraftView(draft.getId(), items, draft.getSubtotal(),
                draft.getShippingFee(), draft.getTotal(), draft.getExpiresAt(), draft.getStatus());
    }

    private String toJson(List<DraftItem> items) {
        try {
            return objectMapper.writeValueAsString(items);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không ghi được đơn nháp", e);
        }
    }

    private List<DraftItem> parseItems(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<DraftItem>>() {
            });
        } catch (Exception e) {
            return List.of();
        }
    }
}
