package com.talentsync.gateway;

import com.talentsync.common.JwtService;
import io.jsonwebtoken.Claims;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

@Component
public class JwtGatewayFilter implements GlobalFilter, Ordered {
    private static final Pattern PUBLIC_JOB_READ = Pattern.compile("/api/jobs(?:/\\d+)?");
    private static final Pattern APPLICATION_STATUS = Pattern.compile("/api/applications/\\d+/status");
    private static final Pattern PIPELINE_HISTORY = Pattern.compile("/api/recruitment/pipelines/\\d+/history");
    private static final Pattern PIPELINE_STATUS = Pattern.compile("/api/recruitment/pipelines/\\d+/status");

    private final JwtService jwt;

    public JwtGatewayFilter(@Value("${app.jwt.secret}") String secret) {
        this.jwt = new JwtService(secret, 3600);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        String method = exchange.getRequest().getMethod().name();

        if (isPublic(path, method) || !isTalentSyncApi(path)) {
            return chain.filter(exchange);
        }

        String authorization = exchange.getRequest().getHeaders().getFirst("Authorization");
        Claims claims;
        try {
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                return deny(exchange, HttpStatus.UNAUTHORIZED, "A valid bearer token is required");
            }
            claims = jwt.verify(authorization.substring("Bearer ".length()));
        } catch (Exception exception) {
            return deny(exchange, HttpStatus.UNAUTHORIZED, "A valid bearer token is required");
        }

        String requiredRole = requiredRole(path, method);
        if (requiredRole != null && !requiredRole.equals(claims.get("role", String.class))) {
            return deny(exchange, HttpStatus.FORBIDDEN, requiredRole + " role required");
        }
        return chain.filter(exchange);
    }

    private boolean isPublic(String path, String method) {
        return path.startsWith("/api/auth/")
                || ("GET".equals(method) && PUBLIC_JOB_READ.matcher(path).matches())
                || "/actuator/health".equals(path);
    }

    private boolean isTalentSyncApi(String path) {
        return path.startsWith("/api/jobs")
                || path.startsWith("/api/applications")
                || path.startsWith("/api/recruitment");
    }

    private String requiredRole(String path, String method) {
        if (path.startsWith("/api/jobs")) {
            return "RECRUITER";
        }
        if ("/api/applications".equals(path) && "POST".equals(method)) {
            return "CANDIDATE";
        }
        if ("/api/applications/mine".equals(path) && "GET".equals(method)) {
            return "CANDIDATE";
        }
        if ("/api/applications".equals(path) && "GET".equals(method)) {
            return "RECRUITER";
        }
        if (APPLICATION_STATUS.matcher(path).matches() && "PATCH".equals(method)) {
            return "RECRUITER";
        }
        if ("/api/recruitment/pipelines".equals(path) && "POST".equals(method)) {
            return "CANDIDATE";
        }
        if ("/api/recruitment/pipelines/mine".equals(path) && "GET".equals(method)) {
            return "CANDIDATE";
        }
        if ("/api/recruitment/pipelines".equals(path) && "GET".equals(method)) {
            return "RECRUITER";
        }
        if (PIPELINE_STATUS.matcher(path).matches() && "PATCH".equals(method)) {
            return "RECRUITER";
        }
        // The recruitment service checks application ownership for candidates.
        if (PIPELINE_HISTORY.matcher(path).matches() && "GET".equals(method)) {
            return null;
        }
        return null;
    }

    private Mono<Void> deny(ServerWebExchange exchange, HttpStatus status, String message) {
        byte[] body = ("{\"error\":\"" + message + "\"}").getBytes(StandardCharsets.UTF_8);
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        return exchange.getResponse().writeWith(Mono.just(
                exchange.getResponse().bufferFactory().wrap(body)));
    }

    @Override
    public int getOrder() {
        return -1;
    }
}
