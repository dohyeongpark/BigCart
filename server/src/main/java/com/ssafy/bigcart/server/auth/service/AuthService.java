package com.ssafy.bigcart.server.auth.service;

import com.ssafy.bigcart.server.auth.dto.FindEmailRequestDto;
import com.ssafy.bigcart.server.auth.dto.FindEmailResponseDto;
import com.ssafy.bigcart.server.auth.dto.LoginRequestDto;
import com.ssafy.bigcart.server.auth.dto.LoginResponseDto;
import com.ssafy.bigcart.server.auth.dto.PasswordResetCodeRequestDto;
import com.ssafy.bigcart.server.auth.dto.PasswordResetCodeResponseDto;
import com.ssafy.bigcart.server.auth.dto.PasswordResetRequestDto;
import com.ssafy.bigcart.server.auth.dto.PasswordResetVerifyRequestDto;
import com.ssafy.bigcart.server.auth.dto.PasswordResetVerifyResponseDto;
import com.ssafy.bigcart.server.auth.dto.SignupRequestDto;

public interface AuthService {

    void signup(SignupRequestDto request);

    boolean isEmailAvailable(String email);

    /** 앞뒤 공백을 뺀 2~20자가 아니면 INVALID_INPUT, 비속어가 있으면 NICKNAME_NOT_ALLOWED. */
    boolean isNicknameAvailable(String nickname);

    LoginResponseDto login(LoginRequestDto request);

    void logout(long userId);

    FindEmailResponseDto findEmail(FindEmailRequestDto request);

    PasswordResetCodeResponseDto sendPasswordResetCode(PasswordResetCodeRequestDto request);

    PasswordResetVerifyResponseDto verifyPasswordResetCode(PasswordResetVerifyRequestDto request);

    void resetPassword(PasswordResetRequestDto request);
}
