package com.luminous.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "`User`")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "userID")
    private Integer id;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "roleID", nullable = false)
    private Role role;

    @Column(name = "fullName", nullable = false, length = 100)
    private String fullName;

    @Column(name = "email", nullable = false, unique = true, length = 100)
    private String email;

    /** Luon luu dang BCrypt, KHONG bao gio luu mat khau tho, KHONG hien ra template. */
    @Column(name = "password", nullable = false, length = 255)
    private String password;

    @Column(name = "phone", unique = true, length = 15)
    private String phone;

    @Column(name = "avtUrl", length = 500)
    private String avtUrl;

    @Column(name = "pointBalance", nullable = false)
    private Integer pointBalance = 0;

    @Column(name = "isActive", nullable = false)
    private Boolean isActive = true;

    @Column(name = "dateOfBirth")
    private LocalDate dateOfBirth;

    @Column(name = "gender", length = 10)
    private String gender; // NAM / NU, null = Khong xac dinh

    /** Cach tao tai khoan: LOCAL (email/sdt + mat khau), GOOGLE. */
    @Column(name = "provider", length = 20, nullable = false)
    private String provider = "LOCAL";

    /** ID tai khoan ben Google (sub), null voi tai khoan LOCAL. */
    @Column(name = "providerId", length = 255)
    private String providerId;

    /**
     * Gmail da lien ket (khi tai khoan LOCAL bam "Lien ket Google" o Ho so).
     * TACH RIENG khoi provider/providerId (chi ghi cach TAO tai khoan) vi
     * email Google lien ket co the KHAC email dang nhap cua tai khoan: neu
     * ghi de provider thi lan dang nhap Google sau lai tim theo email ma
     * khong thay, tao them tai khoan moi - dung loi dang sua.
     */
    @Column(name = "googleProviderId", length = 255, unique = true)
    private String googleProviderId;

    /** Email Gmail da lien ket, hien o Ho so de biet dang lien ket voi Gmail nao. */
    @Column(name = "googleEmail", length = 100)
    private String googleEmail;

    /** Da lien ket Google hay chua: tao bang Google, hoac LOCAL da lien ket sau. */
    public boolean isGoogleLinked() {
        return "GOOGLE".equals(provider) || (googleProviderId != null && !googleProviderId.isBlank());
    }

    /** Co email dang nhap that hay chua: tai khoan dang ky bang sdt chi co
        email gia phone_<sdt>@luminous.vn (hoac email rong o du lieu cu). */
    public boolean hasRealEmail() {
        return email != null && !email.isBlank()
                && !(email.startsWith("phone_") && email.endsWith("@luminous.vn"));
    }

    /**
     * Chu cai dau lam anh dai dien: anh Google/anh tai len co the khong hien
     * duoc (link het han, mang chan), chu cai thi luon hien. Lay chu dau cua
     * ho ten, neu khong co thi chu dau cua email.
     */
    public String avatarInitial() {
        String name = fullName != null && !fullName.isBlank() ? fullName.trim() : email;
        if (name == null || name.isBlank()) {
            return "?";
        }
        return name.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }

    @Column(name = "skinQuizAsked", nullable = false)
    private Boolean skinQuizAsked = false;

    @Column(name = "createdAt", nullable = false, updatable = false)
    private LocalDateTime createdAt = LocalDateTime.now();

    @Column(name = "updatedAt")
    private LocalDateTime updatedAt;

    /** So phien ban de chong ghi de khi 2 admin cung sua tai khoan (kiem tra tay trong AdminCustomerService, khong dung @Version vi User con duoc luu o nhieu luong khac: dang nhap, ho so, quiz, don hang). */
    @Column(name = "version", nullable = false)
    private Long version = 0L;

    public String roleName() {
        return role != null ? role.getName() : null;
    }
}
