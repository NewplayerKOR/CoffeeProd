package com.back.coffeeprod.domain.member.service;

import java.util.Locale;

public final class MemberEmail {
    private MemberEmail() {
    }

    public static String normalize(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
