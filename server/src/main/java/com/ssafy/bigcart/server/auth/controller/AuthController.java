package com.ssafy.bigcart.server.auth.controller;

import com.ssafy.bigcart.server.auth.dto.EmailCheckResponseDto;
import com.ssafy.bigcart.server.auth.dto.LoginRequestDto;
import com.ssafy.bigcart.server.auth.dto.LoginResponseDto;
import com.ssafy.bigcart.server.auth.dto.SignupRequestDto;
import com.ssafy.bigcart.server.auth.service.AuthService;
import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "회원가입·로그인 (F02~F05)")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @Operation(summary = "회원가입 (F02)", description = "이미 가입된 이메일이면 409 EMAIL_DUPLICATED.")
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public void signup(@Valid @RequestBody SignupRequestDto request) {
        authService.signup(request);
    }

    @Operation(summary = "이메일 중복 확인 (F03)")
    @GetMapping("/email-check")
    public EmailCheckResponseDto checkEmail(@RequestParam String email) {
        return new EmailCheckResponseDto(authService.isEmailAvailable(email));
    }

    @Operation(summary = "로그인 (F04)", description = "JWT 와 role 을 준다. 틀리면 401 INVALID_CREDENTIALS.")
    @PostMapping("/login")
    public LoginResponseDto login(@Valid @RequestBody LoginRequestDto request) {
        return authService.login(request);
    }

    @Operation(summary = "로그아웃 (F05)", description = "서버에 저장된 FCM 토큰을 지운다. 앱은 저장한 JWT 를 지운다.")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@LoginUser AuthUser user) {
        authService.logout(user.id());
    }
}
