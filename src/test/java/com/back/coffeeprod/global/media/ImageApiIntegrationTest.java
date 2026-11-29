package com.back.coffeeprod.global.media;

import com.back.coffeeprod.domain.member.entity.Member;
import com.back.coffeeprod.domain.member.repository.MemberRepository;
import com.back.coffeeprod.domain.oauth.AuthStore;
import com.back.coffeeprod.domain.oauth.OAuthAccountService;
import com.back.coffeeprod.domain.oauth.SocialAccount;
import com.back.coffeeprod.domain.oauth.SocialAccountRepository;
import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import com.back.coffeeprod.global.security.jwt.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(ImageApiIntegrationTest.StorageConfig.class)
@TestPropertySource(properties = {
        "spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=validate", "spring.jpa.show-sql=false",
        "spring.jpa.open-in-view=true", "jwt.secret-key=image-integration-synthetic-signing-key-32",
        "jwt.access-expiration=1800000", "jwt.refresh-expiration=1209600000",
        "pg.toss.client-key=unused", "pg.toss.secret-key=unused", "app.payment.workers-enabled=false"
})
@Testcontainers
@Tag("oauth-infra")
class ImageApiIntegrationTest {
    private static final String PROFILE = "/api/v1/members/me/profile-image";
    private static final String PASSWORD = "SyntheticPassword123!";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Container static final GenericContainer<?> POSTGRES =
            new GenericContainer<>("postgres:16-alpine").withEnv("POSTGRES_PASSWORD", "synthetic").withExposedPorts(5432);
    @Container static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url",
                () -> "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/postgres");
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "synthetic");
        registry.add("spring.jpa.properties.hibernate.dialect", () -> "org.hibernate.dialect.PostgreSQLDialect");
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
    }

    @TestConfiguration
    static class StorageConfig {
        @Bean @Primary
        FakeStorage storage() {
            return new FakeStorage();
        }
    }

    static final class FakeStorage implements ImageStorage {
        final Map<String, byte[]> files = new ConcurrentHashMap<>();
        final AtomicInteger puts = new AtomicInteger();
        volatile int failOnPut;
        volatile boolean failDelete;

        public boolean enabled(ImageKind kind) { return true; }

        public void put(ImageKind kind, String key, byte[] bytes) {
            files.put(key, bytes);
            if (puts.incrementAndGet() == failOnPut) {
                throw new CustomException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
            }
        }

        public byte[] read(ImageKind kind, String key) {
            byte[] bytes = files.get(key);
            if (bytes == null) {
                throw new CustomException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
            }
            return bytes;
        }

        public void delete(ImageKind kind, String key) {
            if (failDelete) {
                throw new CustomException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
            }
            files.remove(key);
        }

        public ObjectPage list(ImageKind kind, String token) {
            return new ObjectPage(files.keySet().stream().filter(key -> key.startsWith(kind.prefix()))
                    .map(key -> new StoredObject(key, Instant.EPOCH)).toList(), null);
        }
    }

    @Autowired FakeStorage storage;
    @Autowired MemberRepository members;
    @Autowired PasswordEncoder encoder;
    @Autowired JwtUtil jwt;
    @Autowired JdbcTemplate jdbc;
    @Autowired ImageObjects objects;
    @Autowired OAuthAccountService oauth;
    @Autowired SocialAccountRepository accounts;
    @Autowired AuthStore auth;
    @LocalServerPort int port;

    @BeforeEach
    void resetStorageFailures() {
        storage.failOnPut = 0;
        storage.failDelete = false;
    }

    @Test void privateImageUsesCurrentMemberAndReencodesAndDeletes() throws Exception {
        Member owner = member(false);
        Member other = member(false);
        assertEquals(401, request("GET", PROFILE, null, null, null).statusCode());
        assertEquals(404, request("GET", PROFILE, token(owner), null, null).statusCode());
        assertFalse(data(request("GET", "/api/v1/members/me", token(owner), null, null), 200)
                .path("hasProfileImage").asBoolean());
        assertTrue(data(upload(owner, png(900, 450, new Color(0, 0, 0, 0))), 200).path("hasProfileImage").asBoolean());

        var result = request("GET", PROFILE, token(owner), null, null);
        assertEquals(200, result.statusCode());
        assertEquals("image/jpeg", result.headers().firstValue("Content-Type").orElseThrow());
        assertTrue(result.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"));
        assertTrue(result.headers().firstValue("Cache-Control").orElseThrow().contains("private"));
        var image = ImageIO.read(new ByteArrayInputStream(result.body()));
        assertEquals(512, image.getWidth());
        assertEquals(512, image.getHeight());
        assertEquals(Color.WHITE.getRGB(), image.getRGB(0, 0));
        assertEquals(404, request("GET", PROFILE, token(other), null, null).statusCode());
        assertTrue(data(request("GET", "/api/v1/members/me", token(owner), null, null), 200)
                .path("hasProfileImage").asBoolean());

        String key = profileKey(owner);
        assertEquals(200, request("DELETE", PROFILE, token(owner), null, null).statusCode());
        assertEquals(200, request("DELETE", PROFILE, token(owner), null, null).statusCode());
        assertEquals(404, request("GET", PROFILE, token(owner), null, null).statusCode());
        assertEquals("RETIRED", state(key));
        objects.cleanup(ImageKind.PROFILE);
        assertFalse(storage.files.containsKey(key));
    }

    @Test void invalidAndOversizedImagesNeverReachStorage() throws Exception {
        var owner = member(false);
        int before = storage.puts.get();
        assertEquals(400, upload(owner, "<svg/>".getBytes(StandardCharsets.UTF_8)).statusCode());
        assertEquals(400, upload(owner, png(4097, 1, Color.BLACK)).statusCode());
        assertEquals(413, upload(owner, new byte[5 * 1024 * 1024 + 1]).statusCode());
        assertEquals(before, storage.puts.get());
    }

    @Test void storageFailurePreservesProfileAndExpiredPreparationAndFailedDeletionRecover() throws Exception {
        var owner = member(false);
        assertEquals(200, upload(owner, png(40, 40, Color.BLUE)).statusCode());
        String original = profileKey(owner);
        storage.failOnPut = storage.puts.get() + 1;
        assertEquals(503, upload(owner, png(40, 40, Color.RED)).statusCode());
        assertEquals(original, profileKey(owner));
        String prepared = jdbc.queryForObject(
                "select object_key from image_object where state = 'PREPARED' and kind = 'PROFILE'", String.class);
        expire(prepared);
        storage.failDelete = true;
        objects.cleanup(ImageKind.PROFILE);
        assertEquals("RETIRED", state(prepared));
        assertTrue(storage.files.containsKey(prepared));
        storage.failDelete = false;
        expire(prepared);
        objects.cleanup(ImageKind.PROFILE);
        assertFalse(storage.files.containsKey(prepared));
        assertTrue(storage.files.containsKey(original));
    }

    @Test void simultaneousReplacementsAndLocalWithdrawalLeaveOnlyCurrentReference() throws Exception {
        var owner = member(false);
        assertEquals(200, upload(owner, png(40, 40, Color.BLUE)).statusCode());
        String old = profileKey(owner);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> upload(owner, png(40, 40, Color.BLACK)).statusCode());
            var second = pool.submit(() -> upload(owner, png(40, 40, Color.WHITE)).statusCode());
            assertEquals(200, first.get());
            assertEquals(200, second.get());
        }
        String current = profileKey(owner);
        assertNotEquals(old, current);
        assertEquals("LIVE", state(current));
        assertEquals("RETIRED", state(old));
        var response = request("DELETE", "/api/v1/members/me", token(owner), "application/json",
                JSON.writeValueAsBytes(Map.of("currentPassword", PASSWORD)));
        assertEquals(200, response.statusCode());
        assertNull(profileKey(owner));
        assertEquals("RETIRED", state(current));
    }

    @Test void oauthWithdrawalAndReconciliationKeepCurrentKeys() throws Exception {
        var owner = member(true);
        var other = member(false);
        assertEquals(200, upload(owner, png(40, 40, Color.BLUE)).statusCode());
        assertEquals(200, upload(other, png(40, 40, Color.WHITE)).statusCode());
        String ownerKey = profileKey(owner);
        String liveKey = profileKey(other);
        String unknown = ImageKind.PROFILE.prefix() + UUID.randomUUID() + ".jpg";
        storage.files.put(unknown, new byte[]{1});
        objects.reconcile(ImageKind.PROFILE, null);
        assertEquals("RETIRED", state(unknown));
        assertEquals("LIVE", state(liveKey));
        withdrawOAuth(owner);
        assertNull(profileKey(owner));
        assertEquals("RETIRED", state(ownerKey));
        for (int i = 0; i < 2; i++) {
            objects.cleanup(ImageKind.PROFILE);
        }
        assertTrue(storage.files.containsKey(liveKey));
        assertFalse(storage.files.containsKey(unknown));
    }

    private void withdrawOAuth(Member member) {
        String subject = AuthStore.hash(UUID.randomUUID().toString());
        accounts.saveAndFlush(new SocialAccount(member, "google", subject));
        String id = AuthStore.random();
        var flow = Map.of("purpose", "WITHDRAW", "provider", "google", "subjectHash", subject, "status", "READY",
                "memberId", member.getId().toString(), "confirmationExpires", Long.toString(System.currentTimeMillis() + 60_000));
        auth.create(id, flow, 60);
        oauth.withdraw(id, flow, member.getId());
    }

    private void expire(String key) {
        jdbc.update("update image_object set cleanup_at = current_timestamp - interval '1 minute' where object_key = ?", key);
    }

    private String state(String key) {
        return jdbc.queryForObject("select state from image_object where object_key = ?", String.class, key);
    }

    private String profileKey(Member member) {
        return jdbc.queryForObject("select profile_image_key from member where member_id = ?", String.class, member.getId());
    }

    private Member member(boolean social) {
        String id = UUID.randomUUID().toString();
        return members.saveAndFlush(Member.builder().email(id + "@example.test").name("회원").nickname(id)
                .password(social ? null : encoder.encode(PASSWORD)).build());
    }

    private String token(Member member) {
        return jwt.generateAccessToken(member.getId(), member.getRole(), member.getTokenVersion());
    }

    private byte[] png(int width, int height, Color color) throws Exception {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        var output = new ByteArrayOutputStream();
        ImageIO.write(image, "png", output);
        return output.toByteArray();
    }

    private HttpResponse<byte[]> upload(Member owner, byte[] file) throws Exception {
        return multipart("PUT", PROFILE, token(owner), null, "file", List.of(file));
    }

    private HttpResponse<byte[]> multipart(String method, String path, String jwt, Object payload,
                                           String part, List<byte[]> images) throws Exception {
        String boundary = "image-check-" + UUID.randomUUID();
        var output = new ByteArrayOutputStream();
        if (payload != null) {
            output.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"review\"\r\n"
                    + "Content-Type: application/json\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            output.write(JSON.writeValueAsBytes(payload));
            output.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        for (byte[] image : images) {
            output.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + part
                    + "\"; filename=\"arbitrary.bin\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            output.write(image);
            output.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        output.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return request(method, path, jwt, "multipart/form-data; boundary=" + boundary, output.toByteArray());
    }

    private HttpResponse<byte[]> request(String method, String path, String jwt, String contentType, byte[] body)
            throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).timeout(Duration.ofSeconds(15));
        if (jwt != null) {
            request.header("Authorization", "Bearer " + jwt);
        }
        if (contentType != null) {
            request.header("Content-Type", contentType);
        }
        return HTTP.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private JsonNode data(HttpResponse<byte[]> response, int expected) {
        assertEquals(expected, response.statusCode());
        return JSON.readTree(response.body()).path("data");
    }
}
