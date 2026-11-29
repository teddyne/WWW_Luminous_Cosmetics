package com.luminous.service.flashsale;

import com.luminous.dto.FlashSaleForm;
import com.luminous.dto.ProductCard;
import com.luminous.model.FlashSale;
import com.luminous.model.FlashSaleItem;
import com.luminous.model.Product;
import com.luminous.model.ProductMedia;
import com.luminous.model.ProductVariant;
import com.luminous.model.enums.FlashSaleStatus;
import com.luminous.model.enums.OrderStatus;
import com.luminous.repository.flashsale.FlashSaleItemRepository;
import com.luminous.repository.flashsale.FlashSaleRepository;
import com.luminous.repository.order.OrderDetailRepository;
import com.luminous.repository.product.ProductRepository;
import com.luminous.repository.product.ProductVariantRepository;
import com.luminous.service.FileStorageService;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class FlashSaleService {

    private static final long PRICE_CACHE_TTL_MS = 30_000;
    private static final List<OrderStatus> EXCLUDED_ORDER_STATUS =
            List.of(OrderStatus.CANCELLED, OrderStatus.RETURNED);

    private final FlashSaleRepository sales;
    private final FlashSaleItemRepository items;
    private final ProductRepository products;
    private final ProductVariantRepository variants;
    private final OrderDetailRepository orderDetails;
    private final FileStorageService files;

    private volatile Map<Integer, FlashPrice> priceCache = Map.of();
    private volatile long priceCacheAt = 0;

    public FlashSaleService(FlashSaleRepository sales, FlashSaleItemRepository items,
                            ProductRepository products, ProductVariantRepository variants,
                            OrderDetailRepository orderDetails, FileStorageService files) {
        this.sales = sales;
        this.items = items;
        this.products = products;
        this.variants = variants;
        this.orderDetails = orderDetails;
        this.files = files;
    }

    public record FlashPrice(BigDecimal price, int discountPercent, Integer promoQuantity,
                             long soldQuantity, Integer maxPerCustomer,
                             Integer saleId, String saleName, LocalDateTime endAt) {
    }

    public Optional<FlashSale> activeSale() {
        LocalDateTime now = LocalDateTime.now();
        return sales.findLive(FlashSaleStatus.PUBLISHED, now).stream().findFirst();
    }

    /** Tat ca chuong trinh dang dien ra, xep theo gio ket thuc tang dan. */
    public List<FlashSale> activeSales() {
        return sales.findLive(FlashSaleStatus.PUBLISHED, LocalDateTime.now());
    }

    public Optional<FlashSale> upcomingSale() {
        LocalDateTime now = LocalDateTime.now();
        return sales.findUpcoming(FlashSaleStatus.PUBLISHED, now).stream().findFirst();
    }

    public Optional<FlashSale> showcaseSale() {
        return showcaseSales().stream().findFirst();
    }

    /** Chuong trinh de hien tren trang chu / trang flash-sale: tat ca chuong trinh
        dang dien ra; neu khong co chuong trinh nao dang dien ra thi lay chuong trinh
        sap dien ra gan nhat (neu co). */
    public List<FlashSale> showcaseSales() {
        List<FlashSale> live = activeSales();
        if (!live.isEmpty()) {
            return live;
        }
        return upcomingSale().map(List::of).orElse(List.of());
    }

    public Optional<FlashPrice> flashPrice(Integer variantId) {
        if (variantId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(priceMap().get(variantId));
    }

    public BigDecimal flashPriceForItem(FlashSaleItem item) {
        ProductVariant variant = item.getVariant();
        if (variant == null || variant.getPrice() == null) {
            return null;
        }
        BigDecimal flash = variant.getPrice()
                .multiply(BigDecimal.valueOf(100 - item.getDiscountPercent()))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        BigDecimal display = variant.displayPrice();
        return display != null && display.compareTo(flash) < 0 ? display : flash;
    }

    public Page<FlashSale> search(String q, String display, int page, int size) {
        int safeSize = (size == 10 || size == 20 || size == 100) ? size : 10;
        return sales.search(q == null ? "" : q.trim(), display == null ? "" : display,
                LocalDateTime.now(), PageRequest.of(Math.max(0, page), safeSize));
    }

    public FlashSale getOrThrow(Integer id) {
        return sales.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy chương trình Flash Sale"));
    }

    public List<FlashSaleItem> itemsOf(Integer saleId) {
        return items.findByFlashSaleIdOrderByIdAsc(saleId);
    }

    public long soldCount(FlashSale sale, FlashSaleItem item) {
        return orderDetails.soldInPeriod(item.getVariant().getId(),
                sale.getStartAt(), sale.getEndAt(), EXCLUDED_ORDER_STATUS);
    }

    public long boughtByUser(Integer userId, Integer variantId, FlashSale sale) {
        return orderDetails.boughtByUserInPeriod(variantId, userId,
                sale.getStartAt(), sale.getEndAt(), EXCLUDED_ORDER_STATUS);
    }

    public List<FlashSaleForm.ProductOption> productOptions() {
        List<Product> active = products.findByIsActiveTrueOrderByNameAsc();
        List<Integer> ids = active.stream().map(Product::getId).toList();
        Map<Integer, List<ProductVariant>> byProduct = new HashMap<>();
        if (!ids.isEmpty()) {
            for (ProductVariant v : variants.findByProductIdIn(ids)) {
                if (Boolean.TRUE.equals(v.getIsActive())
                        && v.getStockQuantity() != null && v.getStockQuantity() > 0) {
                    byProduct.computeIfAbsent(v.getProduct().getId(), k -> new ArrayList<>()).add(v);
                }
            }
        }
        List<FlashSaleForm.ProductOption> result = new ArrayList<>();
        for (Product p : active) {
            List<ProductVariant> vs = byProduct.getOrDefault(p.getId(), List.of());
            if (!vs.isEmpty()) {
                vs.sort(Comparator.comparing(ProductVariant::getPrice,
                        Comparator.nullsLast(Comparator.naturalOrder())));
                result.add(new FlashSaleForm.ProductOption(p, vs));
            }
        }
        return result;
    }

    public List<String> brands() {
        return productOptions().stream()
                .map(option -> option.product().getBrand())
                .filter(brand -> brand != null && !brand.isBlank())
                .distinct()
                .sorted(String::compareToIgnoreCase)
                .toList();
    }

    public List<FlashSaleForm.VariantOption> flatVariants() {
        List<FlashSaleForm.VariantOption> result = new ArrayList<>();
        for (FlashSaleForm.ProductOption option : productOptions()) {
            for (ProductVariant v : option.variants()) {
                result.add(new FlashSaleForm.VariantOption(v.getId(), option.product().getId(),
                        option.product().getName(), option.product().getBrand(),
                        v.getSize(), v.getPrice(), v.getStockQuantity(),
                        variantImageUrl(v, option.product())));
            }
        }
        return result;
    }

    private String variantImageUrl(ProductVariant variant, Product product) {
        if (variant.getImgUrl() != null && !variant.getImgUrl().isBlank()) {
            return variant.getImgUrl();
        }
        if (product.getMedia() != null) {
            for (ProductMedia media : product.getMedia()) {
                if ("IMAGE".equals(media.getMediaType())
                        && media.getMediaUrl() != null && !media.getMediaUrl().isBlank()) {
                    return media.getMediaUrl();
                }
            }
        }
        return "/images/placeholder.svg";
    }

    public FlashSaleForm formFor(Integer id) {
        FlashSale sale = getOrThrow(id);
        FlashSaleForm form = new FlashSaleForm();
        form.setId(sale.getId());
        form.setVersion(sale.getVersion());
        form.setName(sale.getName());
        form.setDescription(sale.getDescription());
        form.setStartAt(sale.getStartAt());
        form.setEndAt(sale.getEndAt());
        form.setStatus(sale.getStatus().name());
        form.setBannerUrl(sale.getBannerUrl());
        form.setRecurringDaily(sale.isRecurringDaily());
        form.setRecurringStartTime(sale.getRecurringStartTime());
        form.setRecurringEndTime(sale.getRecurringEndTime());
        form.setRecurringStartDate(sale.getRecurringStartDate());
        form.setRecurringEndDate(sale.getRecurringEndDate());
        Set<Integer> chosen = new HashSet<>();
        Map<Integer, FlashSaleItem> byVariant = new HashMap<>();
        for (FlashSaleItem item : itemsOf(id)) {
            chosen.add(item.getVariant().getId());
            byVariant.put(item.getVariant().getId(), item);
        }
        List<FlashSaleForm.ItemForm> rows = new ArrayList<>();
        for (FlashSaleForm.ProductOption option : productOptions()) {
            for (ProductVariant v : option.variants()) {
                FlashSaleForm.ItemForm row = new FlashSaleForm.ItemForm();
                row.setVariantId(v.getId());
                FlashSaleItem saved = byVariant.get(v.getId());
                if (saved != null) {
                    row.setSelected(true);
                    row.setDiscountPercent(saved.getDiscountPercent());
                    row.setPromoQuantity(saved.getPromoQuantity());
                    row.setMaxPerCustomer(saved.getMaxPerCustomer());
                }
                rows.add(row);
            }
        }
        form.setItems(rows);
        return form;
    }

    public FlashSaleForm blankForm() {
        FlashSaleForm form = new FlashSaleForm();
        form.setStartAt(LocalDateTime.now().withSecond(0).withNano(0));
        form.setEndAt(LocalDateTime.now().plusDays(7).withSecond(0).withNano(0));
        List<FlashSaleForm.ItemForm> rows = new ArrayList<>();
        for (FlashSaleForm.ProductOption option : productOptions()) {
            for (ProductVariant v : option.variants()) {
                FlashSaleForm.ItemForm row = new FlashSaleForm.ItemForm();
                row.setVariantId(v.getId());
                rows.add(row);
            }
        }
        form.setItems(rows);
        return form;
    }

    @Transactional
    public FlashSale create(FlashSaleForm form, MultipartFile banner) {
        validate(form);
        FlashSale sale = new FlashSale();
        applyForm(sale, form);
        applyRecurringWindow(sale);
        sale.setCreatedAt(LocalDateTime.now());
        sale.setUpdatedAt(LocalDateTime.now());
        if (banner != null && !banner.isEmpty()) {
            sale.setBannerUrl(files.storePromoImage(banner, form.getName()));
        }
        FlashSale saved = sales.save(sale);
        saveItems(saved, form.selectedItems());
        invalidatePriceCache();
        return saved;
    }

    @Transactional
    public FlashSale update(Integer id, FlashSaleForm form, MultipartFile banner) {
        validate(form);
        FlashSale sale = getOrThrow(id);
        if (form.getVersion() != null) {
            sale.setVersion(form.getVersion());
        }
        String oldBanner = sale.getBannerUrl();
        applyForm(sale, form);
        applyRecurringWindow(sale);
        sale.setUpdatedAt(LocalDateTime.now());
        if (banner != null && !banner.isEmpty()) {
            sale.setBannerUrl(files.storePromoImage(banner, form.getName()));
            deleteBannerFile(oldBanner);
        }
        FlashSale saved = sales.save(sale);
        items.deleteByFlashSaleId(id);
        // deleteBy... cua Spring Data chi goi em.remove() (xoa that luc flush),
        // ma Hibernate flush INSERT truoc DELETE nen phai day DELETE xuong DB
        // ngay tai day, khong thi chen muc moi se dung khoa uq_flash_item.
        items.flush();
        saveItems(saved, form.selectedItems());
        invalidatePriceCache();
        return saved;
    }

    @Transactional
    public void setStatus(Integer id, FlashSaleStatus status) {
        FlashSale sale = getOrThrow(id);
        sale.setStatus(status);
        sale.setUpdatedAt(LocalDateTime.now());
        applyRecurringWindow(sale);
        sales.save(sale);
        invalidatePriceCache();
    }

    @Transactional
    public void delete(Integer id) {
        FlashSale sale = getOrThrow(id);
        for (FlashSaleItem item : itemsOf(id)) {
            if (soldCount(sale, item) > 0) {
                throw new IllegalArgumentException("Không thể xóa chương trình đã phát sinh đơn hàng"
                        + " (sản phẩm " + item.getVariant().getProduct().getName() + " đã bán trong chương trình).");
            }
        }
        String banner = sale.getBannerUrl();
        items.deleteByFlashSaleId(id);
        sales.delete(sale);
        deleteBannerFile(banner);
        invalidatePriceCache();
    }

    /** Ket qua xoa nhieu: so chuong trinh da xoa, so chuong trinh bo qua vi da phat sinh don. */
    public record BulkDeleteResult(int deleted, int skipped) {
    }

    /** Xoa nhieu chuong trinh: chuong trinh nao da phat sinh don thi bo qua. */
    @Transactional
    public BulkDeleteResult bulkDelete(List<Integer> ids) {
        int deleted = 0;
        int skipped = 0;
        for (Integer id : ids) {
            if (!sales.existsById(id)) {
                continue;
            }
            try {
                delete(id);
                deleted++;
            } catch (IllegalArgumentException e) {
                skipped++;
            }
        }
        return new BulkDeleteResult(deleted, skipped);
    }

    public void invalidatePriceCache() {
        priceCacheAt = 0;
    }

    /** Chuong trinh lap lai hang ngay: khung gio (startAt/endAt) chi la lan chay
        gan nhat, job truot no sang ngay hom sau khi het gio, chi trong khoang
        [recurringStartDate, recurringEndDate]. So luong khuyen mai va gioi han
        mua/khach tu tinh lai tu dau moi ngay vi soldCount chi dem don trong
        khung gio hien tai. */
    private void applyRecurringWindow(FlashSale sale) {
        if (!sale.isRecurringDaily() || sale.getRecurringStartTime() == null
                || sale.getRecurringEndTime() == null
                || sale.getRecurringStartDate() == null || sale.getRecurringEndDate() == null) {
            return;
        }
        // Chi truot khi cua so hien tai da het (tao moi / mo lai sau khi tam dung);
        // dang dien ra thi giu nguyen de khong cat ngang chuong trinh.
        if (sale.getEndAt() != null && !sale.getEndAt().isBefore(LocalDateTime.now())) {
            return;
        }
        LocalDateTime[] window = nextDailyWindow(sale.getRecurringStartTime(),
                sale.getRecurringEndTime(), sale.getRecurringStartDate(),
                sale.getRecurringEndDate(), LocalDateTime.now());
        if (window == null) {
            return; // Het ngay ket thuc: giu cua so cuoi, chuong trinh hien "Da ket thuc".
        }
        sale.setStartAt(window[0]);
        sale.setEndAt(window[1]);
    }

    /** Lan chay ke tiep cua khung gio co dinh trong ngay, chi trong khoang
        [startDate, endDate]. Qua dem (vd 22:00-02:00) thi cua so keo sang ngay
        hom sau. Het ngay ket thuc thi tra ve null (chuong trinh dung, khong
        truot nua). */
    private LocalDateTime[] nextDailyWindow(LocalTime start, LocalTime end,
                                            LocalDate startDate, LocalDate endDate,
                                            LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        if (today.isBefore(startDate)) {
            today = startDate;
        }
        if (today.isAfter(endDate)) {
            return null;
        }
        LocalDateTime startAt;
        LocalDateTime endAt;
        if (end.isAfter(start)) {
            startAt = LocalDateTime.of(today, start);
            endAt = LocalDateTime.of(today, end);
            if (!endAt.isAfter(now)) {
                if (today.plusDays(1).isAfter(endDate)) {
                    return null;
                }
                startAt = startAt.plusDays(1);
                endAt = endAt.plusDays(1);
            }
        } else if (now.toLocalTime().isBefore(end)
                && !today.minusDays(1).isBefore(startDate)) {
            // Qua dem, dang trong cua so bat dau tu hom qua.
            startAt = LocalDateTime.of(today.minusDays(1), start);
            endAt = LocalDateTime.of(today, end);
        } else {
            startAt = LocalDateTime.of(today, start);
            endAt = LocalDateTime.of(today.plusDays(1), end);
            if (startAt.toLocalDate().isAfter(endDate)) {
                return null;
            }
        }
        return new LocalDateTime[]{startAt, endAt};
    }

    /** Chay moi 5 phut: chuong trinh lap lai hang ngay nao da het gio thi truot
        khung gio sang ngay hom sau. Moi lan luu la 1 transaction rieng cua
        repository nen 1 chuong trinh bi khoa lac quan khong anh huong cac
        chuong trinh khac. */
    @Scheduled(initialDelay = 60000, fixedRate = 300000)
    public void slideRecurringWindows() {
        LocalDateTime now = LocalDateTime.now();
        for (FlashSale sale : sales.findByRecurringDailyTrueAndStatus(FlashSaleStatus.PUBLISHED)) {
            if (sale.getRecurringStartTime() == null || sale.getRecurringEndTime() == null
                    || sale.getRecurringStartDate() == null || sale.getRecurringEndDate() == null
                    || sale.getEndAt() == null || !sale.getEndAt().isBefore(now)) {
                continue;
            }
            try {
                LocalDateTime[] window = nextDailyWindow(sale.getRecurringStartTime(),
                        sale.getRecurringEndTime(), sale.getRecurringStartDate(),
                        sale.getRecurringEndDate(), now);
                if (window == null) {
                    continue; // Het ngay ket thuc: khong truot nua.
                }
                sale.setStartAt(window[0]);
                sale.setEndAt(window[1]);
                sale.setUpdatedAt(now);
                sales.save(sale);
                invalidatePriceCache();
            } catch (OptimisticLockingFailureException ignored) {
                // Admin dang sua cung luc: bo qua, job lan sau truot lai.
            }
        }
    }

    private Map<Integer, FlashPrice> priceMap() {
        long nowMs = System.currentTimeMillis();
        if (nowMs - priceCacheAt < PRICE_CACHE_TTL_MS) {
            return priceCache;
        }
        synchronized (this) {
            if (System.currentTimeMillis() - priceCacheAt < PRICE_CACHE_TTL_MS) {
                return priceCache;
            }
            priceCache = buildPriceMap(LocalDateTime.now());
            priceCacheAt = System.currentTimeMillis();
            return priceCache;
        }
    }

    private Map<Integer, FlashPrice> buildPriceMap(LocalDateTime now) {
        Map<Integer, FlashPrice> result = new HashMap<>();
        for (FlashSaleItem item : items.findLiveItems(now)) {
            FlashSale sale = item.getFlashSale();
            ProductVariant variant = item.getVariant();
            if (variant.getPrice() == null) {
                continue;
            }
            long sold = orderDetails.soldInPeriod(variant.getId(),
                    sale.getStartAt(), sale.getEndAt(), EXCLUDED_ORDER_STATUS);
            if (sold >= item.getPromoQuantity()) {
                continue;
            }
            BigDecimal flash = variant.getPrice()
                    .multiply(BigDecimal.valueOf(100 - item.getDiscountPercent()))
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
            BigDecimal display = variant.displayPrice();
            BigDecimal effective = display != null && display.compareTo(flash) < 0 ? display : flash;
            int percent = ProductCard.discountPercentOf(variant.getPrice(), effective);
            FlashPrice candidate = new FlashPrice(effective, percent, item.getPromoQuantity(),
                    sold, item.getMaxPerCustomer(), sale.getId(), sale.getName(), sale.getEndAt());
            FlashPrice current = result.get(variant.getId());
            // Gia thap nhat thang; hoa gia thi chuong trinh ket thuc som hon thang
            // (de the san pham va gioi han mua/khach tinh theo dung chuong trinh do).
            if (current == null || effective.compareTo(current.price()) < 0
                    || (effective.compareTo(current.price()) == 0
                    && sale.getEndAt().isBefore(current.endAt()))) {
                result.put(variant.getId(), candidate);
            }
        }
        return result;
    }

    private void applyForm(FlashSale sale, FlashSaleForm form) {
        sale.setName(form.getName().trim());
        sale.setDescription(form.getDescription() == null || form.getDescription().isBlank()
                ? null : form.getDescription().trim());
        // Chuong trinh lap lai hang ngay: o nhap ngay gio bi tat nen form khong gui
        // startAt/endAt; giu nguyen cua so hien tai (dang dien ra thi khong bi cat
        // ngang khi doi gio), applyRecurringWindow se tinh lan chay ke tiep.
        if (!form.isRecurringDaily()) {
            sale.setStartAt(form.getStartAt());
            sale.setEndAt(form.getEndAt());
        }
        sale.setStatus(FlashSaleStatus.valueOf(form.getStatus()));
        sale.setRecurringDaily(form.isRecurringDaily());
        sale.setRecurringStartTime(form.getRecurringStartTime());
        sale.setRecurringEndTime(form.getRecurringEndTime());
        sale.setRecurringStartDate(form.getRecurringStartDate());
        sale.setRecurringEndDate(form.getRecurringEndDate());
        if (form.getBannerUrl() != null && !form.getBannerUrl().isBlank()) {
            sale.setBannerUrl(form.getBannerUrl().trim());
        }
    }

    private void saveItems(FlashSale sale, List<FlashSaleForm.ItemForm> selected) {
        for (FlashSaleForm.ItemForm row : selected) {
            ProductVariant variant = variants.findById(row.getVariantId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Không tìm thấy biến thể sản phẩm #" + row.getVariantId()));
            if (!Boolean.TRUE.equals(variant.getIsActive())) {
                throw new IllegalArgumentException(
                        "Biến thể " + variant.getProduct().getName() + " đã ngừng bán.");
            }
            FlashSaleItem item = new FlashSaleItem();
            item.setFlashSale(sale);
            item.setVariant(variant);
            item.setDiscountPercent(row.getDiscountPercent());
            item.setPromoQuantity(row.getPromoQuantity());
            item.setMaxPerCustomer(row.getMaxPerCustomer());
            items.save(item);
        }
    }

    private void validate(FlashSaleForm form) {
        if (form.getName() == null || form.getName().isBlank()) {
            throw new IllegalArgumentException("Tên chương trình không được để trống");
        }
        if (form.isRecurringDaily()) {
            if (form.getRecurringStartDate() == null || form.getRecurringEndDate() == null) {
                throw new IllegalArgumentException("Vui lòng chọn ngày bắt đầu và ngày kết thúc lặp lại hằng ngày");
            }
            if (form.getRecurringEndDate().isBefore(form.getRecurringStartDate())) {
                throw new IllegalArgumentException("Ngày kết thúc phải từ ngày bắt đầu trở đi");
            }
            if (form.getRecurringStartTime() == null || form.getRecurringEndTime() == null) {
                throw new IllegalArgumentException("Vui lòng chọn giờ bắt đầu và giờ kết thúc lặp lại hằng ngày");
            }
            if (form.getRecurringStartTime().equals(form.getRecurringEndTime())) {
                throw new IllegalArgumentException("Giờ bắt đầu phải khác giờ kết thúc");
            }
        } else {
            if (form.getStartAt() == null || form.getEndAt() == null) {
                throw new IllegalArgumentException("Vui lòng chọn thời gian bắt đầu và kết thúc");
            }
            if (!form.getEndAt().isAfter(form.getStartAt())) {
                throw new IllegalArgumentException("Thời gian kết thúc phải sau thời gian bắt đầu");
            }
        }
        try {
            FlashSaleStatus.valueOf(form.getStatus());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ");
        }
        List<FlashSaleForm.ItemForm> selected = form.selectedItems();
        if (selected.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất 1 sản phẩm cho chương trình");
        }
        Set<Integer> seen = new HashSet<>();
        for (FlashSaleForm.ItemForm row : selected) {
            if (row.getVariantId() == null || !seen.add(row.getVariantId())) {
                throw new IllegalArgumentException("Danh sách sản phẩm có mục trùng lặp");
            }
            if (row.getDiscountPercent() == null
                    || row.getDiscountPercent() < 1 || row.getDiscountPercent() > 99) {
                throw new IllegalArgumentException("Phần trăm giảm phải từ 1% đến 99%");
            }
            if (row.getPromoQuantity() == null || row.getPromoQuantity() < 1) {
                throw new IllegalArgumentException("Số lượng khuyến mãi phải từ 1 trở lên");
            }
            if (row.getMaxPerCustomer() != null && row.getMaxPerCustomer() < 1) {
                throw new IllegalArgumentException("Giới hạn mua phải từ 1 trở lên");
            }
        }
    }

    private void deleteBannerFile(String bannerUrl) {
        if (bannerUrl == null || !bannerUrl.startsWith("/images/promo/flash-sale-")) {
            return;
        }
        try {
            Path file = Paths.get("src/main/resources/static", bannerUrl);
            Files.deleteIfExists(file);
        } catch (Exception ignored) {
            // Xoa file banner that bai khong duoc chan nghiep vu chinh.
        }
    }
}
