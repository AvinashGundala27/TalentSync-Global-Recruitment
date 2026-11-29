package com.talentsync.recruitment;

import com.talentsync.common.JwtService;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@RestController
@RequestMapping("/api/recruitment/pipelines")
public class RecruitmentController {
    private static final Set<String> VALID_STATUSES =
            Set.of("APPLIED", "SCREENING", "INTERVIEW", "OFFER", "REJECTED", "HIRED");
    private static final String PIPELINE_COLUMNS =
            "SELECT application_id, job_id, candidate_email, status, created_at, updated_at " +
                    "FROM recruitment_pipelines";

    private final JdbcTemplate jdbc;
    private final JwtService jwt;

    public RecruitmentController(JdbcTemplate jdbc, @Value("${app.jwt.secret}") String secret) {
        this.jdbc = jdbc;
        this.jwt = new JwtService(secret, 3600);
    }

    @PostMapping
    @Transactional
    public Pipeline create(@RequestBody PipelineInput input,
                           @RequestHeader("Authorization") String authorization) {
        Claims claims = require(authorization, "CANDIDATE");
        if (input == null || input.applicationId() < 1 || input.jobId() < 1 || input.candidateEmail() == null
                || !input.candidateEmail().trim().equalsIgnoreCase(claims.getSubject())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Application details must match the signed-in candidate");
        }

        PipelineSummary existing = findSummary(input.applicationId());
        if (existing != null) {
            if (!existing.candidateEmail().equalsIgnoreCase(claims.getSubject())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Application already exists");
            }
            return withHistory(existing);
        }

        String now = Instant.now().toString();
        try {
            jdbc.update("INSERT INTO recruitment_pipelines " +
                            "(application_id, job_id, candidate_email, status, created_at, updated_at) " +
                            "VALUES (?, ?, ?, 'APPLIED', ?, ?)",
                    input.applicationId(), input.jobId(), claims.getSubject(), now, now);
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Application pipeline already exists");
        }
        jdbc.update("INSERT INTO recruitment_stage_events (application_id, status, note, changed_at) " +
                        "VALUES (?, 'APPLIED', 'Application submitted', ?)",
                input.applicationId(), now);
        return withHistory(findSummary(input.applicationId()));
    }

    @GetMapping
    public List<Pipeline> list(@RequestHeader("Authorization") String authorization) {
        require(authorization, "RECRUITER");
        return jdbc.query(PIPELINE_COLUMNS + " ORDER BY application_id",
                        (result, row) -> summary(result.getLong("application_id"), result.getLong("job_id"),
                                result.getString("candidate_email"), result.getString("status"),
                                result.getString("created_at"), result.getString("updated_at")))
                .stream().map(this::withHistory).toList();
    }

    @GetMapping("/mine")
    public List<Pipeline> mine(@RequestHeader("Authorization") String authorization) {
        Claims claims = require(authorization, "CANDIDATE");
        return jdbc.query(PIPELINE_COLUMNS + " WHERE LOWER(candidate_email) = LOWER(?) ORDER BY application_id",
                        (result, row) -> summary(result.getLong("application_id"), result.getLong("job_id"),
                                result.getString("candidate_email"), result.getString("status"),
                                result.getString("created_at"), result.getString("updated_at")),
                        claims.getSubject())
                .stream().map(this::withHistory).toList();
    }

    @GetMapping("/{applicationId}/history")
    public List<StageEvent> history(@PathVariable("applicationId") long applicationId,
                                    @RequestHeader("Authorization") String authorization) {
        Claims claims = require(authorization, null);
        PipelineSummary pipeline = requirePipeline(applicationId);
        boolean recruiter = "RECRUITER".equals(claims.get("role", String.class));
        if (!recruiter && !pipeline.candidateEmail().equalsIgnoreCase(claims.getSubject())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "This application belongs to another candidate");
        }
        return loadHistory(applicationId);
    }

    @PatchMapping("/{applicationId}/status")
    @Transactional
    public Pipeline updateStatus(@PathVariable("applicationId") long applicationId,
                                 @RequestBody StatusInput input,
                                 @RequestHeader("Authorization") String authorization) {
        require(authorization, "RECRUITER");
        if (input == null || input.status() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a recruitment status");
        }
        String status = input.status().trim().toUpperCase(Locale.ROOT);
        if (!VALID_STATUSES.contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Status must be APPLIED, SCREENING, INTERVIEW, OFFER, REJECTED, or HIRED");
        }
        PipelineSummary current = requirePipeline(applicationId);
        String now = Instant.now().toString();
        String note = input.note() == null || input.note().isBlank()
                ? "Status updated to " + status : input.note().trim();

        jdbc.update("UPDATE recruitment_pipelines SET status = ?, updated_at = ? WHERE application_id = ?",
                status, now, applicationId);
        jdbc.update("INSERT INTO recruitment_stage_events (application_id, status, note, changed_at) " +
                        "VALUES (?, ?, ?, ?)",
                applicationId, status, note, now);

        PipelineSummary updated = new PipelineSummary(current.applicationId(), current.jobId(),
                current.candidateEmail(), status, current.createdAt(), now);
        return withHistory(updated);
    }

    private PipelineSummary requirePipeline(long applicationId) {
        PipelineSummary summary = findSummary(applicationId);
        if (summary == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Recruitment pipeline not found");
        }
        return summary;
    }

    private PipelineSummary findSummary(long applicationId) {
        List<PipelineSummary> matches = jdbc.query(PIPELINE_COLUMNS + " WHERE application_id = ?",
                (result, row) -> summary(result.getLong("application_id"), result.getLong("job_id"),
                        result.getString("candidate_email"), result.getString("status"),
                        result.getString("created_at"), result.getString("updated_at")),
                applicationId);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private PipelineSummary summary(long applicationId, long jobId, String email, String status,
                                    String createdAt, String updatedAt) {
        return new PipelineSummary(applicationId, jobId, email, status, createdAt, updatedAt);
    }

    private Pipeline withHistory(PipelineSummary summary) {
        return new Pipeline(summary.applicationId(), summary.jobId(), summary.candidateEmail(), summary.status(),
                summary.createdAt(), summary.updatedAt(), loadHistory(summary.applicationId()));
    }

    private List<StageEvent> loadHistory(long applicationId) {
        return jdbc.query("SELECT status, note, changed_at FROM recruitment_stage_events " +
                        "WHERE application_id = ? ORDER BY id",
                (result, row) -> new StageEvent(result.getString("status"), result.getString("note"),
                        result.getString("changed_at")),
                applicationId);
    }

    private Claims require(String authorization, String requiredRole) {
        try {
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                throw new IllegalArgumentException("Bearer token required");
            }
            Claims claims = jwt.verify(authorization.substring(7));
            String actualRole = claims.get("role", String.class);
            if (requiredRole != null && !requiredRole.equals(actualRole)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, requiredRole + " role required");
            }
            if (requiredRole == null && !Set.of("CANDIDATE", "RECRUITER").contains(actualRole)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Insufficient role");
            }
            return claims;
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Valid bearer token required");
        }
    }

    public record PipelineInput(long applicationId, long jobId, String candidateEmail) { }
    public record StatusInput(String status, String note) { }
    public record StageEvent(String status, String note, String changedAt) { }
    public record Pipeline(long applicationId, long jobId, String candidateEmail, String status,
                           String createdAt, String updatedAt, List<StageEvent> history) { }
    private record PipelineSummary(long applicationId, long jobId, String candidateEmail, String status,
                                   String createdAt, String updatedAt) { }
}
