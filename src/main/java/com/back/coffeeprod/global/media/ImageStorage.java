package com.back.coffeeprod.global.media;

import java.time.Instant;
import java.util.List;

public interface ImageStorage {
    record StoredObject(String key, Instant lastModified) {
    }

    record ObjectPage(List<StoredObject> objects, String nextToken) {
    }

    boolean enabled(ImageKind kind);
    String publicUrl(ImageKind kind, String key);
    void put(ImageKind kind, String key, byte[] jpeg);
    byte[] read(ImageKind kind, String key);
    void delete(ImageKind kind, String key);
    ObjectPage list(ImageKind kind, String continuationToken);
}
