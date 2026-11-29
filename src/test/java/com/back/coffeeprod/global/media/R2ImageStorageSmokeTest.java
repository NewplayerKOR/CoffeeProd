package com.back.coffeeprod.global.media;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.mock.env.MockEnvironment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.back.coffeeprod.global.exception.CustomException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Tag("oauth-infra")
@EnabledIfEnvironmentVariable(named = "IMAGE_S3_TEST_ENDPOINT", matches = "http://127[.]0[.]0[.]1:[0-9]+")
class R2ImageStorageSmokeTest {
    @Test
    void sharedBucketSeparatesSignedImageOperationsFromProductKeys() throws Exception {
        String endpoint = System.getenv("IMAGE_S3_TEST_ENDPOINT");
        assertEquals("127.0.0.1", URI.create(endpoint).getHost());
        var config = new MockEnvironment().withProperty("R2_IMAGE_ENDPOINT", endpoint)
                .withProperty("R2_IMAGE_BUCKET", "coffeeprod-img")
                .withProperty("R2_IMAGE_PUBLIC_BASE_URL", "https://img.example.test/")
                .withProperty("R2_IMAGE_ACCESS_KEY_ID", "S3RVER")
                .withProperty("R2_IMAGE_SECRET_ACCESS_KEY", "S3RVER");
        var storage = new R2ImageStorage(config);
        try {
            byte[] bytes = {8, 6, 5};
            String profile = ImageKind.PROFILE.prefix() + UUID.randomUUID() + ".jpg";
            String review = ImageKind.REVIEW.prefix() + UUID.randomUUID() + ".jpg";
            storage.put(ImageKind.PROFILE, profile, bytes);
            storage.put(ImageKind.REVIEW, review, bytes);

            assertEquals("https://img.example.test/" + profile, storage.publicUrl(ImageKind.PROFILE, profile));
            assertEquals("https://img.example.test/" + review, storage.publicUrl(ImageKind.REVIEW, review));
            assertNull(storage.publicUrl(ImageKind.REVIEW, profile));
            assertArrayEquals(bytes, storage.read(ImageKind.PROFILE, profile));
            assertArrayEquals(bytes, storage.read(ImageKind.REVIEW, review));
            assertTrue(storage.list(ImageKind.PROFILE, null).objects().stream().anyMatch(object -> object.key().equals(profile)));
            assertTrue(storage.list(ImageKind.REVIEW, null).objects().stream().anyMatch(object -> object.key().equals(review)));
            assertFalse(storage.list(ImageKind.REVIEW, null).objects().stream().anyMatch(object -> object.key().equals(profile)));
            assertThrows(CustomException.class, () -> storage.delete(ImageKind.REVIEW, profile));
            assertThrows(CustomException.class, () -> storage.delete(ImageKind.REVIEW, "products/catalog.jpg"));

            try (var http = HttpClient.newHttpClient()) {
                var request = HttpRequest.newBuilder(URI.create(endpoint + "/coffeeprod-img/" + profile)).build();
                var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
                assertEquals(200, response.statusCode());
                assertArrayEquals(bytes, response.body());
                assertEquals("no-store", response.headers().firstValue("Cache-Control").orElseThrow());
                storage.delete(ImageKind.PROFILE, profile);
                assertEquals(404, http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
            }
            assertArrayEquals(bytes, storage.read(ImageKind.REVIEW, review));
            storage.delete(ImageKind.REVIEW, review);
            assertThrows(CustomException.class, () -> storage.read(ImageKind.REVIEW, review));
        } finally {
            storage.close();
        }
    }
}
