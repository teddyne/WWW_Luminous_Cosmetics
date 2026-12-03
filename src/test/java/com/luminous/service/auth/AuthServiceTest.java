package com.luminous.service.auth;

import com.luminous.dto.RegisterForm;
import com.luminous.model.Role;
import com.luminous.model.User;
import com.luminous.repository.RoleRepository;
import com.luminous.repository.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.luminous.service.auth.VerificationService.Purpose.REGISTER;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository users;

    @Mock
    private RoleRepository roles;

    @Mock
    private PasswordEncoder passwords;

    @Mock
    private VerificationService verification;

    @InjectMocks
    private AuthService authService;

    private RegisterForm form;
    private Role customerRole;

    @BeforeEach
    void setUp() {

        form = new RegisterForm();
        form.setIdentifier("test@example.com");
        form.setPassword("Test123456");
        form.setFullName("Khach hang test");
        form.setCaptcha("ABCDE");
        form.setVerificationCode("123456");

        form.setBirthDay("15");
        form.setBirthMonth("5");
        form.setBirthYear("2003");

        form.setGender("NAM");
        form.setTermsAccepted(true);
        form.setPolicyAccepted(true);

        customerRole = new Role();
        customerRole.setId(2);
        customerRole.setName("ROLE_CUSTOMER");
    }

    private void mockSuccessfulRegistration(String identifier) {

        when(verification.verify(
                identifier, "123456", REGISTER))
                .thenReturn(true);

        when(roles.findByName("ROLE_CUSTOMER"))
                .thenReturn(Optional.of(customerRole));

        when(passwords.encode("Test123456"))
                .thenReturn("encoded-password");

        when(users.save(any(User.class)))
                .thenAnswer(invocation ->
                        invocation.getArgument(0));
    }

    // TC01: Đăng ký bằng email thành công
    @Test
    void registerWithEmailSuccess() {

        mockSuccessfulRegistration("test@example.com");

        User result = authService.register(form);

        assertNotNull(result);
        assertEquals("test@example.com", result.getEmail());
        assertEquals("Khach hang test", result.getFullName());
        assertEquals("encoded-password", result.getPassword());
        assertEquals("ROLE_CUSTOMER", result.roleName());
        assertEquals(0, result.getPointBalance());
        assertEquals("LOCAL", result.getProvider());
        assertTrue(result.getIsActive());

        verify(users).save(any(User.class));
    }

    // TC02: Đăng ký bằng số điện thoại thành công
    @Test
    void registerWithPhoneSuccess() {

        form.setIdentifier("0901234567");

        mockSuccessfulRegistration("0901234567");

        User result = authService.register(form);

        assertNotNull(result);
        assertEquals("0901234567", result.getPhone());

        assertEquals(
                "phone_0901234567@luminous.vn",
                result.getEmail());

        assertEquals("ROLE_CUSTOMER", result.roleName());

        verify(users).save(any(User.class));
    }

    // TC03: Email không hợp lệ
    @Test
    void registerInvalidEmail() {

        form.setIdentifier("test@gmail");

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> authService.register(form));

        assertEquals(
                "Email không hợp lệ",
                exception.getMessage());

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(verification);
    }

    // TC04: Số điện thoại không hợp lệ
    @Test
    void registerInvalidPhone() {

        form.setIdentifier("123456");

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> authService.register(form));

        assertEquals(
                "Số điện thoại phải bắt đầu bằng 0 và đủ 10 số",
                exception.getMessage());

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(verification);
    }

    // TC05: Email đã tồn tại
    @Test
    void registerDuplicateEmail() {

        when(users.existsByEmail("test@example.com"))
                .thenReturn(true);

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> authService.register(form));

        assertEquals(
                "Email này đã được đăng ký",
                exception.getMessage());

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(verification);
    }

    // TC06: Số điện thoại đã tồn tại
    @Test
    void registerDuplicatePhone() {

        form.setIdentifier("0901234567");

        when(users.existsByPhone("0901234567"))
                .thenReturn(true);

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> authService.register(form));

        assertEquals(
                "Số điện thoại này đã được đăng ký",
                exception.getMessage());

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(verification);
    }

    // TC07: Ngày sinh không hợp lệ
    @Test
    void registerInvalidBirthDate() {

        form.setBirthDay("30");
        form.setBirthMonth("2");

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> authService.register(form));

        assertTrue(exception.getMessage()
                .contains("Ngày sinh không hợp lệ"));

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(verification);
    }

    // TC08: Ngày sinh trong tương lai
    @Test
    void registerFutureBirthDate() {

        LocalDate future = LocalDate.now().plusDays(1);

        form.setBirthDay(
                String.valueOf(future.getDayOfMonth()));

        form.setBirthMonth(
                String.valueOf(future.getMonthValue()));

        form.setBirthYear(
                String.valueOf(future.getYear()));

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> authService.register(form));

        assertEquals(
                "Ngày sinh không được ở tương lai",
                exception.getMessage());

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(verification);
    }

    // TC09: Mã xác thực không hợp lệ
    @Test
    void registerInvalidVerificationCode() {

        form.setVerificationCode("999999");

        when(verification.verify(
                "test@example.com", "999999", REGISTER))
                .thenReturn(false);

        IllegalArgumentException exception =
                assertThrows(
                        IllegalArgumentException.class,
                        () -> authService.register(form));

        assertTrue(exception.getMessage()
                .contains("Mã xác thực không đúng hoặc đã hết hạn"));

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(roles, passwords);
    }

    // TC10: Không tìm thấy quyền ROLE_CUSTOMER
    @Test
    void registerCustomerRoleNotFound() {

        when(verification.verify(
                "test@example.com", "123456", REGISTER))
                .thenReturn(true);

        when(roles.findByName("ROLE_CUSTOMER"))
                .thenReturn(Optional.empty());

        IllegalStateException exception =
                assertThrows(
                        IllegalStateException.class,
                        () -> authService.register(form));

        assertEquals(
                "Chưa có role ROLE_CUSTOMER.",
                exception.getMessage());

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(passwords);
    }
}
