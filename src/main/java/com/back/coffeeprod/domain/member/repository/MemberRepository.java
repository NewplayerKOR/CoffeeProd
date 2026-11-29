package com.back.coffeeprod.domain.member.repository;

import com.back.coffeeprod.domain.member.entity.Member;
import com.back.coffeeprod.domain.member.entity.MemberStatus;
import io.lettuce.core.dynamic.annotation.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findLockedById(@org.springframework.data.repository.query.Param("id") Long id);


    @Query("select m.profileImageKey from Member m where m.id = :id and m.status = 'ACTIVE' and m.profileImageKey is not null")
    Optional<String> findActiveProfileImageKey(@org.springframework.data.repository.query.Param("id") long id);

    Optional<Member> findByEmail(String email);

    @Query("select m from Member m where lower(trim(m.email)) = :email")
    Optional<Member> findByNormalizedEmail(@org.springframework.data.repository.query.Param("email") String email);

    @Query("select (count(m) > 0) from Member m where lower(trim(m.email)) = :email")
    boolean existsByNormalizedEmail(@org.springframework.data.repository.query.Param("email") String email);

    // 전체 회원 대상
    boolean existsByEmail(String email);

    boolean existsByNickname(String nickname);

    // 특정 상태의 회원만 대상으로 중복 검증
    boolean existsByEmailAndStatus(String email, MemberStatus status);

    boolean existsByNicknameAndStatus(String nickname, MemberStatus status);

    // 관리자 - 전체 회원 목록 조회 (탈퇴 회원 포함 여부 선택)
    @Query("""
            SELECT m FROM Member m
            WHERE (:includedWithdrawn = true OR m.status != 'WITHDRAWN')
            ORDER BY m.createdAt DESC
            """)
    Page<Member> findAllForAdmin(
            @Param("includedWithdrawn") boolean includedWithdrawn,
            Pageable pageable);
}
