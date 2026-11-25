package com.luminous.controller.account;

import com.luminous.security.CustomUserDetails;
import com.luminous.service.auth.AuthService;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/account/profile")
public class GoogleLinkController {

    private final AuthService authService;
    private final ObjectProvider<ClientRegistrationRepository> clientRegistrations;

    public GoogleLinkController(AuthService authService,
                                ObjectProvider<ClientRegistrationRepository> clientRegistrations) {
        this.authService = authService;
        this.clientRegistrations = clientRegistrations;
    }

    @GetMapping("/link-google")
    public String linkGoogle(@AuthenticationPrincipal CustomUserDetails details, HttpSession session) {
        if (clientRegistrations.getIfAvailable() == null) {
            return "redirect:/auth/oauth-chua-cau-hinh";
        }
        session.setAttribute(AuthService.GOOGLE_LINK_USER_ID, details.getUser().getId());
        session.removeAttribute(AuthService.GOOGLE_LINKED);
        return "redirect:/oauth2/authorization/google";
    }

    @PostMapping("/unlink-google")
    public String unlinkGoogle(@AuthenticationPrincipal CustomUserDetails details,
                               RedirectAttributes redirect) {
        try {
            com.luminous.model.User updated = authService.unlinkGoogle(details.getUser().getId());
            // DB da xoa lien ket nhung principal trong phien van giu ban User
            // cu: lam moi principal de reload khong hien lai "Da lien ket".
            authService.refreshSessionPrincipal(details.getUser().getId());
            if (updated.isGoogleLinked()) {
                // Bao loi thay vi bao thanh cong trong khi trang thai khong doi.
                redirect.addAttribute("linkError", "Hủy liên kết chưa thành công, vui lòng thử lại");
                return "redirect:/account/profile";
            }
        } catch (IllegalArgumentException e) {
            redirect.addAttribute("linkError", e.getMessage());
            return "redirect:/account/profile";
        }
        redirect.addAttribute("unlinked", "google");
        return "redirect:/account/profile";
    }
}
