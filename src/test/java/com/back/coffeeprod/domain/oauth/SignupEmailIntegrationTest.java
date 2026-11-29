package com.back.coffeeprod.domain.oauth;

import com.back.coffeeprod.domain.member.entity.*;
import com.back.coffeeprod.domain.member.repository.MemberRepository;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.*;
import tools.jackson.databind.*;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(SignupEmailIntegrationTest.Config.class)
@TestPropertySource(properties={"spring.jpa.show-sql=false","spring.jpa.open-in-view=false","spring.flyway.enabled=true","spring.jpa.hibernate.ddl-auto=validate",
    "jwt.secret-key=signup-email-synthetic-signing-key-at-least-32-bytes","jwt.access-expiration=1800000","jwt.refresh-expiration=1209600000",
    "pg.toss.client-key=unused","pg.toss.secret-key=unused","AUTH_VERIFICATION_SECRET=signup-synthetic-verification-secret-32-bytes"})
@Testcontainers @Tag("oauth-infra")
class SignupEmailIntegrationTest {
    @Container static final GenericContainer<?> REDIS=new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    @Container static final GenericContainer<?> POSTGRES=new GenericContainer<>("postgres:16-alpine").withEnv("POSTGRES_PASSWORD","synthetic").withExposedPorts(5432);
    static final ObjectMapper JSON=new ObjectMapper();
    static final Map<String,String> CODES=new ConcurrentHashMap<>();
    static volatile MailSender.Outcome outcome=MailSender.Outcome.SENT;
    @TestConfiguration static class Config {
        @Bean @Primary MailSender fakeMail(){return (email,code,key)->{CODES.put(email,code);return outcome;};}
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url",()->"jdbc:postgresql://"+POSTGRES.getHost()+":"+POSTGRES.getMappedPort(5432)+"/postgres");
        p.add("spring.datasource.driver-class-name",()->"org.postgresql.Driver");p.add("spring.datasource.username",()->"postgres");p.add("spring.datasource.password",()->"synthetic");
        p.add("spring.jpa.properties.hibernate.dialect",()->"org.hibernate.dialect.PostgreSQLDialect");
        p.add("spring.data.redis.host",REDIS::getHost);p.add("spring.data.redis.port",()->REDIS.getMappedPort(6379));p.add("spring.data.redis.password",()->"");
    }
    @LocalServerPort int port;
    @Autowired MemberRepository members;
    @Autowired AuthStore store;
    @Autowired EmailVerificationService verification;
    @Autowired OAuthAccountService oauth;
    @Autowired org.springframework.data.redis.connection.RedisConnectionFactory redis;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @BeforeEach void reset() {
        outcome = MailSender.Outcome.SENT;
        CODES.clear();
        try (var connection = redis.getConnection()) {
            connection.serverCommands().flushDb();
        }
    }

    @Test void verificationRequiresOwnershipAndDoesNotRevealExistingAddressBeforeCode() throws Exception {
        String existing = email();
        var member = Member.builder().email(existing).name("기존 회원").nickname(UUID.randomUUID().toString()).build();
        member.updateStatus(MemberStatus.SUSPENDED);
        members.saveAndFlush(member);
        String fresh = email();
        var oldSend = send(existing, null);
        var newSend = send(" " + fresh.toUpperCase(Locale.ROOT) + " ", null);
        assertEquals(oldSend.propertyNames(), newSend.propertyNames());
        assertTrue(CODES.containsKey(existing));
        assertTrue(CODES.containsKey(fresh));
        String oldTx = oldSend.path("transactionId").asText();
        String newTx = newSend.path("transactionId").asText();
        assertEquals(400, post("signup/email/verify", Map.of("email", existing, "transactionId", oldTx,
                "code", different(CODES.get(existing)))).statusCode());
        var old = verify(existing, oldTx);
        assertFalse(old.path("available").asBoolean());
        assertFalse(old.has("grant"));
        var available = verify(fresh, newTx);
        assertTrue(available.path("available").asBoolean());
        String grant = available.path("grant").asText();
        assertEquals(400, post("signup", signup(existing, newTx, grant)).statusCode());
        assertEquals(fresh, ok(post("signup", signup(" " + fresh.toUpperCase(Locale.ROOT) + " ", newTx, grant))).path("email").asText());
        assertEquals(400, post("signup", signup(fresh, newTx, grant)).statusCode());
        assertEquals(200, post("login", Map.of("email", " " + fresh.toUpperCase(Locale.ROOT) + " ", "password", "ExamplePassword123!")).statusCode());
    }

