package com.ssafy.bigcart.server.auth.service;

import com.ssafy.bigcart.server.auth.dto.LoginRequestDto;
import com.ssafy.bigcart.server.auth.dto.LoginResponseDto;
import com.ssafy.bigcart.server.auth.dto.SignupRequestDto;

public interface AuthService {

    void signup(SignupRequestDto request);

    boolean isEmailAvailable(String email);

    LoginResponseDto login(LoginRequestDto request);

    void logout(long userId);
}
