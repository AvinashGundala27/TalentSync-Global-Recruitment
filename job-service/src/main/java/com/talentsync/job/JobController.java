package com.talentsync.job;

import com.talentsync.common.JwtService;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/jobs")
public class JobController {
    private static final RowMapper<Job> JOB_ROW_MAPPER = (result, row) -> new Job(
            result.getLong("id"), result.getString("title"), result.getString("department"),
            result.getString("location"), result.getString("description"), result.getString("skills"),
            result.getString("status"), result.getString("created_at"));

    private final JdbcTemplate jdbc;
    private final JwtService jwt;
    private final String serviceName;
    private final String instanceId;
    private final int serverPort;

    public JobController(JdbcTemplate jdbc, @Value("${app.jwt.secret}") String secret,
                         @Value("${spring.application.name:job-service}") String serviceName,
                         @Value("${eureka.instance.instance-id}") String instanceId,
                         @Value("${server.port:8082}") int serverPort) {
        this.jdbc = jdbc;
        this.jwt = new JwtService(secret, 3600);
        this.serviceName = serviceName;
        this.instanceId = instanceId;
        this.serverPort = serverPort;
    }

    /** Public search: only open roles are returned. */
    @GetMapping
    public List<Job> list(@RequestParam(name = "department", required = false) String department,
                          @RequestParam(name = "q", required = false) String query) {
        StringBuilder sql = new StringBuilder("SELECT * FROM jobs WHERE status = 'OPEN'");
        List<Object> parameters = new ArrayList<>();
        if (department != null && !department.isBlank()) {
            sql.append(" AND LOWER(department) = ?");
            parameters.add(department.trim().toLowerCase(Locale.ROOT));
        }
        if (query != null && !query.isBlank()) {
            sql.append(" AND (LOWER(title) LIKE ? OR LOWER(description) LIKE ? OR LOWER(skills) LIKE ?)");
            String search = "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
            parameters.add(search);
            parameters.add(search);
            parameters.add(search);
        }
        sql.append(" ORDER BY id");
        return jdbc.query(sql.toString(), JOB_ROW_MAPPER, parameters.toArray());
    }

    /** Recruiter view used to manage open, closed, and deleted roles. */
    @GetMapping("/manage")
    public List<Job> manage(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireRecruiter(authorization);
        return jdbc.query("SELECT * FROM jobs ORDER BY id DESC", JOB_ROW_MAPPER);
    }

    /** Identifies which registered instance handled a request during a load-balancing demonstration. */
    @GetMapping("/instance")
    public Map<String, Object> instance(@RequestHeader(value = "Authorization", required = false) String authorization) {
        requireRecruiter(authorization);
        return Map.of("service", serviceName, "instanceId", instanceId, "port", serverPort);
    }

    @GetMapping("/{id}")
    public Job get(@PathVariable("id") long id) {
        Job job = findJob(id);
        if ("DELETED".equals(job.status())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found");
        }
        return job;
    }

    @PostMapping
    public ResponseEntity<Job> create(@RequestBody JobInput input,
                                      @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireRecruiter(authorization);
        validate(input);

        KeyHolder keyHolder = new GeneratedKeyHolder();
        String createdAt = Instant.now().toString();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO jobs (title, department, location, description, skills, status, created_at) " +
                            "VALUES (?, ?, ?, ?, ?, 'OPEN', ?)",
                    Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, input.title().trim());
            statement.setString(2, input.department().trim());
            statement.setString(3, input.location().trim());
            statement.setString(4, input.description().trim());
            statement.setString(5, input.skills().trim());
            statement.setString(6, createdAt);
            return statement;
        }, keyHolder);

        Number generatedId = keyHolder.getKey();
        if (generatedId == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not save the role");
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(findJob(generatedId.longValue()));
    }

    /** Full update of a role's editable fields; its lifecycle status is preserved. */
    @PutMapping("/{id}")
    public Job update(@PathVariable("id") long id, @RequestBody JobInput input,
                      @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireRecruiter(authorization);
        validate(input);
        Job existing = findJob(id);
        if ("DELETED".equals(existing.status())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found");
        }
        jdbc.update("UPDATE jobs SET title = ?, department = ?, location = ?, description = ?, skills = ? " +
                        "WHERE id = ?",
                input.title().trim(), input.department().trim(), input.location().trim(),
                input.description().trim(), input.skills().trim(), id);
        return findJob(id);
    }

    /** Soft-delete to keep existing candidate applications and their job references intact. */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable("id") long id,
                                       @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireRecruiter(authorization);
        findJob(id);
        jdbc.update("UPDATE jobs SET status = 'DELETED' WHERE id = ?", id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/close")
    public Job close(@PathVariable("id") long id,
                     @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireRecruiter(authorization);
        Job existing = findJob(id);
        if ("DELETED".equals(existing.status())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found");
        }
        jdbc.update("UPDATE jobs SET status = 'CLOSED' WHERE id = ?", id);
        return findJob(id);
    }

    private Job findJob(long id) {
        List<Job> matches = jdbc.query("SELECT * FROM jobs WHERE id = ?", JOB_ROW_MAPPER, id);
        if (matches.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Job not found");
        }
        return matches.get(0);
    }

    private void validate(JobInput input) {
        if (input == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Job details are required");
        }
        validate("title", input.title(), 255);
        validate("department", input.department(), 120);
        validate("location", input.location(), 255);
        validate("description", input.description(), 2000);
        validate("skills", input.skills(), 1000);
    }

    private void validate(String field, String value, int maximumLength) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " is required");
        }
        if (value.trim().length() > maximumLength) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " must be at most " + maximumLength + " characters");
        }
    }

    private void requireRecruiter(String authorization) {
        try {
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                throw new IllegalArgumentException("Bearer token required");
            }
            Claims claims = jwt.verify(authorization.substring("Bearer ".length()));
            if (!"RECRUITER".equals(claims.get("role", String.class))) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Recruiter role required");
            }
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Valid bearer token required");
        }
    }

    public record Job(long id, String title, String department, String location, String description,
                      String skills, String status, String createdAt) { }

    public record JobInput(String title, String department, String location, String description, String skills) { }
}
