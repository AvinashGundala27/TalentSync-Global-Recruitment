package com.talentsync.application;

import com.talentsync.common.JwtService;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Configuration
class ClientConfig {
    @Bean
    @LoadBalanced
    RestClient.Builder loadBalancedRestClient() {
        return RestClient.builder();
    }
}

@RestController
@RequestMapping("/api/applications")
public class ApplicationController {
    private static final Set<String> RECRUITER_STATUSES =
            Set.of("SCREENING", "INTERVIEW", "OFFER", "REJECTED", "HIRED");
    private static final RowMapper<ApplicationRecord> APPLICATION_ROW_MAPPER = (result, row) ->
            new ApplicationRecord(result.getLong("id"), result.getLong("job_id"),
                    result.getString("candidate_email"), result.getString("resume_url"),
                    result.getString("status"), result.getString("applied_at"), result.getString("note"));

    private final JdbcTemplate jdbc;
    private final JwtService jwt;
    private final RestClient client;

    public ApplicationController(JdbcTemplate jdbc, @Value("${app.jwt.secret}") String secret,
                                 RestClient.Builder builder) {
        this.jdbc = jdbc;
        this.jwt = new JwtService(secret, 3600);
        this.client = builder.build();
    }

    @PostMapping
    public ApplicationRecord apply(@RequestBody ApplyInput input,
                                   @RequestHeader("Authorization") String authorization) {
        Claims claims = require(authorization, "CANDIDATE");
        if (input == null || input.jobId() < 1 || input.resumeUrl() == null || input.resumeUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Select a role and provide a resume URL");
        }
        String resumeUrl = validateResumeUrl(input.resumeUrl());

        JobDetails job;
        try {
            job = client.get().uri("http://job-service/api/jobs/{id}", input.jobId())
                    .retrieve().body(JobDetails.class);
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Job does not exist or is unavailable");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Job service is unavailable; please try again");
        }
        if (job == null || !"OPEN".equalsIgnoreCase(job.status())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This role is no longer open");
        }

        String candidateEmail = claims.getSubject();
        String appliedAt = Instant.now().toString();
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO applications (job_id, candidate_email, resume_url, status, applied_at, note) " +
                            "VALUES (?, ?, ?, 'APPLIED', ?, NULL)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, input.jobId());
            statement.setString(2, candidateEmail);
            statement.setString(3, resumeUrl);
            statement.setString(4, appliedAt);
            return statement;
        }, keyHolder);

        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not save the application");
        }
        long applicationId = generatedId.longValue();
        try {
            client.post().uri("http://recruitment-service/api/recruitment/pipelines")
                    .header("Authorization", authorization)
                    .body(new PipelineInput(applicationId, input.jobId(), candidateEmail))
                    .retrieve().toBodilessEntity();
        } catch (Exception exception) {
            jdbc.update("DELETE FROM applications WHERE id = ?", applicationId);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Recruitment service is unavailable; start it and try again");
        }

        return findApplication(applicationId);
    }

    @GetMapping("/mine")
    public List<ApplicationRecord> mine(@RequestHeader("Authorization") String authorization) {
        Claims claims = require(authorization, "CANDIDATE");
        return jdbc.query("SELECT * FROM applications WHERE LOWER(candidate_email) = LOWER(?) ORDER BY id",
                APPLICATION_ROW_MAPPER, claims.getSubject());
    }

    @GetMapping
    public List<ApplicationRecord> all(@RequestHeader("Authorization") String authorization) {
        require(authorization, "RECRUITER");
        return jdbc.query("SELECT * FROM applications ORDER BY id", APPLICATION_ROW_MAPPER)
                .stream().sorted(Comparator.comparing(ApplicationRecord::id)).toList();
    }

    @PatchMapping("/{id}/status")
    public ApplicationRecord status(@PathVariable("id") long id, @RequestBody StatusInput input,
                                    @RequestHeader("Authorization") String authorization) {
        require(authorization, "RECRUITER");
        if (input == null || input.status() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a recruitment status");
        }
        String status = input.status().trim().toUpperCase(Locale.ROOT);
        if (!RECRUITER_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Status must be SCREENING, INTERVIEW, OFFER, REJECTED, or HIRED");
        }
        findApplication(id);
        String note = input.note() == null ? null : input.note().trim();
        try {
            client.patch().uri("http://recruitment-service/api/recruitment/pipelines/{id}/status", id)
                    .header("Authorization", authorization)
                    .body(new StatusInput(status, note))
                    .retrieve().toBodilessEntity();
        } catch (RestClientResponseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Recruitment service rejected the status update");
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Recruitment service could not update this application");
        }

        jdbc.update("UPDATE applications SET status = ?, note = ? WHERE id = ?", status, note, id);
        return findApplication(id);
    }

    private ApplicationRecord findApplication(long id) {
        List<ApplicationRecord> matches = jdbc.query("SELECT * FROM applications WHERE id = ?",
                APPLICATION_ROW_MAPPER, id);
        if (matches.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Application not found");
        }
        return matches.get(0);
    }

    private String validateResumeUrl(String value) {
        String trimmed = value.trim();
        if (trimmed.length() > 2048) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Resume link must be at most 2048 characters");
        }
        try {
            URI uri = new URI(trimmed);
            String scheme = uri.getScheme();
            if (uri.getHost() == null || scheme == null
                    || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
                throw new URISyntaxException(trimmed, "A shareable HTTP or HTTPS link is required");
            }
            return uri.toASCIIString();
        } catch (URISyntaxException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Use a shareable resume link beginning with https://");
        }
    }

    private Claims require(String authorization, String role) {
        try {
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                throw new IllegalArgumentException("Bearer token required");
            }
            Claims claims = jwt.verify(authorization.substring(7));
            if (role != null && !role.equals(claims.get("role", String.class))) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Insufficient role");
            }
            return claims;
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Valid bearer token required");
        }
    }

    public record ApplyInput(long jobId, String resumeUrl) { }
    public record StatusInput(String status, String note) { }
    private record PipelineInput(long applicationId, long jobId, String candidateEmail) { }
    private record JobDetails(long id, String title, String department, String location,
                              String description, String skills, String status, String createdAt) { }
    public record ApplicationRecord(long id, long jobId, String candidateEmail, String resumeUrl,
                                    String status, String appliedAt, String note) { }
}
