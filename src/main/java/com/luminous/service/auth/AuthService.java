package com.luminous.service.auth;

import com.luminous.dto.RegisterForm;
import com.luminous.model.Role;
import com.luminous.model.User;
import com.luminous.repository.RoleRepository;
import com.luminous.repository.UserRepository;
import com.luminous.security.CustomUserDetails;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import jakarta.servlet.http.HttpSession;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.UUID;

@Service
public class AuthService {
    private final UserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder passwords;
    private final VerificationService verification;

    public AuthService(UserRepository users, RoleRepository roles, PasswordEncoder passwords,
                       VerificationService verification) {
        this.users = users;
        this.roles = roles;
        this.passwords = passwords;
        this.verification = verification;
    }

    /** Gui ma xac thuc dang ky: chi gui khi dinh danh dung dinh dang va chua co tai khoan. */
    public VerificationService.SendResult requestRegisterCode(String rawIdentifier) {
        String identifier = VerificationService.normalize(rawIdentifier);
        checkIdentifierFormat(identifier);
        if (VerificationService.isEmail(identifier) ? users.existsByEmail(identifier)
                : users.existsByPhone(identifier)) {
            throw new IllegalArgumentException(VerificationService.isEmail(identifier)
                    ? "Email này đã được đăng ký"
                    : "Số điện thoại này đã được đăng ký");
        }
        return verification.sendCode(identifier, VerificationService.Purpose.REGISTER);
    }

    /** Gui ma dat lai mat khau: chi gui khi tai khoan da ton tai. */
    public VerificationService.SendResult requestResetCode(String rawIdentifier) {
        String identifier = VerificationService.normalize(rawIdentifier);
        checkIdentifierFormat(identifier);
        if (findByIdentifier(identifier) == null) {
            throw new IllegalArgumentException("Email/số điện thoại này chưa đăng ký tài khoản");
        }
        return verification.sendCode(identifier, VerificationService.Purpose.RESET_PASSWORD);
    }

    private void checkIdentifierFormat(String identifier) {
        if (VerificationService.isEmail(identifier)) {
            if (!identifier.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                throw new IllegalArgumentException("Email không hợp lệ");
            }
        } else if (!identifier.matches("^0\\d{9}$")) {
            throw new IllegalArgumentException("Số điện thoại phải bắt đầu bằng 0 và đủ 10 số");
        }
    }

    private User findByIdentifier(String identifier) {
        return VerificationService.isEmail(identifier)
                ? users.findByEmail(identifier).orElse(null)
                : users.findByPhone(identifier).orElse(null);
    }

    /** Dat lai mat khau: doi ma OTP dung (ma het han hoac sai qua 5 lan thi that bai). */
    @Transactional
    public void resetPassword(String rawIdentifier, String code, String newPassword) {
        String identifier = VerificationService.normalize(rawIdentifier);
        if (!verification.verify(identifier, code, VerificationService.Purpose.RESET_PASSWORD)) {
            throw new IllegalArgumentException("Mã xác thực không đúng hoặc đã hết hạn, vui lòng gửi lại mã mới");
        }
        User user = findByIdentifier(identifier);
        if (user == null) {
            throw new IllegalArgumentException("Email/số điện thoại này chưa đăng ký tài khoản");
        }
        user.setPassword(passwords.encode(newPassword));
        users.save(user);
    }

    /**
     * Session key ghi y dinh lien ket: GoogleLinkController dat truoc khi
     * chuyen sang Google, CustomOidcUserService / CustomOAuth2UserService
     * doc o callback de biet phai lien ket vao tai khoan DANG DANG NHAP
     * thay vi tim/tao theo email (xem resolveOAuthUser).
     */
    public static final String GOOGLE_LINK_USER_ID = "GOOGLE_LINK_USER_ID";
    /** Session key bao lien ket vua xong, de success handler dua ve Ho so. */
    public static final String GOOGLE_LINKED = "GOOGLE_LINKED";

    /**
     * Dang nhap Google: tim theo sub roi theo email, co roi thi lien ket
     * (luu googleProviderId/googleEmail, GIU NGUYEN provider goc va tai
     * khoan cu), chua co thi tao tai khoan CUSTOMER moi.
     * Tim theo sub TRUOC email: tai khoan LOCAL lien ket Gmail khac email
     * dang nhap van dang nhap dung tai khoan cu, khong tao trung.
     */
    @Transactional
    public User findOrCreateOAuthUser(String provider, String providerId,
                                     String rawEmail, String name, String pictureUrl) {
        String email = VerificationService.normalize(rawEmail);
        User user = providerId == null ? null
                : users.findByGoogleProviderId(providerId)
                        .orElseGet(() -> users.findByProviderAndProviderId("GOOGLE", providerId)
                                .orElse(null));
        if (user == null) {
            user = users.findByEmail(email).orElse(null);
        }
        if (user != null) {
            linkGoogleFields(user, providerId, email, pictureUrl);
            return users.save(user);
        }
        Role customer = roles.findByName("ROLE_CUSTOMER")
                .orElseThrow(() -> new IllegalStateException("Chưa có role ROLE_CUSTOMER."));
        User created = new User();
        created.setRole(customer);
        String fallbackName = email.contains("@") ? email.substring(0, email.indexOf('@')) : "Khách hàng";
        created.setFullName(name == null || name.isBlank() ? fallbackName : name.trim());
        created.setEmail(email);
        created.setPhone(null);
        // Mat khau ngau nhien, khong ai biet: chi dang nhap duoc bang Google.
        created.setPassword(passwords.encode(UUID.randomUUID().toString()));
        created.setProvider(provider);
        created.setProviderId(providerId);
        created.setGoogleProviderId(providerId);
        created.setGoogleEmail(email);
        created.setAvtUrl(pictureUrl);
        created.setPointBalance(0);
        created.setIsActive(true);
        return users.save(created);
    }

