package com.luminous.controller.auth;

import com.luminous.dto.RegisterForm;
import com.luminous.service.auth.AuthService;
import com.luminous.service.auth.VerificationService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.HashMap;
import java.util.Map;

/**
 * Dang nhap: Spring Security xu ly POST /login (xem SecurityConfig),
 * controller chi hien form. Dang ky: 2 buoc — bam "Gửi mã xác thực" de
 * nhan ma 6 so qua email/SMS, nhap ma vao form roi moi bam Dang ky.
 * AuthService doi ma dung moi tao tai khoan.
 */
@Tag(name = "Authentication", description = "Dang ky, gui ma xac thuc OTP")
@Controller
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping("/login")
    public String login() {
        return "auth/login";
    }

    /**
     * Gui ma xac thuc dang ky (goi bang fetch tu trang dang ky).
     * Kiem tra dinh dang + trung tai khoan truoc khi gui de khong gui
     * ma toi dia chi sai hoac da co tai khoan.
     */
    @Operation(summary = "Gui ma xac thuc dang ky", description = "Can CSRF token khi goi tu trinh duyet (403 neu thieu). Sai dinh dang: 400. Email/SDT da dang ky: 409. Gui lai qua nhanh: 429.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Da gui ma"),
            @ApiResponse(responseCode = "400", description = "Sai dinh dang email/SDT"),
            @ApiResponse(responseCode = "409", description = "Email/SDT da dang ky"),
            @ApiResponse(responseCode = "429", description = "Gui lai qua nhanh"),
            @ApiResponse(responseCode = "403", description = "Thieu CSRF token")
    })
    @PostMapping("/register/send-code")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> sendRegisterCode(@RequestParam String identifier) {
        Map<String, Object> body = new HashMap<>();
        try {
            VerificationService.SendResult result = authService.requestRegisterCode(identifier);
            body.put("ok", result.ok());
            if (result.ok()) {
                body.put("message", result.message());
                return ResponseEntity.ok(body);
            }
            body.put("error", result.message());
            // Gui lai qua nhanh (cooldown) -> 429; con lai -> 400.
            int status = result.message() != null && result.message().startsWith("Vui lòng đợi") ? 429 : 400;
            return ResponseEntity.status(status).body(body);
        } catch (IllegalArgumentException e) {
            body.put("ok", false);
            body.put("error", e.getMessage());
            // Trung tai khoan -> 409; sai dinh dang -> 400.
            int status = e.getMessage() != null && e.getMessage().contains("đã được đăng ký") ? 409 : 400;
            return ResponseEntity.status(status).body(body);
        }
    }

    @GetMapping("/register")
    public String registerForm(Model model) {
        if (!model.containsAttribute("form")) {
            model.addAttribute("form", new RegisterForm());
        }
        return "auth/register";
    }

    @PostMapping("/register")
    public String register(
            @Valid @ModelAttribute("form") RegisterForm form,
            BindingResult result,
            HttpSession session,
            Model model,
            RedirectAttributes redirect) {

        // Captcha: ma luu trong session khi tai anh /captcha.png
        String expected = (String) session.getAttribute("CAPTCHA_CODE");
        String captchaInput = form.getCaptcha() == null ? "" : form.getCaptcha().trim();
        if (expected == null || !expected.equalsIgnoreCase(captchaInput)) {
            result.rejectValue("captcha", "captcha.invalid", "Mã captcha không đúng, vui lòng nhập lại");
        }
        // Doi ma ngay sau khi dung (dung hay sai) de khong tai su dung lai ma cu.
        session.removeAttribute("CAPTCHA_CODE");

        if (result.hasErrors()) {
            return "auth/register";
        }
        try {
            authService.register(form);
        } catch (IllegalArgumentException | IllegalStateException e) {
            model.addAttribute("registerError", e.getMessage());
            return "auth/register";
        }
        redirect.addFlashAttribute("registered", true);
        return "redirect:/login";
    }
}
