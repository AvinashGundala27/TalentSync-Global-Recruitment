package com.talentsync.auth;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@ConditionalOnProperty(name = "app.demo-accounts.enabled", havingValue = "true")
public class DemoAccountSeeder implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public DemoAccountSeeder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed("recruiter@talentsync.demo", "Recruiter123!", "RECRUITER");
        seed("candidate@talentsync.demo", "Candidate123!", "CANDIDATE");
    }

    private void seed(String email, String password, String role) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM accounts WHERE email = ?", Integer.class, email);
        if (count != null && count > 0) {
            return;
        }
        try {
            jdbc.update("INSERT INTO accounts (email, password_hash, role, created_at) VALUES (?, ?, ?, ?)",
                    email, encoder.encode(password), role, Instant.now().toString());
        } catch (DuplicateKeyException ignored) {
            // Another auth-service instance may have inserted the same demo account during startup.
        }
    }
}
