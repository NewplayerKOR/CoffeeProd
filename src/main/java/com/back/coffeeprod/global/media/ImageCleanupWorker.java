package com.back.coffeeprod.global.media;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;

@Slf4j
@Component
@RequiredArgsConstructor
class ImageCleanupWorker {
    private final ImageObjects objects;
    private final ImageStorage storage;
    private final EnumMap<ImageKind, String> cursors = new EnumMap<>(ImageKind.class);
    private final EnumMap<ImageKind, Instant> nextScan = new EnumMap<>(ImageKind.class);

    @Scheduled(scheduler = "imageCleanupTaskScheduler", fixedDelayString = "PT1M", initialDelayString = "PT1M")
    void run() {
        for (var kind : ImageKind.values()) {
            if (!storage.enabled(kind)) {
                continue;
            }
            try {
                objects.cleanup(kind);
                if (!Instant.now().isBefore(nextScan.getOrDefault(kind, Instant.EPOCH))) {
                    var cursor = objects.reconcile(kind, cursors.get(kind));
                    cursors.put(kind, cursor);
                    if (cursor == null) {
                        nextScan.put(kind, Instant.now().plus(Duration.ofHours(1)));
                    }
                }
            } catch (RuntimeException e) {
                log.warn("{} 사진 정리 작업 실패. 다음 주기에 재시도합니다.", kind);
            }
        }
    }
}
