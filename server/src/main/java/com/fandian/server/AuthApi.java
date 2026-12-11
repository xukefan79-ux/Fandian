package com.fandian.server;

import com.auth0.jwt.JWT;
import com.auth0.jwt.JWTVerifier;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.sql.Timestamp;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class AuthApi {
    private final JdbcTemplate db;
    private final Tokens tokens;
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(12);

    AuthApi(JdbcTemplate db, Tokens tokens) {
        this.db = db;
        this.tokens = tokens;
    }

    record Login(String studentNo, String password) {}
    record Session(long userId, String studentNo, String token) {}
    record User(long id, String studentNo, String hash) {}

    @GetMapping("/health")
    Object health() {
        // A successful connection alone can mask an uninitialised installation.
        Integer found = db.queryForObject("""
            SELECT COUNT(*) FROM information_schema.tables
            WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'
            AND table_name IN ('users','login_sessions','stores','dishes','meals','food_diary','registration_invites','menu_imports','dish_menu_sources','companion_memories','meal_rooms','room_candidates','room_members')
            """, Integer.class);
        if (found == null || found != 13) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "用餐数据库尚未初始化完成");
        }
        return java.util.Map.of("status", "ok");
    }

    @PostMapping("/auth/login")
    Session login(@RequestBody Login in) {
        String student = Http.text(in.studentNo(), 32, true, "学号");
        String password = in.password();
        if (password == null || password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw unauthorized();
        }
        var found = db.query("SELECT id,student_no,password_hash FROM users WHERE student_no=?",
            (rs, row) -> new User(rs.getLong(1), rs.getString(2), rs.getString(3)), student);
        if (found.isEmpty() || !passwords.matches(password, found.getFirst().hash())) throw unauthorized();
        User user = found.getFirst();
        return new Session(user.id(), user.studentNo(), tokens.issue(user.id()));
    }

    record Registration(String studentNo, String password, String invite) {}

    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/auth/register")
    @ResponseStatus(HttpStatus.CREATED)
    Session register(@RequestBody Registration in) {
        String student = Http.text(in.studentNo(),32,true,"账号");
        Http.require(student.matches("[A-Za-z0-9_-]{3,32}"),"账号需为 3 至 32 位字母、数字、下划线或短横线");
        String password = in.password();
        Http.require(password!=null && !password.isBlank() && password.length()>=8 &&
            password.getBytes(StandardCharsets.UTF_8).length<=72,"密码至少 8 个字符，最多 72 字节");
        String invite = Http.text(in.invite(),32,true,"邀请码");
        Http.require(invite.matches("[0-9a-f]{32}"),"邀请码无效或已过期");
        // A failed account insert rolls back redemption, including under concurrent use.
        int claimed = db.update("UPDATE registration_invites SET used_at=UTC_TIMESTAMP(3) "+
            "WHERE code_hash=SHA2(?,256) AND used_at IS NULL AND expires_at>UTC_TIMESTAMP(3)",invite);
        Http.require(claimed==1,"邀请码无效或已过期");
        try {
            db.update("INSERT INTO users(student_no,password_hash) VALUES (?,?)",student,passwords.encode(password));
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"账号已被使用");
        }
        Long id = db.queryForObject("SELECT id FROM users WHERE student_no=?",Long.class,student);
        return new Session(id,student,tokens.issue(id));
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(@RequestAttribute("uid") long user, @RequestAttribute("sid") String session) {
        db.update("DELETE FROM login_sessions WHERE id=? AND user_id=?", session, user);
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "学号或密码不正确");
    }
}

@Configuration
class InitialAccount {
    @Bean
    ApplicationRunner initialStudent(JdbcTemplate db,
        @Value("${meals.initial-student}") String student,
        @Value("${meals.initial-password}") String password) {
        return args -> {
            if (student.isBlank() && password.isBlank()) return;
            if (student.isBlank() || student.length() > 32 || password.length() < 8 ||
                password.getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new IllegalArgumentException("Provide a student number and a password of 8–72 bytes");
            }
            db.update("INSERT INTO users(student_no,password_hash) VALUES (?,?) ON DUPLICATE KEY UPDATE id=id",
                student.strip(), new BCryptPasswordEncoder(12).encode(password));
        };
    }
}

@Component
class Tokens extends OncePerRequestFilter {
    private final JdbcTemplate db;
    private final Algorithm algorithm;
    private final JWTVerifier verifier;

    Tokens(JdbcTemplate db, @Value("${meals.jwt-secret}") String secret) {
        this.db = db;
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) throw new IllegalArgumentException("MEALS_JWT_SECRET must be at least 32 bytes");
        algorithm = Algorithm.HMAC256(key);
        verifier = JWT.require(algorithm).withIssuer("campus-meals").build();
    }

    String issue(long user) {
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Instant expires = now.plus(7, ChronoUnit.DAYS);
        db.update("DELETE FROM login_sessions WHERE expires_at < ?", Timestamp.from(now));
        db.update("INSERT INTO login_sessions(id,user_id,expires_at) VALUES (?,?,?)", id, user, Timestamp.from(expires));
        return JWT.create().withIssuer("campus-meals").withSubject(Long.toString(user)).withJWTId(id)
            .withIssuedAt(now).withExpiresAt(expires).sign(algorithm);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().startsWith("/api/") ||
            (request.getMethod().equals("POST") && java.util.Set.of("/api/auth/login","/api/auth/register").contains(request.getServletPath())) ||
            (request.getMethod().equals("GET") && request.getServletPath().equals("/api/health"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {
        String authorization = request.getHeader("Authorization");
        try {
            if (authorization == null || !authorization.startsWith("Bearer ")) throw new JWTVerificationException("Token required");
            var token = verifier.verify(authorization.substring(7));
            long user = Long.parseLong(token.getSubject());
            Integer active = db.queryForObject(
                "SELECT COUNT(*) FROM login_sessions WHERE id=? AND user_id=? AND expires_at>?",
                Integer.class, token.getId(), user, Timestamp.from(Instant.now()));
            if (active == null || active != 1) throw new JWTVerificationException("Session expired");
            request.setAttribute("uid", user);
            request.setAttribute("sid", token.getId());
        } catch (JWTVerificationException | NumberFormatException e) {
            response.setStatus(401);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"message\":\"请重新登录\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