    /**
     * Lien ket Gmail vao tai khoan DANG DANG NHAP (nut "Lien ket Google" o
     * Ho so). Khong doi email dang nhap, khong tao tai khoan moi. DOI
     * GMAIL DUOC: tai khoan da lien ket Gmail cu thi lien ket Gmail moi se
     * thay the Gmail cu (ghi de googleProviderId/googleEmail).
     * Gmail da lien ket voi tai khoan khac (theo sub) thi bao loi thay vi
     * cuop lien ket. Gmail dang la email DANG NHAP cua tai khoan khac thi
     * cung bao loi: neu cho phep, lan dang nhap Google sau se ve tai khoan
     * nay thay vi tai khoan chu cua email do.
     */
    @Transactional
    public User linkGoogleToUser(Integer userId, String providerId, String rawEmail, String pictureUrl) {
        User user = users.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản"));
        User owner = providerId == null ? null
                : users.findByGoogleProviderId(providerId)
                        .orElseGet(() -> users.findByProviderAndProviderId("GOOGLE", providerId)
                                .orElse(null));
        if (owner != null && !owner.getId().equals(user.getId())) {
            throw new IllegalArgumentException(
                    "Gmail này đã được liên kết với một tài khoản Luminous khác");
        }
        String email = VerificationService.normalize(rawEmail);
        User emailOwner = email == null ? null : users.findByEmail(email).orElse(null);
        if (emailOwner != null && !emailOwner.getId().equals(user.getId())
                && emailOwner.getGoogleProviderId() != null
                && !emailOwner.getGoogleProviderId().isBlank()) {
            // Gmail nay da la danh tinh Google cua tai khoan khac (da lien ket
            // Google roi): cho doi thi lan dang nhap Google sau cua tai khoan
            // do se ve nham tai khoan nay. Con neu tai khoan kia chi co Gmail
            // nay lam email DANG NHAP (chua lien ket Google bao gio) thi CHO
            // DOI: Google vua xac thuc chinh chu tai khoan dang dang nhap la
            // chu cua Gmail nay, tai khoan kia van dang nhap bang mat khau
            // voi email do binh thuong (no chua tung co dang nhap Google).
            throw new IllegalArgumentException(
                    "Gmail này đã được liên kết Google với một tài khoản Luminous khác. "
                            + "Hãy đăng nhập bằng tài khoản đó rồi hủy liên kết trước");
        }
        linkGoogleFields(user, providerId, email, pictureUrl);
        return users.save(user);
    }

    /** Huy lien ket Gmail: chi tai khoan LOCAL (con dang nhap bang mat khau). Tra ve user da luu de controller kiem tra lai. */
    @Transactional
    public User unlinkGoogle(Integer userId) {
        User user = users.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản"));
        if (!"LOCAL".equals(user.getProvider())) {
            throw new IllegalArgumentException(
                    "Tài khoản tạo bằng Google không hủy liên kết được, hãy đặt mật khẩu trước");
        }
        user.setGoogleProviderId(null);
        user.setGoogleEmail(null);
        return users.save(user);
    }

