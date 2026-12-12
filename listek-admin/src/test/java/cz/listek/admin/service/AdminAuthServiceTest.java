package cz.listek.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import cz.listek.admin.api.AdminDtos.AuthResponse;
import cz.listek.admin.api.AdminDtos.CreateAdminRequest;
import cz.listek.admin.api.AdminDtos.LoginRequest;
import cz.listek.admin.domain.AdminUser;
import cz.listek.admin.repository.AdminUserRepository;

class AdminAuthServiceTest {

    @Test
    void loginVerifiesSaltedMd5HashAndRejectsWrongPassword() {
        AdminUserRepository repository = mock(AdminUserRepository.class);
        AdminUser admin = new AdminUser("admin", "4c1379bd6587cea8dbb484ff:c8e452373e0c71c7366e3b59bd0d29d2", true);
        when(repository.findById("admin")).thenReturn(Optional.of(admin));

        AdminAuthService service = new AdminAuthService(repository);

        AuthResponse response = service.login(
                new LoginRequest("admin", "601411a33347f411303e7a78191c7506c40ef05c12c41f0d27ae514441218767"));
        assertThat(response.username()).isEqualTo("admin");
        assertThat(response.mustChangePassword()).isTrue();

        assertThatThrownBy(() -> service.login(new LoginRequest("admin", "wrong-password")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void createAdminAndChangePasswordStoreSaltedMd5HashAndVerifyLogin() {
        AdminUserRepository repository = mock(AdminUserRepository.class);
        AdminUser rootAdmin = new AdminUser("admin", "4c1379bd6587cea8dbb484ff:c8e452373e0c71c7366e3b59bd0d29d2", false);
        AtomicReference<AdminUser> createdUser = new AtomicReference<>();

        when(repository.findById("admin")).thenReturn(Optional.of(rootAdmin));
        when(repository.existsById("newadmin")).thenReturn(false);
        when(repository.save(any(AdminUser.class))).thenAnswer(invocation -> {
            AdminUser saved = invocation.getArgument(0);
            if ("newadmin".equals(saved.getUsername())) {
                createdUser.set(saved);
            }
            return saved;
        });
        when(repository.findById("newadmin")).thenAnswer(invocation -> Optional.ofNullable(createdUser.get()));

        AdminAuthService service = new AdminAuthService(repository);
        String session = service.login(
                new LoginRequest("admin", "601411a33347f411303e7a78191c7506c40ef05c12c41f0d27ae514441218767"))
                .token();

        service.createAdmin(session, new CreateAdminRequest("newadmin", "Jan", "Novak", "900101/1234",
                "jan@listek.cz", "Hlavni 1", "Praha", "110 00", "initial-secret-123"));

        String storedAfterCreate = createdUser.get().getPasswordHash();
        assertThat(storedAfterCreate).matches("^[0-9a-f]{24}:[0-9a-f]{32}$");
        assertThat(storedAfterCreate).doesNotContain("initial-secret-123");

        String newAdminSession = service.login(new LoginRequest("newadmin", "initial-secret-123")).token();

        service.changePassword(newAdminSession, "updated-secret-456");
        String storedAfterChange = createdUser.get().getPasswordHash();
        assertThat(storedAfterChange).matches("^[0-9a-f]{24}:[0-9a-f]{32}$");
        assertThat(storedAfterChange).isNotEqualTo(storedAfterCreate);

        assertThat(service.login(new LoginRequest("newadmin", "updated-secret-456")).username()).isEqualTo("newadmin");
        assertThatThrownBy(() -> service.login(new LoginRequest("newadmin", "initial-secret-123")))
                .isInstanceOf(ResponseStatusException.class);
    }
}
