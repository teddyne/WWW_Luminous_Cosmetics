package com.luminous.controller.admin;

import com.luminous.security.CustomUserDetails;
import com.luminous.service.returns.ReturnRequestService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Trang Trả hàng cua admin: danh sach yeu cau tra hang + duyet / tu choi. */
@Controller
@RequestMapping("/admin/returns")
public class AdminReturnController {

    private final ReturnRequestService returns;

    public AdminReturnController(ReturnRequestService returns) {
        this.returns = returns;
    }

    @GetMapping
    public String list(@RequestParam(required = false) String status,
                       @RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "20") int size,
                       Model model) {
        model.addAttribute("requests", returns.page(status, page, size));
        model.addAttribute("status", status);
        model.addAttribute("pendingCount", returns.pendingCount());
        model.addAttribute("baseUrl", "/admin/returns");
        model.addAttribute("pageQuery", AdminPageLinks.query("status", status));
        model.addAttribute("activeMenu", "returns");
        return "admin/returns";
    }

    /** Duyet: don sang RETURNED (tra kho/diem, tao hoan tien, ap hinh thuc khach da chon). */
    @PostMapping("/{id}/approve")
    public String approve(@PathVariable Integer id,
                          @RequestParam(required = false) String returnUrl,
                          @AuthenticationPrincipal CustomUserDetails details,
                          RedirectAttributes redirect) {
        try {
            var request = returns.approve(id, details.getUser().getId(), details.getUser().getFullName());
            redirect.addFlashAttribute("toast",
                    "Đã duyệt yêu cầu trả hàng đơn " + request.getOrder().getOrderCode() + ".");
            redirect.addFlashAttribute("toastType", "success");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("toast", e.getMessage());
            redirect.addFlashAttribute("toastType", "error");
        }
        return "redirect:" + (returnUrl != null && returnUrl.startsWith("/admin/") ? returnUrl : "/admin/returns");
    }

    /** Tu choi: don giu nguyen, bao khach ly do (bat buoc nhap). */
    @PostMapping("/{id}/reject")
    public String reject(@PathVariable Integer id,
                         @RequestParam(required = false) String adminNote,
                         @RequestParam(required = false) String returnUrl,
                         @AuthenticationPrincipal CustomUserDetails details,
                         RedirectAttributes redirect) {
        try {
            var request = returns.reject(id, details.getUser().getId(),
                    details.getUser().getFullName(), adminNote);
            redirect.addFlashAttribute("toast",
                    "Đã từ chối yêu cầu trả hàng đơn " + request.getOrder().getOrderCode() + ".");
            redirect.addFlashAttribute("toastType", "success");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("toast", e.getMessage());
            redirect.addFlashAttribute("toastType", "error");
        }
        return "redirect:" + (returnUrl != null && returnUrl.startsWith("/admin/") ? returnUrl : "/admin/returns");
    }
}
