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
import com.bigcart.server.global.auth.JwtProvider;
import com.bigcart.server.global.auth.LoginAttemptLimiter;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.member.domain.MemberName;
import com.bigcart.server.member.domain.Nickname;
import com.bigcart.server.member.dto.MemberDto;
import com.bigcart.server.member.service.MemberAccountService;
import com.bigcart.server.membership.service.MembershipService;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthServiceImpl implements AuthService {

    private final MemberAccountService memberAccountService;
    private final MembershipService membershipService;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;
    private final LoginAttemptLimiter loginAttemptLimiter;
    private final FindEmailAttemptLimiter findEmailAttemptLimiter;
    private final PasswordResetStore passwordResetStore;
    private final VerificationCodeSender verificationCodeSender;

    public AuthServiceImpl(MemberAccountService memberAccountService, MembershipService membershipService,
                           PasswordEncoder passwordEncoder, JwtProvider jwtProvider,
                           LoginAttemptLimiter loginAttemptLimiter, FindEmailAttemptLimiter findEmailAttemptLimiter,
                           PasswordResetStore passwordResetStore, VerificationCodeSender verificationCodeSender) {
        this.memberAccountService = memberAccountService;
        this.membershipService = membershipService;
        this.passwordEncoder = passwordEncoder;
        this.jwtProvider = jwtProvider;
        this.loginAttemptLimiter = loginAttemptLimiter;
        this.findEmailAttemptLimiter = findEmailAttemptLimiter;
        this.passwordResetStore = passwordResetStore;
        this.verificationCodeSender = verificationCodeSender;
    }

    @Override
    @Transactional
    public void signup(SignupRequestDto request) {
        Role role = request.role() == null ? Role.CUSTOMER : request.role();
        // 관리자 계정은 앱으로 만들 수 없다.
        if (role == Role.ADMIN) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "고객 또는 쇼퍼로만 가입할 수 있어요.");
        }
        String email = normalize(request.email());
        String name = MemberName.parse(request.name());
        String nickname = Nickname.parseOptional(request.nickname());
        if (memberAccountService.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }
        if (nickname != null && memberAccountService.existsByNickname(nickname)) {
            throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
        }
        MemberDto member = new MemberDto();
        member.setEmail(email);
        member.setPasswordHash(encodePassword(request.password()));
        member.setName(name);
        member.setNickname(nickname);
        member.setPhone(request.phone().trim());
        member.setRole(role.name());
        try {
            memberAccountService.insert(member);
        } catch (DuplicateKeyException e) {
            // 중복 확인과 저장 사이에 같은 이메일이나 닉네임으로 먼저 가입한 경우. 걸린 UNIQUE 키로 나눈다.
            throw new BusinessException(
                    isNicknameKeyViolation(e) ? ErrorCode.NICKNAME_DUPLICATED : ErrorCode.EMAIL_DUPLICATED);
        }
    }

    @Override
    public boolean isEmailAvailable(String email) {
        return !memberAccountService.existsByEmail(normalize(email));
    }

    @Override
    public boolean isNicknameAvailable(String nickname) {
        return !memberAccountService.existsByNickname(Nickname.parse(nickname));
    }

    @Override
    public LoginResponseDto login(LoginRequestDto request, String clientIp) {
        MemberDto member = memberAccountService.findByEmail(normalize(request.email()));
        // 이메일이 없는 경우와 비밀번호가 틀린 경우를 구분하지 않는다(가입 여부 노출 방지).
        // 관리자 계정은 관리자 웹으로만 로그인한다. 앱 로그인에서는 없는 계정과 같게 답한다.
        if (member == null || isAdmin(member)) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        // 비밀번호를 확인하기 전에 시도를 센다. 같은 주소에서 10분에 5번을 넘기면 TOO_MANY_REQUESTS.
        loginAttemptLimiter.acquire(member.getId(), clientIp);
        if (!passwordEncoder.matches(request.password(), member.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        loginAttemptLimiter.reset(member.getId(), clientIp);
        Role role = Role.valueOf(member.getRole());
        boolean approved = role != Role.SHOPPER || membershipService.isApproved(member.getId());
        String token = jwtProvider.issue(member.getId(), role, member.getTokenVersion());
        return new LoginResponseDto(token, role, approved);
    }

    @Override
    public void logout(long userId, LogoutRequestDto request) {
        // 로그인 토큰은 앱이 지운다. 서버는 이 기기로 가던 푸시만 끊는다.
        if (request == null) {
            // 본문을 보내지 않는 옛 앱. 어느 기기인지 몰라 전처럼 비운다.
            memberAccountService.updateFcmToken(userId, null);
            return;
        }
        String fcmToken = request.fcmToken();
        if (fcmToken == null || fcmToken.isBlank()) {
            // 이 기기는 푸시 토큰을 받은 적이 없다(FCM 을 못 쓰는 기기). 저장된 토큰은 다른 기기의 것이라 그대로 둔다.
            return;
        }
        // 다른 기기에서 다시 로그인해 토큰이 바뀌었으면 그 기기의 푸시는 건드리지 않는다.
        memberAccountService.clearFcmTokenIfSame(userId, fcmToken.trim());
    }

    @Override
    public FindEmailResponseDto findEmail(FindEmailRequestDto request, String clientIp) {
        // 찾기 전에 센다. 이름·전화번호를 바꿔 가며 가입 여부와 가린 이메일을 알아내는 것을 막는다.
        findEmailAttemptLimiter.acquire(clientIp);
        String phoneDigits = request.phone().replaceAll("[^0-9]", "");
        MemberDto member = memberAccountService.findLatestByNameAndPhone(request.name().trim(), phoneDigits);
        if (member == null || isAdmin(member)) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        return new FindEmailResponseDto(maskEmail(member.getEmail()), member.getCreatedAt().toLocalDate());
    }

    @Override
    public PasswordResetCodeResponseDto sendPasswordResetCode(PasswordResetCodeRequestDto request) {
        MemberDto member = memberAccountService.findByEmail(normalize(request.email()));
        // 관리자 계정은 이름이 "관리자"로 고정이라 이메일만 알면 맞힐 수 있다. 인증번호를 보내지 않고 없는 계정과 같게 답한다.
        if (member == null || isAdmin(member) || !member.getName().equals(request.name().trim())) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        // 횟수는 회원 id 로 세고 메일은 가입할 때 저장한 주소로 보낸다. 요청에 온 글자를 쓰면 DB 가 같은 이메일로 보는
        // 다른 표기(admin, ádmin)마다 횟수가 따로 세지고, 인증번호가 그 표기의 주소로 나간다.
        String code = passwordResetStore.issueCode(member.getId());
        try {
            verificationCodeSender.send(member.getEmail(), code);
        } catch (RuntimeException e) {
            passwordResetStore.cancelIssue(member.getId());
            throw e;
        }
        return new PasswordResetCodeResponseDto((int) PasswordResetStore.CODE_TTL.toSeconds());
    }

    @Override
    public PasswordResetVerifyResponseDto verifyPasswordResetCode(PasswordResetVerifyRequestDto request) {
        MemberDto member = memberAccountService.findByEmail(normalize(request.email()));
        if (member == null || isAdmin(member)) {
            // 인증번호를 받은 적이 없는 이메일과 같은 응답
            throw new BusinessException(ErrorCode.VERIFICATION_CODE_EXPIRED);
        }
        String resetToken = passwordResetStore.verify(member.getId(), request.code().trim());
        return new PasswordResetVerifyResponseDto(resetToken);
    }

    @Override
    public void resetPassword(PasswordResetRequestDto request) {
        String passwordHash = encodePassword(request.newPassword());
        long memberId = passwordResetStore.consumeResetToken(request.resetToken());
        // 토큰 버전도 같이 올라가서, 전에 발급한 로그인 토큰은 모든 기기에서 더는 쓸 수 없다(SCRUM-78).
        if (memberAccountService.updatePasswordHash(memberId, passwordHash) == 0) {
            // 재설정 토큰을 받은 뒤에 탈퇴한 회원. 없는 계정이므로 토큰이 없을 때와 같은 응답을 준다.
            throw new BusinessException(ErrorCode.VERIFICATION_CODE_EXPIRED);
        }
    }

    /** BCrypt 는 72바이트까지만 받는다. 한글은 3바이트라 24자까지다. */
    private String encodePassword(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "비밀번호가 너무 길어요. 한글은 24자, 영문은 64자까지 쓸 수 있어요.");
        }
        return passwordEncoder.encode(password);
    }

    /**
     * MySQL 중복 오류 문구는 "Duplicate entry '값' for key 'users.uk_users_nickname'" 처럼 걸린 키 이름으로 끝난다.
     * 값에 키 이름이 들어 있어도 헷갈리지 않게 끝부분만 본다.
     */
    private static boolean isNicknameKeyViolation(DuplicateKeyException e) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.endsWith("uk_users_nickname'");
    }

    /** 관리자 계정은 회원용 로그인·아이디 찾기·비밀번호 재설정에서 없는 계정으로 다룬다. */
    private static boolean isAdmin(MemberDto member) {
        return Role.ADMIN.name().equals(member.getRole());
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    /** 이메일 앞부분을 두 글자만 남기고 가린다(두 글자 이하면 한 글자). 예: bigcart@gmail.com → bi***@gmail.com */
    private static String maskEmail(String email) {
        int at = email.indexOf('@');
        int visible = at <= 2 ? 1 : 2;
        return email.substring(0, visible) + "***" + email.substring(at);
    }
}
