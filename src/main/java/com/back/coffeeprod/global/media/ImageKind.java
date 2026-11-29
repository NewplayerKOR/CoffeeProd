package com.back.coffeeprod.global.media;

public enum ImageKind {
    PROFILE, REVIEW;

    public String prefix() {
        return this == PROFILE ? "phase03/profile/" : "phase03/review/";
    }
}