    /**
     * Lam moi principal trong phien sau khi huy/doi lien ket: DB da doi
     * nhung principal trong SecurityContext van giu ban User luc dang nhap,
     * cho nao doc thang principal se hien sai (vi du huy xong reload van
     * thay "Da lien ket"). Tai lai User tu DB roi thay Authentication hien
     * tai bang principal moi; trang Ho so tu no cung tai lai tu DB.
     */
    public void refreshSessionPrincipal(Integer userId) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof CustomUserDetails)) {
            return;
        }
        users.findById(userId).ifPresent(user -> {
            CustomUserDetails details = new CustomUserDetails(user);
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities()));
        });
    }

    /**
     * Diem vao duy nhat cua ca 2 service OAuth2 (OIDC + thuong): neu
     * session dang co y dinh lien ket thi lien ket vao tai khoan do, neu
     * khong thi dang nhap / tao nhu cu. Loi lien ket doi sang
     * OAuth2AuthenticationException de failure handler dua ve Ho so thay
     * vi roi 500.
     */
    @Transactional
    public User resolveOAuthUser(String provider, String providerId,
                                String rawEmail, String name, String pictureUrl) {
        Integer linkUserId = linkUserIdFromSession();
        if (linkUserId != null) {
            try {
                User linked = linkGoogleToUser(linkUserId, providerId, rawEmail, pictureUrl);
                HttpSession session = currentSession();
                if (session != null) {
                    session.removeAttribute(GOOGLE_LINK_USER_ID);
                    session.setAttribute(GOOGLE_LINKED, Boolean.TRUE);
                }
                return linked;
            } catch (IllegalArgumentException e) {
                HttpSession session = currentSession();
                if (session != null) {
                    session.removeAttribute(GOOGLE_LINKED);
                }
                throw new OAuth2AuthenticationException(e.getMessage());
            }
        }
        return findOrCreateOAuthUser(provider, providerId, rawEmail, name, pictureUrl);
    }

    /** Ghi thong tin Gmail lien ket len user, giu nguyen provider goc. */
    private void linkGoogleFields(User user, String providerId, String email, String pictureUrl) {
        if (providerId != null && !providerId.isBlank()) {
            user.setGoogleProviderId(providerId);
            if ("GOOGLE".equals(user.getProvider())) {
                user.setProviderId(providerId);
            }
        }
        if (email != null && !email.isBlank()) {
            user.setGoogleEmail(email);
        }
        // Gmail lien ket lam email dang nhap neu tai khoan chua co email that
        // (dang ky bang sdt: chi co email gia phone_<sdt>@luminous.vn, hoac
        // email rong o du lieu cu). Chi ghi de khi Gmail nay chua la email
        // dang nhap cua tai khoan khac (cot email unique).
        if (email != null && !email.isBlank() && !user.hasRealEmail()
                && users.findByEmail(email).map(o -> o.getId().equals(user.getId())).orElse(true)) {
            user.setEmail(email);
        }
        if ((user.getAvtUrl() == null || user.getAvtUrl().isBlank())
                && pictureUrl != null && !pictureUrl.isBlank()) {
            user.setAvtUrl(pictureUrl);
        }
    }

    private Integer linkUserIdFromSession() {
        HttpSession session = currentSession();
        if (session == null) {
            return null;
        }
        Object value = session.getAttribute(GOOGLE_LINK_USER_ID);
        return value instanceof Integer id ? id : null;
    }

    private HttpSession currentSession() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest().getSession(false);
        }
        return null;
    }

    @Transactional
    public User register(RegisterForm form) {
        String identifier = VerificationService.normalize(form.getIdentifier());
        boolean isEmail = identifier.contains("@");
        String email;
        String phone = null;

        if (isEmail) {
            if (!identifier.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
                throw new IllegalArgumentException("Email không hợp lệ");
            }
            if (users.existsByEmail(identifier)) {
                throw new IllegalArgumentException("Email này đã được đăng ký");
            }
            email = identifier;
        } else {

            if (!identifier.matches("^0\\d{9}$")) {
                throw new IllegalArgumentException("Số điện thoại phải bắt đầu bằng 0 và đủ 10 số");
            }
            if (users.existsByPhone(identifier)) {
                throw new IllegalArgumentException("Số điện thoại này đã được đăng ký");
            }
            phone = identifier;
            email = "phone_" + identifier + "@luminous.vn";
            if (users.existsByEmail(email)) {
                throw new IllegalArgumentException("Số điện thoại này đã được đăng ký");
            }
        }

        LocalDate dob;
        try {
            dob = LocalDate.of(
                    Integer.parseInt(form.getBirthYear()),
                    Integer.parseInt(form.getBirthMonth()),
                    Integer.parseInt(form.getBirthDay()));
        } catch (DateTimeException | NumberFormatException e) {
            throw new IllegalArgumentException("Ngày sinh không hợp lệ (ví dụ: tháng 2 không có ngày 30)");
        }
        if (dob.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("Ngày sinh không được ở tương lai");
        }

        // Doi ma SAU khi moi kiem tra khac da qua: nhap sai ngay sinh thi
        // khong bi mat ma oan. Ma dung thi tao tai khoan, ma dung 1 lan roi huy.
        if (!verification.verify(identifier, form.getVerificationCode(),
                VerificationService.Purpose.REGISTER)) {
            throw new IllegalArgumentException("Mã xác thực không đúng hoặc đã hết hạn, vui lòng gửi lại mã mới");
        }

        Role customer = roles.findByName("ROLE_CUSTOMER")
                .orElseThrow(() -> new IllegalStateException(
                        "Chưa có role ROLE_CUSTOMER."));

        User user = new User();
        user.setRole(customer);
        user.setProvider("LOCAL");
        user.setFullName(form.getFullName().trim());
        user.setEmail(email);
        user.setPhone(phone);
        user.setPassword(passwords.encode(form.getPassword()));
        user.setDateOfBirth(dob);
        user.setGender(form.getGender());
        user.setPointBalance(0);
        user.setIsActive(true);
        return users.save(user);
    }
}
