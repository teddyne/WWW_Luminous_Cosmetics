package com.luminous.config;

import com.luminous.service.auth.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

import java.util.Map;

/**
 * Resolver cho nut "Lien ket Google" o Ho so: khi session dang co y dinh
 * lien ket (GoogleLinkController da ghi GOOGLE_LINK_USER_ID) thi them
 * prompt=select_account vao yeu cau uy quyen de Google hien bang chon
 * tai khoan thay vi tu dung Gmail dang dang nhap tren trinh duyet.
 * Dang nhap Google binh thuong (khong co y dinh lien ket) giu nguyen.
 */
public class GoogleLinkAuthorizationRequestResolver implements OAuth2AuthorizationRequestResolver {

    private final DefaultOAuth2AuthorizationRequestResolver delegate;

    public GoogleLinkAuthorizationRequestResolver(ClientRegistrationRepository registrations) {
        this.delegate = new DefaultOAuth2AuthorizationRequestResolver(registrations);
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return withAccountChooser(request, delegate.resolve(request));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String clientRegistrationId) {
        return withAccountChooser(request, delegate.resolve(request, clientRegistrationId));
    }

    private OAuth2AuthorizationRequest withAccountChooser(HttpServletRequest request,
                                                          OAuth2AuthorizationRequest resolved) {
        if (resolved == null) {
            return null;
        }
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute(AuthService.GOOGLE_LINK_USER_ID) == null) {
            return resolved;
        }
        return OAuth2AuthorizationRequest.from(resolved)
                .additionalParameters(Map.of("prompt", "select_account"))
                .build();
    }
}
