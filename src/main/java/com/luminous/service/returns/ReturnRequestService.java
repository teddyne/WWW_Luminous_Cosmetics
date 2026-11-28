package com.luminous.service.returns;

import com.luminous.dto.ReturnForm;
import com.luminous.model.Orders;
import com.luminous.model.Payment;
import com.luminous.model.ReturnRequest;
import com.luminous.model.ReturnRequestMedia;
import com.luminous.model.User;
import com.luminous.model.enums.OrderStatus;
import com.luminous.model.enums.RefundMethod;
import com.luminous.model.enums.ReturnRequestStatus;
import com.luminous.repository.returns.ReturnRequestMediaRepository;
import com.luminous.repository.returns.ReturnRequestRepository;
import com.luminous.service.FileStorageService;
import com.luminous.service.admin.AdminOrderService;
import com.luminous.service.notification.NotificationService;
import com.luminous.service.refund.RefundService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Service
public class ReturnRequestService {

    /** Bang chung toi da: 5 anh + 1 video (giong danh gia), moi file <= 5MB. */
    public static final int MAX_IMAGES = 5;
    public static final int MAX_VIDEOS = 1;

    private final ReturnRequestRepository requests;
    private final ReturnRequestMediaRepository media;
    private final AdminOrderService adminOrders;
    private final RefundService refunds;
    private final NotificationService notifications;
    private final FileStorageService fileStorage;

    public ReturnRequestService(ReturnRequestRepository requests,
                                ReturnRequestMediaRepository media,
                                AdminOrderService adminOrders,
                                RefundService refunds,
                                NotificationService notifications,
                                FileStorageService fileStorage) {
        this.requests = requests;
        this.media = media;
        this.adminOrders = adminOrders;
        this.refunds = refunds;
        this.notifications = notifications;
        this.fileStorage = fileStorage;
    }

    /** Gui yeu cau tra hang: chi tao ban ghi PENDING, don giu nguyen trang thai. */
    @Transactional
    public ReturnRequest submit(Orders order, User user, ReturnForm form,
                                String finalReason, MultipartFile[] evidence) {
        if (pendingFor(order.getId()).isPresent()) {
            throw new IllegalStateException("Đơn này đang có yêu cầu trả hàng chờ duyệt");
        }
        Payment payment = adminOrders.paymentOf(order.getId());
        boolean refundable = RefundService.isRefundable(order, payment);
        RefundMethod method = refundable ? RefundMethod.from(form.getRefundMethod()) : null;
        if (refundable && method == null) {
            throw new IllegalArgumentException("Vui lòng chọn hình thức hoàn tiền");
        }
        List<MultipartFile> files = validEvidence(form.getSituation(), evidence);
        ReturnRequest request = new ReturnRequest();
        request.setOrder(order);
        request.setUser(user);
        request.setSituation(form.getSituation());
        request.setReason(finalReason);
        request.setNote(form.getNote() == null || form.getNote().isBlank() ? null : form.getNote().trim());
        request.setRefundMethod(method);
        request.setRefundBankName(method == RefundMethod.BANK ? trimOrNull(form.getRefundBankName()) : null);
        request.setRefundAccountNumber(method == RefundMethod.BANK ? trimOrNull(form.getRefundAccountNumber()) : null);
        request.setRefundAccountHolder(method == RefundMethod.BANK ? trimOrNull(form.getRefundAccountHolder()) : null);
        request.setRefundMomoPhone(method == RefundMethod.MOMO ? trimOrNull(form.getRefundMomoPhone()) : null);
        request.setStatus(ReturnRequestStatus.PENDING);
        requests.save(request);
        for (MultipartFile file : files) {
            boolean video = file.getContentType() != null && file.getContentType().startsWith("video/");
            String url;
            try {
                url = video
                        ? fileStorage.storeVideo(file, "returns", "return-" + order.getOrderCode())
                        : fileStorage.store(file, "returns", "return-" + order.getOrderCode());
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("Không lưu được bằng chứng: " + e.getMessage());
            }
            if (url == null) {
                continue;
            }
            ReturnRequestMedia row = new ReturnRequestMedia();
            row.setRequest(request);
            row.setMediaType(video ? "VIDEO" : "IMAGE");
            row.setMediaUrl(url);
            media.save(row);
        }
        notifications.notifyShopEvent("RETURN",
                "Yêu cầu trả hàng mới — " + order.getOrderCode(),
                "Đơn " + order.getOrderCode() + " — " + finalReason + ". Mở chi tiết đơn để duyệt.",
                "/admin/orders/" + order.getId());
        return request;
    }

    /** Khach huy yeu cau cua minh khi con PENDING: don giu nguyen, gui lai duoc. */
    @Transactional
    public ReturnRequest cancel(Integer orderId, Integer userId) {
        ReturnRequest request = pendingFor(orderId)
                .orElseThrow(() -> new IllegalArgumentException("Đơn này không có yêu cầu trả hàng đang chờ duyệt"));
        if (request.getUser() == null || !userId.equals(request.getUser().getId())) {
            throw new IllegalArgumentException("Không hủy được yêu cầu trả hàng này");
        }
        request.setStatus(ReturnRequestStatus.CANCELLED);
        request.setUpdatedAt(LocalDateTime.now());
        requests.save(request);
        notifications.notifyShopEvent("RETURN",
                "Khách đã hủy yêu cầu trả hàng — " + request.getOrder().getOrderCode(),
                "Đơn " + request.getOrder().getOrderCode() + ": khách đã hủy yêu cầu trả hàng.",
                "/admin/orders/" + request.getOrder().getId());
        return request;
    }

