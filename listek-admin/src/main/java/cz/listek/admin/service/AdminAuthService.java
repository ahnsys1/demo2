package cz.listek.admin.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import cz.listek.admin.api.AdminDtos.AdminProfileResponse;
import cz.listek.admin.api.AdminDtos.AdminUserResponse;
import cz.listek.admin.api.AdminDtos.AuthResponse;
import cz.listek.admin.api.AdminDtos.CreateAdminRequest;
import cz.listek.admin.api.AdminDtos.LoginRequest;
import cz.listek.admin.api.AdminDtos.UpdateAdminProfileRequest;
import cz.listek.admin.domain.AdminUser;
import cz.listek.admin.repository.AdminUserRepository;

@Service
public class AdminAuthService {

    private static final int SALT_BYTES = 12;

    private final AdminUserRepository userRepository;
    private final ConcurrentHashMap<String, String> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    public AdminAuthService(AdminUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public AuthResponse login(LoginRequest request) {
        String username = request.username().trim();
        AdminUser user = userRepository.findById(username).orElseThrow(() -> invalidCredentials());
        if (!verifyPassword(request.password(), user.getPasswordHash())) {
            throw invalidCredentials();
        }
        String token = HexFormat.of().formatHex(random.generateSeed(32));
        sessions.put(token, username);
        return new AuthResponse(token, username, user.mustChangePassword());
    }

    public void changePassword(String session, String password) {
        AdminUser user = userForSession(session);
        user.changePassword(hashPassword(password));
        userRepository.save(user);
    }

    public AdminProfileResponse profile(String session) {
        return toProfileResponse(userForSession(session));
    }

    public AdminProfileResponse updateProfile(String session, UpdateAdminProfileRequest request) {
        AdminUser user = userForSession(session);
        user.updateProfile(request.firstName().trim(), request.lastName().trim(), request.birthNumber().trim(),
                request.email().trim(), request.street().trim(), request.city().trim(), request.postalCode().trim());
        return toProfileResponse(userRepository.save(user));
    }

    public AdminUserResponse createAdmin(String session, CreateAdminRequest request) {
        requireSession(session);
        String username = request.username().trim();
        if (userRepository.existsById(username)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Administrátor s tímto uživatelským jménem již existuje");
        }
        AdminUser user = new AdminUser(username, request.firstName().trim(), request.lastName().trim(),
                request.birthNumber().trim(), request.email().trim(), request.street().trim(),
                request.city().trim(), request.postalCode().trim(), hashPassword(request.password()), false);
        userRepository.save(user);
        return toResponse(user);
    }

    public List<AdminUserResponse> listAdmins(String session) {
        requireSession(session);
        return userRepository.findAll().stream().map(this::toResponse).toList();
    }

    public String usernameForSession(String session) {
        return userForSession(session).getUsername();
    }

    private AdminUser userForSession(String session) {
        String username = sessions.get(session);
        if (username == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Neplatná administrátorská relace");
        }
        return userRepository.findById(username).orElseThrow(AdminAuthService::invalidCredentials);
    }

    private AdminUserResponse toResponse(AdminUser user) {
        return new AdminUserResponse(user.getUsername(), user.getFirstName(), user.getLastName(), user.getEmail());
    }

    private AdminProfileResponse toProfileResponse(AdminUser user) {
        return new AdminProfileResponse(user.getUsername(), user.getFirstName(), user.getLastName(), user.getBirthNumber(),
                user.getEmail(), user.getStreet(), user.getCity(), user.getPostalCode());
    }

    private void requireSession(String session) {
        if (sessions.get(session) == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Neplatná administrátorská relace");
        }
    }

    private String hashPassword(String password) {
        byte[] saltBytes = new byte[SALT_BYTES];
        random.nextBytes(saltBytes);
        String salt = HexFormat.of().formatHex(saltBytes);
        return salt + ":" + md5Hex(salt, password);
    }

    private static boolean verifyPassword(String password, String storedHash) {
        if (storedHash == null) {
            return false;
        }
        int separator = storedHash.indexOf(':');
        if (separator <= 0 || separator == storedHash.length() - 1) {
            return false;
        }
        String salt = storedHash.substring(0, separator);
        String expected = storedHash.substring(separator + 1);
        String actual = md5Hex(salt, password);
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    private static String md5Hex(String salt, String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] hashed = digest.digest((salt + ":" + password).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("MD5 is not available", exception);
        }
    }

    private static ResponseStatusException invalidCredentials() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Nesprávné uživatelské jméno nebo heslo");
    }
}
