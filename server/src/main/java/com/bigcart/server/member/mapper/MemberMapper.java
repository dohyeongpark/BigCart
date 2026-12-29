package com.bigcart.server.member.mapper;

import com.bigcart.server.member.dto.MemberDto;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MemberMapper {

    /** 이 이메일로 가입한 회원. 없거나 탈퇴했으면 null. */
    MemberDto findByEmail(@Param("email") String email);

    /** 탈퇴한 회원의 행도 준다(withdrawnAt 으로 가린다). */
    MemberDto findById(@Param("id") long id);

    /**
     * 회원 행을 잠그고 읽는다. 같은 회원의 프로필 사진 변경이 겹쳐도 옛 사진 파일이 남지 않게 한다.
     * 탈퇴 처리도 이 잠금으로 시작한다. 탈퇴한 회원의 행도 준다(withdrawnAt 으로 가린다).
     */
    MemberDto findByIdForUpdate(@Param("id") long id);

    /**
     * 탈퇴하지 않은 회원이면 그 id 를 공유 잠금(FOR SHARE)으로 읽는다. 없거나 탈퇴했으면 null.
     * 탈퇴 처리가 회원 행을 잠근 동안에는 기다렸다가 탈퇴한 뒤의 값을 본다.
     */
    Long lockActiveForShare(@Param("userId") long userId);

    /** 회원의 지금 토큰 버전. 회원이 없거나 탈퇴했으면 null. */
    Integer findTokenVersion(@Param("userId") long userId);

    boolean existsByEmail(@Param("email") String email);

    boolean existsByNickname(@Param("nickname") String nickname);

    /** 이름과 휴대폰 번호(숫자만)가 같은 회원 중 가장 최근에 가입한 회원. 탈퇴한 회원은 찾지 않는다. 없으면 null. */
    MemberDto findLatestByNameAndPhone(@Param("name") String name, @Param("phoneDigits") String phoneDigits);

    /** 가입. 생성된 id 는 member.id 에 채워진다. */
    void insert(MemberDto member);

    /**
     * 비밀번호를 바꾸고 토큰 버전을 1 올린다. 그 전에 발급한 로그인 토큰은 더는 받지 않는다.
     * 이 메서드와 아래 update 들은 탈퇴한 회원의 행을 바꾸지 않는다(탈퇴 처리와 겹친 요청이 비운 값을 다시 채우지 못하게).
     *
     * @return 바꾼 행 수. 0 이면 없는 회원이거나 탈퇴했다
     */
    int updatePasswordHash(@Param("userId") long userId, @Param("passwordHash") String passwordHash);

    void updateNickname(@Param("userId") long userId, @Param("nickname") String nickname);

    void updateNameAndPhone(@Param("userId") long userId, @Param("name") String name, @Param("phone") String phone);

    /** profileImageUrl 이 null 이면 사진을 없앤다. */
    void updateProfileImageUrl(@Param("userId") long userId, @Param("profileImageUrl") String profileImageUrl);

    void updateFcmToken(@Param("userId") long userId, @Param("fcmToken") String fcmToken);

    /** 저장된 토큰이 이 토큰일 때만 비운다. 다른 기기에서 등록한 토큰은 그대로 둔다. */
    void clearFcmTokenIfSame(@Param("userId") long userId, @Param("fcmToken") String fcmToken);

    /**
     * 이 토큰을 가진 다른 회원의 토큰을 비운다. 한 폰에는 한 계정의 알림만 가게 한다.
     * fcm_token 에 인덱스가 없어 users 를 모두 읽는다. READ_COMMITTED 트랜잭션에서만 부른다(이유는 MemberServiceImpl.updateFcmToken).
     */
    void clearFcmTokenOfOthers(@Param("userId") long userId, @Param("fcmToken") String fcmToken);

    /**
     * 탈퇴: 개인정보를 비우고(이메일·이름·비밀번호 해시는 받은 자리 값으로, 전화번호는 빈 문자열, 닉네임·프로필 사진·FCM 토큰은 NULL)
     * 토큰 버전을 1 올리고 탈퇴 시각을 남긴다. 이미 탈퇴한 행은 바꾸지 않는다.
     *
     * @return 바꾼 행 수. 0 이면 없는 회원이거나 이미 탈퇴했다
     */
    int withdraw(@Param("userId") long userId, @Param("email") String email, @Param("name") String name,
                 @Param("phone") String phone, @Param("passwordHash") String passwordHash);
}
