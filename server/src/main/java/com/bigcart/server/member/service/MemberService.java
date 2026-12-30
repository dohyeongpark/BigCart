package com.bigcart.server.member.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.member.dto.MeResponseDto;
import com.bigcart.server.member.dto.MemberUpdateRequestDto;
import org.springframework.web.multipart.MultipartFile;

public interface MemberService {

    MeResponseDto getMe(AuthUser user);

    /** 이름과 휴대폰 번호를 바꾸고 바뀐 내 정보를 돌려준다. 형식 규칙은 가입과 같다. 이메일은 바꾸지 않는다. */
    MeResponseDto updateMe(AuthUser user, MemberUpdateRequestDto request);

    /** 닉네임을 바꾼다. 규칙은 Nickname 과 같고, 다른 회원이 쓰는 닉네임이면 NICKNAME_DUPLICATED. */
    void updateNickname(AuthUser user, String nickname);

    /**
     * 프로필 사진을 올리거나 바꾼다. 올라온 파일을 사진으로 읽어 긴 변 720px 이하의 JPEG 로 다시 만들어 저장한다.
     * 비었거나, 2MB 를 넘거나, JPG·PNG 로 읽히지 않으면 INVALID_INPUT. 옛 사진 파일은 커밋 뒤에 지운다.
     */
    MeResponseDto updateProfileImage(AuthUser user, MultipartFile image);

    /** 프로필 사진을 지운다. 사진이 없어도 성공이다. */
    void deleteProfileImage(AuthUser user);

    /** 이 기기의 FCM 토큰을 저장한다. 한 사람당 마지막 기기 하나만 받고, 같은 토큰을 가진 다른 회원의 토큰은 비운다. */
    void updateFcmToken(AuthUser user, String token);

    /**
     * 이 회원에게 저장된 FCM 토큰이 token 과 같을 때만 지운다. 그사이 새 토큰이 등록됐으면 그대로 둔다.
     * FCM 이 그 토큰은 더는 쓸 수 없다고 답했을 때 notification 이 부른다. 없는 회원이어도 조용히 끝난다.
     */
    void clearFcmTokenIfSame(long userId, String token);

    /**
     * 탈퇴하지 않은 회원인지 회원 행을 공유 잠금으로 읽어 확인한다. 탈퇴했거나 없으면 UNAUTHORIZED.
     * 주문·방 만들기·주문 수락처럼 "끝나지 않은 일"을 만드는 트랜잭션이 저장하기 직전에 부른다.
     * 로그인 확인을 통과한 요청이 탈퇴 처리와 겹쳤을 때, 탈퇴가 먼저면 여기서 막히고(탈퇴가 끝날 때까지 기다렸다가 본다)
     * 이 확인이 먼저면 탈퇴가 이 트랜잭션이 끝난 뒤 그 주문을 보고 막힌다. 부른 쪽의 트랜잭션에 합류해야 잠금이 커밋까지 간다.
     */
    void requireNotWithdrawn(long userId);
}
