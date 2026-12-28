package com.bigcart.server.member.mapper;

import com.bigcart.server.member.dto.MemberDto;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MemberMapper {

    MemberDto findByEmail(@Param("email") String email);

    MemberDto findById(@Param("id") long id);

    /** 회원 행을 잠그고 읽는다. 같은 회원의 프로필 사진 변경이 겹쳐도 옛 사진 파일이 남지 않게 한다. */
    MemberDto findByIdForUpdate(@Param("id") long id);

    /** 회원의 지금 토큰 버전. 회원이 없으면 null. */
    Integer findTokenVersion(@Param("userId") long userId);

    boolean existsByEmail(@Param("email") String email);

    boolean existsByNickname(@Param("nickname") String nickname);

    /** 이름과 휴대폰 번호(숫자만)가 같은 회원 중 가장 최근에 가입한 회원. 없으면 null. */
    MemberDto findLatestByNameAndPhone(@Param("name") String name, @Param("phoneDigits") String phoneDigits);

    /** 가입. 생성된 id 는 member.id 에 채워진다. */
    void insert(MemberDto member);

    /** 비밀번호를 바꾸고 토큰 버전을 1 올린다. 그 전에 발급한 로그인 토큰은 더는 받지 않는다. */
    void updatePasswordHash(@Param("userId") long userId, @Param("passwordHash") String passwordHash);

    void updateNickname(@Param("userId") long userId, @Param("nickname") String nickname);

    /** profileImageUrl 이 null 이면 사진을 없앤다. */
    void updateProfileImageUrl(@Param("userId") long userId, @Param("profileImageUrl") String profileImageUrl);

    void updateFcmToken(@Param("userId") long userId, @Param("fcmToken") String fcmToken);

    /** 저장된 토큰이 이 토큰일 때만 비운다. 다른 기기에서 등록한 토큰은 그대로 둔다. */
    void clearFcmTokenIfSame(@Param("userId") long userId, @Param("fcmToken") String fcmToken);

    /** 이 토큰을 가진 다른 회원의 토큰을 비운다. 한 폰에는 한 계정의 알림만 가게 한다. */
    void clearFcmTokenOfOthers(@Param("userId") long userId, @Param("fcmToken") String fcmToken);
}
