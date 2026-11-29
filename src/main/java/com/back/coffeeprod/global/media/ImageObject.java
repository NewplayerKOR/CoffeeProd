package com.back.coffeeprod.global.media;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "image_object")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ImageObject {
    enum State { PREPARED, LIVE, RETIRED }

    @Id
    @Column(name = "object_key", length = 120)
    private String key;

    @Column(nullable = false, length = 16)
    @Enumerated(EnumType.STRING)
    private ImageKind kind;

    @Column(nullable = false, length = 16)
    @Enumerated(EnumType.STRING)
    private State state;

    @Column
    private Instant cleanupAt;

    ImageObject(String key, ImageKind kind, State state, Instant cleanupAt) {
        this.key = key;
        this.kind = kind;
        this.state = state;
        this.cleanupAt = cleanupAt;
    }

    void publish() {
        state = State.LIVE;
        cleanupAt = null;
    }

    void retire(Instant cleanupAt) {
        state = State.RETIRED;
        this.cleanupAt = cleanupAt;
    }
}
