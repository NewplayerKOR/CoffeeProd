package com.back.coffeeprod.global.media;

import java.util.regex.Pattern;

public enum ImageKind {
    PROFILE, REVIEW;

    private static final Pattern FILENAME = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg");

    public boolean ownsKey(String key) {
        return key != null && key.startsWith(prefix()) && FILENAME.matcher(key.substring(prefix().length())).matches();
    }

    public String prefix() {
        return this == PROFILE ? "phase03/profile/" : "phase03/review/";
    }
}
