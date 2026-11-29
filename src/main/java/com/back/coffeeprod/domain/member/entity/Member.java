package com.back.coffeeprod.domain.member.entity;

import com.back.coffeeprod.domain.address.entity.Address;
import com.back.coffeeprod.global.common.entity.BaseTimeEntity;
import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Table(name = "member")
@org.hibernate.annotations.DynamicUpdate
public class Member extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "member_id")
    private Long id;

    @Column(unique = true, nullable = false, length = 100)
    private String email;

    @Column
    private String password;

    @Column(nullable = false)
    private long tokenVersion = 0;

    public void resetPassword(String encodedPassword) {
        this.password = encodedPassword;
        this.tokenVersion++;
    }

    @Column(length = 120)
    private String profileImageKey;

    public void setProfileImageKey(String key) {
        this.profileImageKey = key;
    }

    @Column(nullable = false, length = 50)
    private String name;

    @Column(unique = true, nullable = false, length = 50)
    private String nickname;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Grade grade;

    private int mileage = 0;

    @Column(nullable = false)
    private int mileageRecoveryDue = 0;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MemberStatus status;

    @OneToMany(mappedBy = "member", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Address> addresses = new ArrayList<>();

    @Builder
    public Member(String email, String password, String name, String nickname, Role role) {
        this.email = email;
        this.password = password;
        this.name = name;
        this.nickname = nickname;
        this.role = role != null ? role : Role.USER; // role이 null이면 USER로 설정
        this.grade = Grade.BRONZE; // 기본 등급은 BRONZE
        this.status = MemberStatus.ACTIVE; // 기본 상태는 ACTIVE
        this.mileage = 0; // 기본 마일리지는 0
    }

    // 내 정보 수정 (닉네임)
    public void updateNickname(String nickname) {
        this.nickname = nickname;
    }

    public void updateStatus(MemberStatus status) {
        this.status = status;
    }

    // 비밀번호 변경
    public void updatePassword(String newPassword) {
        this.password = newPassword;
    }

    /**
     * 회원 탈퇴 (Soft Delete + 개인정보 익명화)
     * <p>
     * 1. status -> WITHDRAWN 변경
     * 2. 개인식별 정보 (email, name, nickname) 익명화
     * <p>
     * - UNIQUE 제약으로 그대로 두면 email/nickname 재활용 불가
     * - 개인정보보호법상 탈퇴 회원 개인정보 파기 의무
     * - 주문/결제 이력은 FK로 참조되므로 레코드 자체는 보존
     */
    public void withdraw() {
        this.status = MemberStatus.WITHDRAWN;

        this.email = "withdrawn_" + this.id + "_" + System.currentTimeMillis() + "@deleted.com";
        this.name = "알 수 없음";
        this.nickname = "탈퇴한 회원_" + this.id;
    }

    // 마일리지 적립 / 복구
    public void addMileage(int amount) {
        if (amount < 0) throw new CustomException(ErrorCode.INVALID_MILEAGE);
        settleMileage(amount, 0);
    }

    public void settleMileage(int restored, int reclaimed) {
        if (restored < 0 || reclaimed < 0) throw new CustomException(ErrorCode.INVALID_MILEAGE);
        long net = (long) mileage + restored - mileageRecoveryDue - reclaimed;
        long balance = Math.max(net, 0);
        long due = Math.max(-net, 0);
        if (balance > Integer.MAX_VALUE || due > Integer.MAX_VALUE)
            throw new CustomException(ErrorCode.INVALID_MILEAGE);
        mileage = (int) balance;
        mileageRecoveryDue = (int) due;
    }

    // 마일리지 차감
    public void useMileage(int amount) {
        if (amount < 0 || this.mileage < amount) {
            throw new CustomException(ErrorCode.INVALID_MILEAGE);
        }

        this.mileage -= amount;
    }


    // --------- 관리자 영역 ---------

    // 관리자 - 등급 변경
    public void updateGrade(Grade grade) {
        this.grade = grade;
    }
    // 관리자 - 상태 변경 = 기존 updateStatus() 공용 사용
}
