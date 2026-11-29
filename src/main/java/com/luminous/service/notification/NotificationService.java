package com.luminous.service.notification;

import com.luminous.model.Notification;
import com.luminous.model.Orders;
import com.luminous.model.User;
import com.luminous.repository.notification.NotificationRepository;
import com.luminous.repository.order.OrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final OrderRepository orders;

    public NotificationService(NotificationRepository notifications, OrderRepository orders) {
        this.notifications = notifications;
        this.orders = orders;
    }

    @Transactional
    public Notification notify(Integer userId, String type, String title, String message, String link) {
        if (userId == null) {
            return null;
        }
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setType(type);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setLink(link);
        notification.setIsRead(false);
        notification.setCreatedAt(LocalDateTime.now());
        return notifications.save(notification);
    }

    /**
     * Su kien chung cua shop cho trang quan tri (khach dat don, tra hang, bao
     * da tra): chi 1 dong chung cho ca shop, khong gan vao tai khoan admin
     * nao. Link luon tro thang toi chi tiet don tuong ung de admin xu ly.
     */
    @Transactional
    public Notification notifyShopEvent(String type, String title, String message, String link) {
        Notification notification = new Notification();
        notification.setUserId(null);
        notification.setScope("ADMIN");
        notification.setType(type);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setLink(link);
        notification.setIsRead(false);
        notification.setCreatedAt(LocalDateTime.now());
        return notifications.save(notification);
    }

    /** Danh sach su kien chung cua shop (trang Thong bao admin), moi nhat truoc. */
    @Transactional(readOnly = true)
    public List<Notification> listShopEvents() {
        return notifications.findByScopeOrderByCreatedAtDesc("ADMIN");
    }

    /** So su kien chung cua shop chua doc (huy hieu chuong o topbar admin). */
    @Transactional(readOnly = true)
    public long shopUnreadCount() {
        return notifications.countByScopeAndIsReadFalse("ADMIN");
    }

    @Transactional
    public void markAllShopRead() {
        notifications.markAllReadByScope("ADMIN");
    }

    /** Bam vao 1 su kien cua shop: danh dau da doc (chi dong scope ADMIN). */
    @Transactional
    public void markShopRead(Integer notificationId) {
        notifications.findById(notificationId).ifPresent(n -> {
            if ("ADMIN".equals(n.getScope()) && !Boolean.TRUE.equals(n.getIsRead())) {
                n.setIsRead(true);
                notifications.save(n);
            }
        });
    }

    @Transactional(readOnly = true)
    public List<Notification> listForUser(Integer userId) {
        return notifications.findByUserIdOrderByCreatedAtDesc(userId);
    }

    @Transactional(readOnly = true)
    public long unreadCount(Integer userId) {
        return notifications.countByUserIdAndIsReadFalse(userId);
    }

    @Transactional
    public void markAllRead(Integer userId) {
        notifications.markAllRead(userId);
    }

    @Transactional
    public void markRead(Integer userId, Integer notificationId) {
        notifications.findById(notificationId).ifPresent(n -> {
            if (userId.equals(n.getUserId()) && !Boolean.TRUE.equals(n.getIsRead())) {
                n.setIsRead(true);
                notifications.save(n);
            }
        });
    }

    /** Xoa nhieu thong bao ca nhan da chon (chi xoa dung thong bao cua tai
        khoan do, id cua nguoi khac gui kem se bi bo qua). Tra ve so dong da xoa. */
    @Transactional
    public int deleteForUser(Integer userId, List<Integer> ids) {
        if (userId == null || ids == null || ids.isEmpty()) {
            return 0;
        }
        return (int) notifications.deleteByIdInAndUserId(ids, userId);
    }

    /** Xoa nhieu su kien chung cua shop da chon (chi xoa dong scope ADMIN).
        Tra ve so dong da xoa. */
    @Transactional
    public int deleteShopEvents(List<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return 0;
        }
        return (int) notifications.deleteByIdInAndScope(ids, "ADMIN");
    }

    /** Lan dau mo trang Thong bao: sinh 1 thong bao cho moi don da co (toi da 20 don gan nhat). */
    @Transactional
    public void ensureSeededFromOrders(User user) {
        if (notifications.countByUserId(user.getId()) > 0) {
            return;
        }
        List<Orders> list = orders.findByUserIdOrderByOrderDateDesc(user.getId());
        list.stream().limit(20).forEach(order -> {
            Notification n = new Notification();
            n.setUserId(user.getId());
            n.setType("ORDER");
            n.setTitle("Đơn hàng " + order.getOrderCode());
            n.setMessage("Trạng thái hiện tại: " + order.getStatus().label() + ".");
            n.setLink("/account/orders");
            n.setIsRead(false);
            n.setCreatedAt(order.getOrderDate() != null ? order.getOrderDate() : LocalDateTime.now());
            notifications.save(n);
        });
    }
}
