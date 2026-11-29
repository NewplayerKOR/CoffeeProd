package com.back.coffeeprod.domain.member.service;

import com.back.coffeeprod.domain.member.entity.Member;
import com.back.coffeeprod.domain.member.repository.MemberRepository;
import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.Locale;

public final class MemberRegistration {
    private MemberRegistration() {
    }

    public static Member save(MemberRepository members, Member member) {
        try {
            return members.saveAndFlush(member);
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation && violation.getConstraintName() != null) {
                String name = violation.getConstraintName().toLowerCase(Locale.ROOT);
                if (name.contains("uk_member_email") || name.contains("ux_member_email_normalized")) {
                    throw new CustomException(ErrorCode.DUPLICATE_EMAIL);
                }
                if (name.contains("uk_member_nickname")) {
                    throw new CustomException(ErrorCode.DUPLICATE_NICKNAME);
                }
            }
            throw e;
        }
    }
}
