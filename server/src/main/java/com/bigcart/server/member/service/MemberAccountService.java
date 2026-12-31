package com.bigcart.server.member.service;

import com.bigcart.server.member.dto.MemberDto;

/**
 * 가입·로그인·탈퇴·관리자 계정이 회원 행을 읽고 쓸 때 쓰는 창구.
 * 다른 기능은 {@code MemberMapper} 대신 이 인터페이스를 부른다. 트랜잭션은 부르는 쪽이 연다.
 */
public interface MemberAccountService {

    /** 이 이메일로 가입한 회원. 없거나 탈퇴했으면 null. */
    MemberDto findByEmail(String email);

    /** 탈퇴한 회원의 행도 준다(withdrawnAt 으로 가린다). */
    MemberDto findById(long id);

    /**
     * 회원 행을 잠그고 읽는다. 탈퇴 처리가 이 잠금으로 시작한다.
     * 탈퇴한 회원의 행도 준다(withdrawnAt 으로 가린다).
     */
    MemberDto findByIdForUpdate(long id);

    boolean existsByEmail(String email);

    boolean existsByNickname(String nickname);

    /** 이름과 휴대폰 번호(숫자만)가 같은 회원 중 가장 최근에 가입한 회원. 탈퇴한 회원은 찾지 않는다. 없으면 null. */
    MemberDto findLatestByNameAndPhone(String name, String phoneDigits);

    /** 가입. 생성된 id 는 member.id 에 채워진다. */
    void insert(MemberDto member);

    /**
     * 비밀번호를 바꾸고 토큰 버전을 1 올린다.
     *
     * @return 바꾼 행 수. 0 이면 없는 회원이거나 탈퇴했다
     */
    int updatePasswordHash(long userId, String passwordHash);

    void updateFcmToken(long userId, String fcmToken);

    /** 저장된 토큰이 이 토큰일 때만 비운다. */
    void clearFcmTokenIfSame(long userId, String fcmToken);

    /**
     * 탈퇴: 개인정보를 비우고 토큰 버전을 1 올리고 탈퇴 시각을 남긴다.
     *
     * @return 바꾼 행 수. 0 이면 없는 회원이거나 이미 탈퇴했다
     */
    int withdraw(long userId, String email, String name, String phone, String passwordHash);
}
