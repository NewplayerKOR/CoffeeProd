package com.back.coffeeprod.global.media;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.mock.env.MockEnvironment;

import java.net.URI;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Tag("oauth-infra")
@EnabledIfEnvironmentVariable(named = "IMAGE_S3_TEST_ENDPOINT", matches = "http://127[.]0[.]0[.]1:[0-9]+")
class R2ImageStorageSmokeTest {
    @Test
    void privateBucketsAcceptSignedPutReadListAndDelete() {
        String endpoint = System.getenv("IMAGE_S3_TEST_ENDPOINT");
        assertEquals("127.0.0.1", URI.create(endpoint).getHost());
        var config = new MockEnvironment().withProperty("R2_IMAGE_ENDPOINT", endpoint);
        for (var kind : ImageKind.values()) {
            String prefix = "R2_" + kind.name() + "_IMAGE_";
            config.withProperty(prefix + "BUCKET", "phase03-" + kind.name().toLowerCase(java.util.Locale.ROOT));
            config.withProperty(prefix + "ACCESS_KEY_ID", "S3RVER");
            config.withProperty(prefix + "SECRET_ACCESS_KEY", "S3RVER");
        }
        var storage = new R2ImageStorage(config);
        try {
            byte[] bytes = {8, 6, 5};
            for (var kind : ImageKind.values()) {
                String key = kind.prefix() + UUID.randomUUID() + ".jpg";
                try {
                    storage.put(kind, key, bytes);
                    assertArrayEquals(bytes, storage.read(kind, key));
                    assertTrue(storage.list(kind, null).objects().stream().anyMatch(object -> object.key().equals(key)));
                } finally {
                    storage.delete(kind, key);
                }
                assertFalse(storage.list(kind, null).objects().stream().anyMatch(object -> object.key().equals(key)));
                assertThrows(com.back.coffeeprod.global.exception.CustomException.class, () -> storage.read(kind, key));
            }
        } finally {
            storage.close();
        }
    }
}
