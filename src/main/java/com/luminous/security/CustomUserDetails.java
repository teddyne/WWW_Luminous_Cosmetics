package com.luminous.security;

import com.luminous.model.User;
import lombok.Getter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import java.util.Collection;
import java.util.List;

/** Boc User thanh UserDetails cho Spring Security. Template KHONG bao gio in password. */
@Getter
public class CustomUserDetails implements UserDetails {
    private final User user;

    public CustomUserDetails(User user) {
        this.user = user;
    }

    public String fullName() {
        return user.getFullName();
    }

    public String roleName() {
        return user.roleName();
    }

    public boolean isAdmin() {
        return user.getRole() != null && user.getRole().isAdmin();
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        String role = user.roleName();
        return role != null ? List.of(new SimpleGrantedAuthority(role)) : List.of();
    }

    @Override
    public String getPassword() {
        return user.getPassword();
    }

    /**
     * Dang nhap bang email HOAC phone deu ve cung 1 principal (username noi bo = email).
     * KHONG bao gio tra null/rong: Spring Security 7.1.1 lay principalName cho
     * OAuth2AuthorizedClient tu getUsername() (qua AbstractAuthenticationToken.getName()),
     * email rong thi callback Google roi 500 "principalName cannot be empty" (loi
     * nay khong phai AuthenticationException nen failure handler khong bat duoc).
     * Tai khoan cu co email rong trong DB (chuoi rong) van dang nhap duoc, lay
     * googleEmail roi ma dinh danh "user-<id>" lam ten hien thi noi bo.
     */
    @Override
    public String getUsername() {
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            return user.getEmail();
        }
        if (user.getGoogleEmail() != null && !user.getGoogleEmail().isBlank()) {
            return user.getGoogleEmail();
        }
        return "user-" + user.getId();
    }

    @Override
    public boolean isEnabled() {
        return Boolean.TRUE.equals(user.getIsActive());
    }
}
