package com.bigcart.server.auth.controller;

import com.bigcart.server.auth.dto.DuplicateCheckResponseDto;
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
import com.bigcart.server.auth.dto.WithdrawRequestDto;
import com.bigcart.server.auth.service.AuthService;
import com.bigcart.server.auth.service.WithdrawalService;
import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Auth", description = "회원가입·로그인·아이디 찾기·비밀번호 재설정·회원 탈퇴")
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final WithdrawalService withdrawalService;

    public AuthController(AuthService authService, WithdrawalService withdrawalService) {
        this.authService = authService;
        this.withdrawalService = withdrawalService;
    }

    @Operation(summary = "회원가입",
            description = "이미 가입된 이메일이면 409 EMAIL_DUPLICATED, 다른 회원이 쓰는 닉네임이면 409 NICKNAME_DUPLICATED, "
                    + "닉네임에 비속어가 있으면 400 NICKNAME_NOT_ALLOWED. "
                    + "닉네임에 보이지 않는 글자·줄바꿈 같은 쓸 수 없는 글자가 있으면 400 INVALID_INPUT.")
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public void signup(@Valid @RequestBody SignupRequestDto request) {
        authService.signup(request);
    }

    @Operation(summary = "이메일 중복 확인", description = "가입과 같은 형식 규칙을 본다. 이메일 형식이 아니거나 100자를 넘으면 400 INVALID_INPUT.")
    @GetMapping("/email-check")
    public DuplicateCheckResponseDto checkEmail(@RequestParam @NotBlank @Email @Size(max = 100) String email) {
        return new DuplicateCheckResponseDto(authService.isEmailAvailable(email));
    }

    @Operation(summary = "닉네임 확인(글자 수·비속어·중복)",
            description = "가입이나 변경 전에 부른다. 앞뒤 공백을 뺀 2~20자가 아니거나 쓸 수 없는 글자(보이지 않는 글자·제어 문자·줄바꿈·"
                    + "글자 방향을 바꾸는 문자)가 있거나 보이는 글자가 없으면 400 INVALID_INPUT, "
                    + "비속어가 있으면 400 NICKNAME_NOT_ALLOWED, 이미 쓰는 닉네임이면 available 이 false.")
    @GetMapping("/nickname-check")
    public DuplicateCheckResponseDto checkNickname(@RequestParam String nickname) {
        return new DuplicateCheckResponseDto(authService.isNicknameAvailable(nickname));
    }

    @Operation(summary = "로그인",
            description = "JWT 와 role 을 준다. 틀리면 401 INVALID_CREDENTIALS. "
                    + "같은 회원에게 같은 접속 주소에서 10분에 5번 넘게 시도하면 429 TOO_MANY_REQUESTS(성공하면 횟수를 지운다).")
    @PostMapping("/login")
    public LoginResponseDto login(@Valid @RequestBody LoginRequestDto request, HttpServletRequest httpRequest) {
        return authService.login(request, httpRequest.getRemoteAddr());
    }

    @Operation(summary = "로그아웃",
            description = "서버에 저장된 FCM 토큰이 본문의 fcmToken 과 같을 때만 지운다(다른 기기의 푸시는 그대로). "
                    + "본문은 있는데 fcmToken 이 없으면(푸시 토큰이 없는 기기) 아무것도 지우지 않는다. "
                    + "본문을 아예 보내지 않으면(옛 앱) 저장된 토큰을 그냥 지운다. 앱은 저장한 JWT 를 지운다.")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@LoginUser AuthUser user, @Valid @RequestBody(required = false) LogoutRequestDto request) {
        authService.logout(user.id(), request);
    }

    @Operation(summary = "아이디 찾기",
            description = "이름과 휴대폰 번호로 가린 이메일과 가입일을 준다. 없으면 404 MEMBER_NOT_FOUND. "
                    + "같은 접속 주소에서 10분에 5번 넘게 찾으면(찾았든 못 찾았든) 429 TOO_MANY_REQUESTS.")
    @PostMapping("/find-email")
    public FindEmailResponseDto findEmail(@Valid @RequestBody FindEmailRequestDto request, HttpServletRequest httpRequest) {
        return authService.findEmail(request, httpRequest.getRemoteAddr());
    }

    @Operation(summary = "비밀번호 재설정 인증번호 받기",
            description = "이메일과 이름이 맞으면 6자리 인증번호(3분)를 메일로 보낸다. 맞지 않으면 404 MEMBER_NOT_FOUND.")
    @PostMapping("/password-reset/code")
    public PasswordResetCodeResponseDto sendPasswordResetCode(@Valid @RequestBody PasswordResetCodeRequestDto request) {
        return authService.sendPasswordResetCode(request);
    }

    @Operation(summary = "비밀번호 재설정 인증번호 확인",
            description = "맞으면 재설정 토큰(10분, 1회)을 준다. 틀리면 400 INVALID_VERIFICATION_CODE, "
                    + "시간이 지났거나 5번 틀렸으면 400 VERIFICATION_CODE_EXPIRED.")
    @PostMapping("/password-reset/verify")
    public PasswordResetVerifyResponseDto verifyPasswordResetCode(
            @Valid @RequestBody PasswordResetVerifyRequestDto request) {
        return authService.verifyPasswordResetCode(request);
    }

    @Operation(summary = "새 비밀번호로 변경", description = "재설정 토큰이 없거나 만료됐으면 400 VERIFICATION_CODE_EXPIRED.")
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@Valid @RequestBody PasswordResetRequestDto request) {
        authService.resetPassword(request);
    }

    @Operation(summary = "회원 탈퇴",
            description = "로그인한 고객·쇼퍼가 비밀번호를 다시 넣어 탈퇴한다. 비밀번호가 틀리면 400 INVALID_PASSWORD, "
                    + "같은 접속 주소에서 10분에 5번 넘게 틀리면 429 TOO_MANY_REQUESTS(로그인 시도와 함께 센다). "
                    + "끝나지 않은 주문(고객의 주문, 쇼퍼가 맡은 주문)이나 방장으로 모집 중인 소분 방이 있으면 409 WITHDRAWAL_BLOCKED. "
                    + "탈퇴하면 로그인 토큰을 더는 쓸 수 없고 같은 이메일로 다시 가입할 수 있다. 관리자 계정은 403 FORBIDDEN.")
    @PostMapping("/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@LoginUser AuthUser user, @Valid @RequestBody WithdrawRequestDto request,
                         HttpServletRequest httpRequest) {
        withdrawalService.withdraw(user, request, httpRequest.getRemoteAddr());
    }
}
