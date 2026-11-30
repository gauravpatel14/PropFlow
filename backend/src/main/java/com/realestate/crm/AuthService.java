package com.realestate.crm;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

record Staff(long id, String fullName, String email, String role) {
    boolean admin() { return role.equals("ADMIN"); }
    boolean agent() { return role.equals("AGENT"); }
    void requireAdmin() { if (!admin()) throw ApiError.forbidden(); }
    void requireWriter() { if (!admin() && !agent()) throw ApiError.forbidden(); }
}

record Session(Staff user, String id) {}

@Service
class AuthService {
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final String HEADER = encode("{\"alg\":\"HS256\",\"typ\":\"JWT\"}");
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final byte[] secret;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);
    private final String dummy = passwords.encode(UUID.randomUUID().toString());

    AuthService(JdbcTemplate db, ObjectMapper json, @Value("${crm.jwt-secret}") String secret) {
        this.db = db;
        this.json = json;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        if (this.secret.length < 32) throw new IllegalArgumentException("CRM_JWT_SECRET must be at least 32 bytes.");
    }

    @Bean
    ApplicationRunner bootstrap(@Value("${crm.admin-email}") String email, @Value("${crm.admin-password}") String password) {
        return args -> {
            if (email.isBlank() && password.isBlank()) return;
            Long admins = db.queryForObject("SELECT COUNT(*) FROM users WHERE role='ADMIN' AND active AND deleted_at IS NULL",Long.class);
            if (admins == 0) {
                db.update("INSERT INTO users(role,full_name,email,password_hash) VALUES ('ADMIN','Administrator',?,?)",
                    Input.email(email), hash(password));
            }
        };
    }

    String hash(String password) {
        if (password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiError.bad("Password must have at least 8 characters and at most 72 UTF-8 bytes.");
        }
        return passwords.encode(password);
    }

    @Transactional
    Map<String,Object> login(String email, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) throw ApiError.unauthorized();
        var rows = db.queryForList("SELECT id,full_name,email,role,password_hash FROM users WHERE email=? AND active AND deleted_at IS NULL FOR UPDATE",email);
        var row = rows.isEmpty() ? null : rows.getFirst();
        if (!passwords.matches(password,row == null ? dummy : (String)row.get("password_hash")) || row == null) throw ApiError.unauthorized();
        var user = new Staff(((Number)row.get("id")).longValue(),(String)row.get("full_name"),(String)row.get("email"),(String)row.get("role"));
        var id = UUID.randomUUID().toString();
        var expires = Instant.now().plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        db.update("INSERT INTO sessions(id,user_id,expires_at) VALUES (?,?,?)",id,user.id(),Timestamp.from(expires));
        String body = HEADER+"."+encode(json.writeValueAsString(Map.of("sub",Long.toString(user.id()),"jti",id,"exp",expires.getEpochSecond())));
        return Map.of("token",body+"."+ENCODER.encodeToString(sign(body)),"user",user);
    }

    Session authenticate(String token) {
        if (token.length() > 2048) throw ApiError.unauthorized();
        String[] parts = token.split("\\.",-1);
        if (parts.length != 3 || !HEADER.equals(parts[0])) throw ApiError.unauthorized();
        long userId;
        String sessionId;
        try {
            if (!MessageDigest.isEqual(sign(parts[0]+"."+parts[1]),DECODER.decode(parts[2]))) throw ApiError.unauthorized();
            var claims = json.readTree(DECODER.decode(parts[1]));
            if (claims.path("exp").asLong() <= Instant.now().getEpochSecond()) throw ApiError.unauthorized();
            userId = Long.parseLong(claims.path("sub").asString());
            sessionId = UUID.fromString(claims.path("jti").asString()).toString();
        } catch (RuntimeException error) {
            throw ApiError.unauthorized();
        }
        return db.query("""
            SELECT u.id,u.full_name,u.email,u.role FROM sessions s JOIN users u ON u.id=s.user_id
            WHERE s.id=? AND u.id=? AND s.expires_at>CURRENT_TIMESTAMP(6) AND u.active AND u.deleted_at IS NULL
            """,(rs,i) -> new Session(new Staff(rs.getLong("id"),rs.getString("full_name"),rs.getString("email"),rs.getString("role")),sessionId),
            sessionId,userId).stream().findFirst().orElseThrow(ApiError::unauthorized);
    }

    void logout(Session session) { db.update("DELETE FROM sessions WHERE id=?",session.id()); }

    @Scheduled(fixedDelay = 3600000)
    void purgeExpired() { db.update("DELETE FROM sessions WHERE expires_at<=CURRENT_TIMESTAMP(6)"); }

    private static String encode(String text) { return ENCODER.encodeToString(text.getBytes(StandardCharsets.UTF_8)); }

    private byte[] sign(String input) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret,"HmacSHA256"));
            return mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.GeneralSecurityException error) {
            throw new IllegalStateException("JWT signing unavailable",error);
        }
    }
}
