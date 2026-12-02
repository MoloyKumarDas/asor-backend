package com.asor.seed;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import com.asor.config.AppProperties;
import com.asor.domain.Role;
import com.asor.domain.User;
import com.asor.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Creates the first admin from the ADMIN_EMAIL / ADMIN_PASSWORD settings, so a production database
 * (with demo data turned off) still has someone who can log in and organise events.
 * Does nothing when the settings are empty or that email already exists.
 */
@Component
@Order(2)
@RequiredArgsConstructor
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AppProperties props;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    public void run(ApplicationArguments args) {
        String email = props.admin().email();
        String password = props.admin().password();
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            return;
        }
        if (password.length() < 8) {
            log.warn("ADMIN_PASSWORD is shorter than 8 characters, so the admin account was not created.");
            return;
        }
        String normalized = email.trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalized)) {
            return;
        }
        User admin = new User();
        admin.setName("Administrator");
        admin.setEmail(normalized);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setRole(Role.ADMIN);
        userRepository.save(admin);
        log.info("Admin account created for {}", normalized);
    }
}
