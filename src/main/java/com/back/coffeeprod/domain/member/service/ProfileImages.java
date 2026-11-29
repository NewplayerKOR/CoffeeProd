package com.back.coffeeprod.domain.member.service;

import com.back.coffeeprod.domain.member.entity.Member;
import com.back.coffeeprod.domain.member.entity.MemberStatus;
import com.back.coffeeprod.domain.member.repository.MemberRepository;
import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import com.back.coffeeprod.global.media.ImageKind;
import com.back.coffeeprod.global.media.ImageObjects;
import com.back.coffeeprod.global.media.ImageTransformer;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Objects;

@Service
public class ProfileImages {
    private final MemberRepository members;
    private final EntityManager entityManager;
    private final ImageObjects objects;
    private final ImageTransformer transformer;
    private final TransactionTemplate transactions;

    public ProfileImages(MemberRepository members, ImageObjects objects, ImageTransformer transformer,
                         PlatformTransactionManager manager, EntityManager entityManager) {
        this.members = members;
        this.entityManager = entityManager;
        this.objects = objects;
        this.transformer = transformer;
        this.transactions = new TransactionTemplate(manager);
    }

    public byte[] read(long memberId) {
        String key = currentKey(memberId);
        byte[] jpeg;
        try {
            jpeg = objects.read(ImageKind.PROFILE, key);
        } catch (CustomException failure) {
            requireCurrentKey(memberId, key);
            throw failure;
        }
        requireCurrentKey(memberId, key);
        return jpeg;
    }

    public void replace(long memberId, MultipartFile file) {
        byte[] jpeg = transformer.toJpeg(file, ImageKind.PROFILE);
        String key = objects.stage(ImageKind.PROFILE, List.of(jpeg)).getFirst();
        transactions.executeWithoutResult(status -> {
            Member member = lockActive(memberId);
            objects.publish(key);
            objects.retire(member.getProfileImageKey());
            member.setProfileImageKey(key);
        });
    }

    public void delete(long memberId) {
        transactions.executeWithoutResult(status -> removeForWithdrawal(lockActive(memberId)));
    }

    public void removeForWithdrawal(Member member) {
        objects.retire(member.getProfileImageKey());
        member.setProfileImageKey(null);
    }

    private void requireCurrentKey(long memberId, String expected) {
        if (!Objects.equals(expected, currentKey(memberId))) {
            throw notFound();
        }
    }

    private String currentKey(long memberId) {
        return members.findActiveProfileImageKey(memberId).orElseThrow(this::notFound);
    }

    public Member lockActive(long memberId) {
        var member = members.findLockedById(memberId).orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));
        entityManager.refresh(member);
        if (member.getStatus() == MemberStatus.WITHDRAWN) {
            throw new CustomException(ErrorCode.WITHDRAW_MEMBER);
        }
        if (member.getStatus() == MemberStatus.SUSPENDED) {
            throw new CustomException(ErrorCode.SUSPENDED_MEMBER);
        }
        return member;
    }

    private CustomException notFound() {
        return new CustomException(ErrorCode.IMAGE_NOT_FOUND);
    }
}
