package com.asor.service;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.asor.domain.Role;
import com.asor.domain.User;
import com.asor.dto.AuthDtos.AdminCreateRequest;
import com.asor.dto.AuthDtos.AuthResponse;
import com.asor.dto.AuthDtos.LoginRequest;
import com.asor.dto.AuthDtos.RegisterRequest;
import com.asor.dto.AuthDtos.UserResponse;
import com.asor.exception.ApiException;
import com.asor.repository.UserRepository;
import com.asor.security.JwtService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    /** Public sign-up: always a normal user (Role.CUSTOMER). */
    @Transactional
    public AuthResponse register(RegisterRequest req) {
        User user = createUser(req.name(), req.email(), req.password(), req.phone(), Role.CUSTOMER);
        return tokenFor(user);
    }

    /** Only reachable through /api/admin/** (admins only). */
    @Transactional
    public UserResponse createAdmin(AdminCreateRequest req) {
        return toResponse(createUser(req.name(), req.email(), req.password(), null, Role.ADMIN));
    }

    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest req) {
        User user = userRepository.findByEmailIgnoreCase(req.email().trim())
                .filter(u -> passwordEncoder.matches(req.password(), u.getPasswordHash()))
                .orElseThrow(() -> ApiException.unauthorized("Invalid email or password"));
        return tokenFor(user);
    }

    @Transactional(readOnly = true)
    public UserResponse me(Long userId) {
        return toResponse(userRepository.findById(userId)
                .orElseThrow(() -> ApiException.unauthorized("Account no longer exists")));
    }

    private User createUser(String name, String rawEmail, String password, String phone, Role role) {
        String email = rawEmail.trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("An account with this email already exists");
        }
        User user = new User();
        user.setName(name.trim());
        user.setEmail(email);
        user.setPhone(phone == null || phone.isBlank() ? null : phone.trim());
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        return userRepository.save(user);
    }

    private AuthResponse tokenFor(User user) {
        return new AuthResponse(jwtService.generate(user), "Bearer", jwtService.expirationSeconds(),
                toResponse(user));
    }

    private static UserResponse toResponse(User u) {
        return new UserResponse(u.getId(), u.getName(), u.getEmail(), u.getPhone(), u.getRole());
    }
}