    @Test void successfulResendReplacesCodeAndUnknownPreservesIt() throws Exception {
        String email = email();
        String tx = send(email, null).path("transactionId").asText();
        String original = CODES.get(email);
        assertEquals(429, post("signup/email/send", Map.of("email", email, "transactionId", tx)).statusCode());
        clearCooldown(email);
        outcome = MailSender.Outcome.UNKNOWN;
        assertEquals(503, post("signup/email/send", Map.of("email", email, "transactionId", tx)).statusCode());
        assertTrue(ok(post("signup/email/verify", Map.of("email", email, "transactionId", tx, "code", original))).has("grant"));

        outcome = MailSender.Outcome.SENT;
        String second = email();
        String secondTx = send(second, null).path("transactionId").asText();
        // 발송기가 같은 번호를 다시 고를 가능성이 있으므로 이전 바인딩의 검증값을 고정한다.
        String replaced = "999999";
        String binding = verification.digest("LOCAL_SIGNUP_EMAIL:" + second + ":" + secondTx);
        String codeKey = "auth:mail:code:" + binding;
        store.eval("redis.call('HSET',KEYS[1],'digest',ARGV[1]); return 'OK'", List.of(codeKey),
                verification.digest(binding + ":" + replaced));
        clearCooldown(second);
        outcome = MailSender.Outcome.SENT;
        assertEquals(secondTx, send(second, secondTx).path("transactionId").asText());
        var digest = store.eval("return redis.call('HGET',KEYS[1],'digest')",List.of(codeKey));
        assertEquals(verification.digest(binding + ":" + CODES.get(second)), digest);
        assertTrue(verify(second, secondTx).has("grant"));
    }

    @Test void noVerificationNoSignupAndCrossPurposeGrantCannotBeConsumed() throws Exception {
        String email = email();
        String tx = send(email, null).path("transactionId").asText();
        assertEquals(400, post("signup", Map.of("email", email, "name", "회원", "nickname", "시험",
                "password", "ExamplePassword123!")).statusCode());
        assertThrows(com.back.coffeeprod.global.exception.CustomException.class,
                () -> verification.verify(EmailVerificationService.Purpose.PASSWORD_RESET, email, tx, CODES.get(email)));
        String grant = verify(email, tx).path("grant").asText();
        assertThrows(com.back.coffeeprod.global.exception.CustomException.class,
                () -> verification.consume(EmailVerificationService.Purpose.OAUTH_SIGNUP_EMAIL, email, tx, grant));
        assertEquals(200, post("signup", signup(email, tx, grant)).statusCode());
        var old = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/check-email?email=" + email)).build();
        assertEquals(410, HttpClient.newHttpClient().send(old, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test void expiredCodeAndExpiredGrantAreRejected() throws Exception {
        String email = email();
        String tx = send(email, null).path("transactionId").asText();
        String binding = verification.digest("LOCAL_SIGNUP_EMAIL:" + email + ":" + tx);
        store.eval("redis.call('DEL',KEYS[1]); return 'OK'", List.of("auth:mail:code:" + binding));
        assertEquals(400, post("signup/email/verify", Map.of("email", email, "transactionId", tx,
                "code", CODES.get(email))).statusCode());
        clearCooldown(email);
        send(email, tx);
        String grant = verify(email, tx).path("grant").asText();
        store.eval("redis.call('DEL',KEYS[1]); return 'OK'", List.of("auth:signup-email:grant:" + grant));
        assertEquals(400, post("signup", signup(email, tx, grant)).statusCode());
    }

    @Test void concurrentLocalAndOAuthRegistrationCannotCreateDuplicateEmail() throws Exception {
        String email = email();
        String tx = send(email, null).path("transactionId").asText();
        String grant = verify(email, tx).path("grant").asText();
        String oauthId = AuthStore.random();
        var transaction = Map.of("purpose", "LOGIN", "verified", "true", "email", email.toUpperCase(Locale.ROOT),
                "provider", "google", "subjectHash", AuthStore.hash(email), "status", "READY");
        store.create(oauthId, transaction, 600);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var ready = new CyclicBarrier(2);
            var localResult = pool.submit(() -> {
                ready.await(5, TimeUnit.SECONDS);
                return post("signup", signup(email, tx, grant)).statusCode();
            });
            var oauthResult = pool.submit(() -> {
                ready.await(5, TimeUnit.SECONDS);
                try {
                    oauth.signup(oauthId, transaction, email, "회원", UUID.randomUUID().toString(), null);
                    return 200;
                } catch (com.back.coffeeprod.global.exception.CustomException ex) {
                    return ex.getErrorCode().getStatus();
                }
            });
            assertEquals(List.of(200,409), java.util.stream.Stream.of(localResult.get(), oauthResult.get()).sorted().toList());
        }
        assertEquals(1, jdbc.queryForObject("select count(*) from member where lower(btrim(email)) = ?", Integer.class, email));
    }

    private void clearCooldown(String email) {
        store.eval("redis.call('DEL',KEYS[1]); return 'OK'", List.of("auth:mail:cooldown:" + verification.digest(email)));
    }

    private String email() {
        return UUID.randomUUID() + "@example.test";
    }

    private String different(String code) {
        return "000000".equals(code) ? "000001" : "000000";
    }

    private Map<String, String> signup(String email, String tx, String grant) {
        return Map.of("email", email, "transactionId", tx, "grant", grant, "password", "ExamplePassword123!",
                "name", "테스트 회원", "nickname", UUID.randomUUID().toString());
    }

    private JsonNode send(String email, String transaction) throws Exception {
        return ok(post("signup/email/send", transaction == null ? Map.of("email", email)
                : Map.of("email", email, "transactionId", transaction)));
    }

    private JsonNode verify(String email, String transaction) throws Exception {
        return ok(post("signup/email/verify", Map.of("email", email, "transactionId", transaction, "code", CODES.get(email))));
    }

    private HttpResponse<String> post(String path, Object body) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/" + path))
                .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode ok(HttpResponse<String> response) {
        assertEquals(200, response.statusCode());
        return JSON.readTree(response.body()).path("data");
    }
}