    /**
     * Admin duyet: don sang RETURNED (tra kho/diem, tao hoan tien) roi ap
     * hinh thuc hoan tien khach da chon. Thong bao cho khach di theo
     * changeStatus (trang thai don) + applyCustomerChoice (hoan tien).
     */
    @Transactional
    public ReturnRequest approve(Integer requestId, Integer adminId, String adminName) {
        ReturnRequest request = requests.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu trả hàng"));
        if (request.getStatus() != ReturnRequestStatus.PENDING) {
            throw new IllegalStateException("Yêu cầu này đã được xử lý trước đó");
        }
        Orders order = request.getOrder();
        if (order.getStatus() != OrderStatus.DELIVERED && order.getStatus() != OrderStatus.COMPLETED) {
            throw new IllegalStateException("Đơn đã đổi trạng thái, không duyệt được yêu cầu này nữa");
        }
        String reason = request.getReason()
                + (request.getNote() == null || request.getNote().isBlank() ? "" : " — " + request.getNote());
        adminOrders.changeStatus(order.getId(), "RETURNED", reason);
        Payment payment = adminOrders.paymentOf(order.getId());
        if (RefundService.isRefundable(order, payment) && request.getRefundMethod() != null) {
            refunds.applyCustomerChoice(order, payment, request.getRefundMethod(),
                    request.getRefundBankName(), request.getRefundAccountNumber(),
                    request.getRefundAccountHolder(), request.getRefundMomoPhone());
        }
        request.setStatus(ReturnRequestStatus.APPROVED);
        request.setReviewedBy(adminId);
        request.setReviewedAt(LocalDateTime.now());
        request.setUpdatedAt(LocalDateTime.now());
        return requests.save(request);
    }

    /** Admin tu choi: don giu nguyen, bao khach ly do de gui lai (neu con han). */
    @Transactional
    public ReturnRequest reject(Integer requestId, Integer adminId, String adminName, String adminNote) {
        ReturnRequest request = requests.findById(requestId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu trả hàng"));
        if (request.getStatus() != ReturnRequestStatus.PENDING) {
            throw new IllegalStateException("Yêu cầu này đã được xử lý trước đó");
        }
        if (adminNote == null || adminNote.isBlank()) {
            throw new IllegalArgumentException("Vui lòng nhập lý do từ chối");
        }
        request.setStatus(ReturnRequestStatus.REJECTED);
        request.setAdminNote(adminNote.trim());
        request.setReviewedBy(adminId);
        request.setReviewedAt(LocalDateTime.now());
        request.setUpdatedAt(LocalDateTime.now());
        requests.save(request);
        Orders order = request.getOrder();
        if (order.getUser() != null) {
            notifications.notify(order.getUser().getId(), "RETURN",
                    "Yêu cầu trả hàng đã bị từ chối — " + order.getOrderCode(),
                    "Lý do: " + adminNote.trim() + ". Nếu cần hỗ trợ thêm, hãy liên hệ shop.",
                    "/account/orders/" + order.getId());
        }
        return request;
    }

    @Transactional(readOnly = true)
    public Optional<ReturnRequest> pendingFor(Integer orderId) {
        return requests.findTopByOrderIdAndStatus(orderId, ReturnRequestStatus.PENDING);
    }

    @Transactional(readOnly = true)
    public Optional<ReturnRequest> latestFor(Integer orderId) {
        return requests.findTopByOrderIdOrderByCreatedAtDesc(orderId);
    }

    @Transactional(readOnly = true)
    public List<ReturnRequestMedia> mediaOf(Integer requestId) {
        return media.findByRequestIdOrderByIdAsc(requestId);
    }

    @Transactional(readOnly = true)
    public Page<ReturnRequest> page(String status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        ReturnRequestStatus filter = ReturnRequestStatus.from(status);
        return filter == null
                ? requests.findAllByOrderByCreatedAtDesc(pageable)
                : requests.findByStatusOrderByCreatedAtDesc(filter, pageable);
    }

    @Transactional(readOnly = true)
    public long pendingCount() {
        return requests.countByStatus(ReturnRequestStatus.PENDING);
    }

    /**
     * Loc bang chung hop le: chi anh/video, toi da 5 anh + 1 video.
     * Tinh huong hang loi / sai / thieu (RECEIVED_DAMAGED) bat buoc co it
     * nhat 1 anh hoac video; tinh huong chua nhan / nhan thieu thi khong bat buoc.
     */
    private List<MultipartFile> validEvidence(String situation, MultipartFile[] evidence) {
        List<MultipartFile> files = new ArrayList<>();
        if (evidence != null) {
            for (MultipartFile file : evidence) {
                if (file == null || file.isEmpty()) {
                    continue;
                }
                String type = file.getContentType();
                if (type == null || (!type.startsWith("image/") && !type.startsWith("video/"))) {
                    throw new IllegalArgumentException("Bằng chứng chỉ nhận ảnh hoặc video");
                }
                files.add(file);
            }
        }
        long images = files.stream().filter(f -> f.getContentType().startsWith("image/")).count();
        long videos = files.stream().filter(f -> f.getContentType().startsWith("video/")).count();
        if (images > MAX_IMAGES || videos > MAX_VIDEOS) {
            throw new IllegalArgumentException("Bằng chứng tối đa 5 ảnh và 1 video");
        }
        if ("RECEIVED_DAMAGED".equals(situation) && files.isEmpty()) {
            throw new IllegalArgumentException(
                    "Vui lòng đính kèm ít nhất 1 ảnh hoặc video quay lại tình trạng hàng (hàng lỗi / sai / thiếu)");
        }
        return files;
    }

    private String trimOrNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
