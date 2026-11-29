package com.back.coffeeprod.global.media;

import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class ImageObjects {
    private static final Duration PREPARE_TTL = Duration.ofMinutes(30);
    private static final Duration CLEANUP_RETRY = Duration.ofMinutes(5);
    private static final Duration RECONCILE_GRACE = Duration.ofHours(24);
    private static final Pattern GENERATED_FILENAME = Pattern.compile("[0-9a-f-]{36}\\.jpg");

    private final ImageStorage storage;
    private final ImageObjectRepository objects;
    private final TransactionTemplate transactions;

    public ImageObjects(ImageStorage storage, ImageObjectRepository objects, PlatformTransactionManager manager) {
        this.storage = storage;
        this.objects = objects;
        this.transactions = new TransactionTemplate(manager);
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public List<String> stage(ImageKind kind, List<byte[]> images) {
        if (images.isEmpty()) {
            return List.of();
        }
        if (!storage.enabled(kind)) {
            throw unavailable();
        }
        List<String> keys = images.stream().map(image -> kind.prefix() + UUID.randomUUID() + ".jpg").toList();
        Instant expires = Instant.now().plus(PREPARE_TTL);
        transactions.executeWithoutResult(status -> keys.forEach(key -> objects.save(
                new ImageObject(key, kind, ImageObject.State.PREPARED, expires))));
        // PUT 결과가 불명이어도 준비 기록은 만료 후 정리 작업에 남는다.
        for (int index = 0; index < images.size(); index++) {
            storage.put(kind, keys.get(index), images.get(index));
        }
        return keys;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void publish(String key) {
        var object = objects.lock(key).orElseThrow(this::unavailable);
        if (object.getState() != ImageObject.State.PREPARED || !object.getCleanupAt().isAfter(Instant.now())) {
            throw unavailable();
        }
        object.publish();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void retire(String key) {
        if (key != null) {
            objects.lock(key).ifPresent(object -> object.retire(Instant.now()));
        }
    }

    public byte[] read(ImageKind kind, String key) {
        return storage.read(kind, key);
    }

    void cleanup(ImageKind kind) {
        for (String key : objects.due(kind, Instant.now(), PageRequest.of(0, 20))) {
            Boolean claimed = transactions.execute(status -> {
                var object = objects.lock(key).orElse(null);
                Instant now = Instant.now();
                if (object == null || object.getState() == ImageObject.State.LIVE || object.getCleanupAt().isAfter(now)
                        || objects.isReferenced(key)) {
                    return false;
                }
                object.retire(now.plus(CLEANUP_RETRY));
                return true;
            });
            if (Boolean.TRUE.equals(claimed)) {
                try {
                    storage.delete(kind, key);
                    objects.deleteById(key);
                } catch (CustomException failure) {
                    // 다음 정리 주기에 재시도한다.
                }
            }
        }
    }

    String reconcile(ImageKind kind, String cursor) {
        var page = storage.list(kind, cursor);
        var cutoff = Instant.now().minus(RECONCILE_GRACE);
        for (var object : page.objects()) {
            String key = object.key();
            if (object.lastModified().isBefore(cutoff) && key.startsWith(kind.prefix())
                    && GENERATED_FILENAME.matcher(key.substring(kind.prefix().length())).matches()
                    && !objects.existsById(key)) {
                try {
                    objects.saveAndFlush(new ImageObject(key, kind, ImageObject.State.RETIRED, Instant.now()));
                } catch (DataIntegrityViolationException concurrentInsert) {
                    // 다른 작업자가 같은 키를 이미 기록했다.
                }
            }
        }
        return page.nextToken();
    }

    private CustomException unavailable() {
        return new CustomException(ErrorCode.IMAGE_STORAGE_UNAVAILABLE);
    }
}
