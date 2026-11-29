package com.back.coffeeprod.domain.member.service;

import com.back.coffeeprod.domain.member.repository.MemberRepository;
import com.back.coffeeprod.domain.oauth.AuthStore;
import com.back.coffeeprod.domain.oauth.EmailVerificationService;
import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.util.Map;

import static com.back.coffeeprod.domain.oauth.EmailVerificationService.Purpose.LOCAL_SIGNUP_EMAIL;

@Service
@RequiredArgsConstructor
public class SignupEmailService {
    private static final int TRANSACTION_TTL_SECONDS = 600;
    private final AuthStore store;
    private final EmailVerificationService verification;
    private final MemberRepository members;

    public String send(String email, String existing, String ip) {
        try {
            String binding = verification.ownerBinding(LOCAL_SIGNUP_EMAIL, email);
            String id = existing == null ? AuthStore.random() : existing;
            String key = transactionKey(id);
            if (existing != null && !binding.equals(store.getValue(key))) {
                throw invalid();
            }
            verification.send(LOCAL_SIGNUP_EMAIL, email, id, ip);
            store.value(key, binding, TRANSACTION_TTL_SECONDS);
            return id;
        } catch (DataAccessException e) {
            throw new CustomException(ErrorCode.AUTH_PROVIDER_UNAVAILABLE);
        }
    }

    public Map<String, Object> verify(String email, String id, String code) {
        String grant;
        try {
            requireTransaction(email, id);
            grant = verification.verify(LOCAL_SIGNUP_EMAIL, email, id, code);
        } catch (DataAccessException e) {
            throw new CustomException(ErrorCode.AUTH_PROVIDER_UNAVAILABLE);
        }
        if (members.existsByNormalizedEmail(email)) {
            consume(email, id, grant);
            return Map.of("available", false);
        }
        return Map.of("available", true, "grant", grant);
    }

    public void consume(String email, String id, String grant) {
        try {
            requireTransaction(email, id);
            verification.consume(LOCAL_SIGNUP_EMAIL, email, id, grant);
        } catch (DataAccessException e) {
            throw new CustomException(ErrorCode.AUTH_PROVIDER_UNAVAILABLE);
        } catch (CustomException e) {
            if (e.getErrorCode() == ErrorCode.OAUTH_CONFIRMATION_REQUIRED) {
                throw invalid();
            }
            throw e;
        }
    }

    private void requireTransaction(String email, String id) {
        if (!verification.ownerBinding(LOCAL_SIGNUP_EMAIL, email).equals(store.getValue(transactionKey(id)))) {
            throw invalid();
        }
    }

    private String transactionKey(String id) {
        return "signup-email:transaction:" + id;
    }

    private CustomException invalid() {
        return new CustomException(ErrorCode.SIGNUP_EMAIL_INVALID);
    }
}
