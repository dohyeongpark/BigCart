package com.bigcart.server.auth.service;

import com.bigcart.server.auth.dto.FindEmailRequestDto;
import com.bigcart.server.auth.dto.FindEmailResponseDto;
import com.bigcart.server.auth.dto.LoginRequestDto;
import com.bigcart.server.auth.dto.LoginResponseDto;
import com.bigcart.server.auth.dto.LogoutRequestDto;
import com.bigcart.server.auth.dto.PasswordResetCodeRequestDto;
import com.bigcart.server.auth.dto.PasswordResetCodeResponseDto;
import com.bigcart.server.auth.dto.PasswordResetRequestDto;
import com.bigcart.server.auth.dto.PasswordResetVerifyRequestDto;
import com.bigcart.server.auth.dto.PasswordResetVerifyResponseDto;
import com.bigcart.server.auth.dto.SignupRequestDto;

public interface AuthService {

    void signup(SignupRequestDto request);

    boolean isEmailAvailable(String email);

    /** 앞뒤 공백을 뺀 2~20자가 아니면 INVALID_INPUT, 비속어가 있으면 NICKNAME_NOT_ALLOWED. */
    boolean isNicknameAvailable(String nickname);

    /** 같은 회원에게 같은 접속 주소(clientIp)에서 10분에 5번 넘게 시도하면 TOO_MANY_REQUESTS. */
    LoginResponseDto login(LoginRequestDto request, String clientIp);

    /**
     * 저장된 FCM 토큰이 요청의 fcmToken 과 같을 때만 지운다. fcmToken 이 비면(토큰이 없는 기기) 아무것도 지우지 않는다.
     * 요청 자체가 없으면(본문을 보내지 않는 옛 앱) 저장된 토큰을 그냥 지운다.
     */
    void logout(long userId, LogoutRequestDto request);

    /** 같은 접속 주소(clientIp)에서 10분에 5번 넘게 찾으면 찾았든 못 찾았든 TOO_MANY_REQUESTS. */
    FindEmailResponseDto findEmail(FindEmailRequestDto request, String clientIp);

    PasswordResetCodeResponseDto sendPasswordResetCode(PasswordResetCodeRequestDto request);

    PasswordResetVerifyResponseDto verifyPasswordResetCode(PasswordResetVerifyRequestDto request);

    void resetPassword(PasswordResetRequestDto request);
}
