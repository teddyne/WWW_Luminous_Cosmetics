package com.luminous.controller.admin;

import com.luminous.security.CustomUserDetails;
import com.luminous.service.notification.NotificationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import java.util.List;

/** Trang Thong bao cua admin: cac su kien can admin xu ly (tra hang, bao da tra...). */
@Controller
@RequestMapping("/admin/notifications")
public class AdminNotificationController {

    private final NotificationService notifications;

    public AdminNotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping
    public String list(@AuthenticationPrincipal CustomUserDetails details, Model model) {
        model.addAttribute("notificationList", notifications.listShopEvents());
        model.addAttribute("unread", notifications.shopUnreadCount());
        model.addAttribute("activeMenu", "notifications");
        return "admin/notifications";
    }

    /** Danh dau tat ca la da doc. */
    @PostMapping("/read-all")
    public String readAll(@AuthenticationPrincipal CustomUserDetails details) {
        notifications.markAllShopRead();
        return "redirect:/admin/notifications";
    }

    /** Xoa nhieu su kien chung cua shop da chon (chi nhan bulkAction=delete). */
    @PostMapping("/bulk")
    public String bulk(@AuthenticationPrincipal CustomUserDetails details,
                       @RequestParam(required = false) List<Integer> ids,
                       @RequestParam String bulkAction,
                       RedirectAttributes redirect) {
        if (ids == null || ids.isEmpty() || !"delete".equals(bulkAction)) {
            redirect.addFlashAttribute("toast", "Chưa chọn thông báo nào để xóa");
            redirect.addFlashAttribute("toastType", "error");
            return "redirect:/admin/notifications";
        }
        int deleted = notifications.deleteShopEvents(ids);
        redirect.addFlashAttribute("toast", "Đã xóa " + deleted + " thông báo");
        redirect.addFlashAttribute("toastType", "success");
        return "redirect:/admin/notifications";
    }

    /** Bam vao 1 thong bao: danh dau da doc roi mo link dich (chi link noi bo admin). */
    @GetMapping("/{id}/open")
    public String open(@PathVariable Integer id,
                       @AuthenticationPrincipal CustomUserDetails details) {
        var target = notifications.listShopEvents().stream()
                .filter(n -> id.equals(n.getId())).findFirst().orElse(null);
        if (target == null) {
            return "redirect:/admin/notifications";
        }
        notifications.markShopRead(id);
        String link = target.getLink();
        if (link == null || link.isBlank() || !link.startsWith("/admin/")) {
            return "redirect:/admin/notifications";
        }
        return "redirect:" + link;
    }
}
