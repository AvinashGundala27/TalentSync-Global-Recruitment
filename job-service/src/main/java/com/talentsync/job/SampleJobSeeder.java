package com.talentsync.job;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class SampleJobSeeder implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    public SampleJobSeeder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM jobs", Long.class);
        if (count != null && count > 0) {
            return;
        }
        seed("Senior Java Engineer", "Engineering", "Bengaluru",
                "Build resilient hiring systems", "Java, Spring Boot, Microservices");
        seed("Product Designer", "Design", "Remote",
                "Shape candidate and recruiter experiences", "Figma, UX Research, Design Systems");
    }

    private void seed(String title, String department, String location, String description, String skills) {
        jdbc.update("INSERT INTO jobs (title, department, location, description, skills, status, created_at) " +
                        "VALUES (?, ?, ?, ?, ?, 'OPEN', ?)",
                title, department, location, description, skills, Instant.now().toString());
    }
}
