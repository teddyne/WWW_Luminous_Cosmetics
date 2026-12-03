package com.luminous.config;

import com.luminous.model.User;
import com.luminous.repository.UserRepository;
import com.luminous.repository.skinquiz.SkinRoutineRepository;
import com.luminous.security.CustomUserDetails;
import com.luminous.service.auth.AuthService;
import com.luminous.service.auth.CustomOAuth2UserService;
import com.luminous.service.auth.CustomOidcUserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.SavedRequest;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        // Hash mau trong SQL la $2a$12$... -> BCrypt, khop voi encoder nay.
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http,
                                           UserRepository userRepository,
                                           SkinRoutineRepository routines,
                                           CustomOAuth2UserService oauth2UserService,
                                           CustomOidcUserService oidcUserService,
                                           ObjectProvider<ClientRegistrationRepository> clientRegistrations) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(
                        "/", "/menu", "/login", "/register", "/register/send-code",
                        "/captcha.png", "/blog", "/blog/**",
                        "/about", "/contact", "/support",
                        "/forgot-password", "/forgot-password/**", "/error", "/favicon.ico",
                        "/oauth2/**", "/login/oauth2/**",
                        "/css/**", "/js/**", "/images/**", "/products/**",
                        "/skin-quiz", "/skin-quiz/submit", "/my-routine", "/my-routine/building",
                        "/my-routine/buy-all",
                        "/cart", "/cart/**",
                        "/payment/vnpay/return", "/payment/vnpay/ipn",
                        "/payment/momo/return", "/payment/momo/ipn",
                        "/api/ai/chat", "/api/ai/chat/stream", "/api/ai/history", "/api/ai/status", "/api/ai/cart/add", "/api/ai/draft/**",
                        "/api/products/**", "/api/categories/**", "/api/vouchers/**", "/api/flash-sales/**",
                        "/api/cart/**",
                        "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**"
                ).permitAll()
                .requestMatchers("/api/ai/reindex").hasRole("ADMIN")
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                // /api/cart/** mo cho ca khach (guest cart theo session, giong trang /cart tren web);
                // chi /api/orders/** moi yeu cau dang nhap.
                .requestMatchers("/api/orders/**").hasAnyRole("CUSTOMER", "ADMIN")
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers("/orders", "/orders/**",
                        "/account", "/account/**", "/checkout", "/checkout/**",
                        "/skin-quiz", "/skin-quiz/**", "/my-routine", "/my-routine/**")
                    .hasAnyRole("CUSTOMER", "ADMIN")
                .anyRequest().authenticated()
            )
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**", "/payment/momo/ipn", "/payment/vnpay/ipn"))
            // Loi 401/403 o tang Security (chua toi controller nen @RestControllerAdvice
            // khong bat duoc): /api/** tra JSON {ok:false, error:...} de client/API
            // hieu duoc; trang web giu hanh vi cu (ve /login hoac 403 mac dinh).
            .exceptionHandling(ex -> ex
                    .authenticationEntryPoint(apiAwareEntryPoint())
                    .accessDeniedHandler(apiAwareDeniedHandler())
            )
            .formLogin(form -> form
                .loginPage("/login")
                .loginProcessingUrl("/login")
                .usernameParameter("username") // o nhap "email hoac so dien thoai"
                .passwordParameter("password")
                .successHandler(loginSuccessHandler(userRepository, routines))
                .failureUrl("/login?error")
                .permitAll()
            )
            .logout(logout -> logout
                .logoutUrl("/logout")
                .logoutSuccessUrl("/?logout")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID")
                .permitAll()
            )
            // "Luu mat khau" tren form Dang nhap: checkbox name="remember-me", giu 7 ngay.
            .rememberMe(remember -> remember
                .key("luminous-remember-me")
                .tokenValiditySeconds(7 * 24 * 3600)
                // Luon ghi nho phien dang nhap (ca form lan Google): cookie
                // remember-me song 7 ngay ke ca khi tat/mo lai app, vi
                // session trong bo nho cua Tomcat mat het khi app dung.
                // Dang xuat van xoa cookie nay.
                .alwaysRemember(true)
            );
        // Dang nhap bang Google: dung chung successHandler voi dang nhap
        // thuong (hoi trac nghiem lan dau, quay lai trang vua bi chan, xem
        // chu trinh vua lam luc con la khach...).
        // PHAI gan ca 2 service: Google tra ve ID token (scope openid) nen
        // Spring chay qua OIDC (.oidcUserService); chi gan .userService()
        // thi CustomOAuth2UserService khong bao gio duoc goi, principal se
        // la DefaultOidcUser (khong phai CustomUserDetails, khong co
        // ROLE_CUSTOMER) -> chon xong tai khoan Google, ve trang chu van
        // hien "chua dang nhap", /account bi chan 403.
        // CHI bat khi da cau hinh it nhat 1 provider trong properties:
        // Spring Boot chi tao bean ClientRegistrationRepository khi co
        // registration; goi .oauth2Login() luc chua co bean se lam app
        // khong khoi dong duoc ("required a bean of type
        // 'ClientRegistrationRepository' that could not be found").
        if (clientRegistrations.getIfAvailable() != null) {
            http.oauth2Login(oauth -> oauth
                .loginPage("/login")
                .authorizationEndpoint(endpoint -> endpoint.authorizationRequestResolver(
                        new GoogleLinkAuthorizationRequestResolver(clientRegistrations.getIfAvailable())))
                .userInfoEndpoint(userInfo -> userInfo
                    .userService(oauth2UserService)
                    .oidcUserService(oidcUserService))
                .successHandler(loginSuccessHandler(userRepository, routines))
                .failureHandler(googleFailureHandler(userRepository))
            );
        }
        return http.build();
    }

    /**
     * Chua dang nhap ma goi API can quyen: /api/** tra JSON 401 thay vi
     * redirect 302 ve /login (client goi API khong theo duoc redirect);
     * trang web giu nguyen redirect ve /login.
     */
    private AuthenticationEntryPoint apiAwareEntryPoint() {
        return (HttpServletRequest request, HttpServletResponse response,
                org.springframework.security.core.AuthenticationException exception) -> {
            if (request.getRequestURI() != null && request.getRequestURI().startsWith("/api/")) {
                writeApiError(response, HttpServletResponse.SC_UNAUTHORIZED,
                        "Bạn cần đăng nhập để thực hiện thao tác này.");
                return;
            }
            response.sendRedirect("/login");
        };
    }

    /**
     * Da dang nhap nhung thieu quyen: /api/** tra JSON 403; trang web tra 403 mac dinh.
     */
    private AccessDeniedHandler apiAwareDeniedHandler() {
        return (HttpServletRequest request, HttpServletResponse response,
                org.springframework.security.access.AccessDeniedException exception) -> {
            if (request.getRequestURI() != null && request.getRequestURI().startsWith("/api/")) {
                writeApiError(response, HttpServletResponse.SC_FORBIDDEN,
                        "Bạn không có quyền thực hiện thao tác này.");
                return;
            }
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        };
    }

    private void writeApiError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"ok\":false,\"error\":\"" + message + "\"}");
    }

    /**
     * That bai dang nhap Google: dang nhap thuong thi ve /login, con dang
     * lien ket tu Ho so (session con GOOGLE_LINK_USER_ID) thi ve Ho so kem
     * ly do (vi du Gmail da lien ket tai khoan khac). Luu y: Spring Security
     * xoa SecurityContext khi xac thuc that bai, nen khoi phuc lai phien
     * cua tai khoan dang lien ket de khach khong bi vang ra ngoai chi vi
     * chon nham Gmail; cookie remember-me thi mat theo (dang nhap lai o
     * lan mo trinh duyet sau neu can).
     */
    private AuthenticationFailureHandler googleFailureHandler(UserRepository userRepository) {
        return (HttpServletRequest request, HttpServletResponse response,
                org.springframework.security.core.AuthenticationException exception) -> {
            HttpSession session = request.getSession(false);
            Object linkUserId = session == null
                    ? null : session.getAttribute(AuthService.GOOGLE_LINK_USER_ID);
            if (linkUserId instanceof Integer id) {
                session.removeAttribute(AuthService.GOOGLE_LINK_USER_ID);
                session.removeAttribute(AuthService.GOOGLE_LINKED);
                userRepository.findById(id).ifPresent(user -> {
                    CustomUserDetails details = new CustomUserDetails(user);
                    SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(
                                    details, null, details.getAuthorities()));
                });
                String message = exception.getMessage() != null
                        ? exception.getMessage() : "Không liên kết được Gmail";
                response.sendRedirect("/account/profile?linkError="
                        + URLEncoder.encode(message, StandardCharsets.UTF_8));
                return;
            }
            response.sendRedirect("/login?error=oauth");
        };
    }

    /**
     * Sau khi dang nhap:
     * - ADMIN -> /admin.
     * - Khach vua lam trac nghiem xong roi dang nhap de luu ket qua: dua thang
     *   ve /my-routine de hien ket qua vua lam. Buoc nay PHAI dung truoc
     *   saved request: neu truoc do nguoi dung bam nham vao 1 trang can quyen
     *   (vi du /account) thi yeu cau do da luu san se dua ho di cho khac
     *   (vi du trang chao hoi /skin-quiz/welcome) thay vi thay ket qua vua lam.
     * - Neu truoc do bi chan o 1 trang can quyen (vi du /cart) thi quay lai trang do.
     * - CUSTOMER lan dau (chua duoc hoi trac nghiem, chua co chu trinh)
     *   -> /skin-quiz/welcome de hoi "co muon lam trac nghiem da khong?".
     *   Co o day KHONG danh dau asked ngay: neu user tat trinh duyet o trang
     *   welcome ma chua chon gi, lan dang nhap sau van hoi lai 1 lan nua.
     *   Chi khi chon "De sau" hoac lam xong trac nghiem thi asked moi = true
     *   (xem SkinQuizController), cac lan sau khong hoi nua.
     * - CUSTOMER con lai -> /.
     * Tai khoan mau cu (admin, thanhtruc...) chua co asked=true nen cung
     * se duoc hoi dung 1 lan o lan dang nhap ke tiep sau khi chay migration 002.
     */
    private AuthenticationSuccessHandler loginSuccessHandler(
            UserRepository userRepository, SkinRoutineRepository routines) {
        return (HttpServletRequest request, HttpServletResponse response, Authentication auth) -> {
            // Vua lien ket Gmail xong (khong phai dang nhap): ve Ho so.
            HttpSession session = request.getSession(false);
            if (session != null && Boolean.TRUE.equals(session.getAttribute(AuthService.GOOGLE_LINKED))) {
                session.removeAttribute(AuthService.GOOGLE_LINKED);
                session.removeAttribute(AuthService.GOOGLE_LINK_USER_ID);
                response.sendRedirect("/account/profile?linked=google");
                return;
            }
            boolean admin = auth.getPrincipal() instanceof CustomUserDetails details && details.isAdmin();
            if (admin) {
                response.sendRedirect("/admin");
                return;
            }
            // Khach vua lam trac nghiem xong roi dang nhap de luu ket qua:
            // dua thang ve /my-routine, ket qua tam trong session se duoc
            // chuyen xuong DB o do (xem SkinQuizController).
            if (request.getSession(false) != null
                    && request.getSession(false).getAttribute(
                            com.luminous.dto.GuestRoutineSession.SESSION_KEY) != null) {
                response.sendRedirect("/my-routine");
                return;
            }
            HttpSessionRequestCache cache = new HttpSessionRequestCache();
            SavedRequest saved = cache.getRequest(request, response);
            if (saved != null) {
                cache.removeRequest(request, response);
                response.sendRedirect(saved.getRedirectUrl());
                return;
            }
            String email = auth.getPrincipal() instanceof CustomUserDetails details
                    ? details.getUser().getEmail()
                    : auth.getName(); // OAuth2: getName() la sub/id, khong phai email
            User user = userRepository.findByEmail(email).orElse(null);
            if (user != null
                    && !Boolean.TRUE.equals(user.getSkinQuizAsked())
                    && routines.findByUserId(user.getId()).isEmpty()) {
                response.sendRedirect("/skin-quiz/welcome");
                return;
            }
            response.sendRedirect("/");
        };
    }
}
