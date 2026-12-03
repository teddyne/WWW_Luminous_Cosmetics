package com.luminous.controller.api;

import com.luminous.model.User;
import com.luminous.security.CustomUserDetails;
import org.springframework.security.core.Authentication;

/** Lay user hien tai tu Authentication (principal la CustomUserDetails). */
final class ApiAuth {

    private ApiAuth() {
    }

    static User currentUser(Authentication auth) {
        if (auth != null && auth.getPrincipal() instanceof CustomUserDetails details) {
            return details.getUser();
        }
        return null;
    }

    /** Bat buoc dang nhap: chua dang nhap thi 400 (Security thuong chan truoc thanh 401/302). */
    static User requireUser(Authentication auth) {
        User user = currentUser(auth);
        if (user == null) {
            throw new IllegalArgumentException("Bạn cần đăng nhập để dùng chức năng này.");
        }
        return user;
    }

    static boolean isAdmin(Authentication auth) {
        return auth != null && auth.getPrincipal() instanceof CustomUserDetails details
                && details.isAdmin();
    }
}
