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
import com.ssafy.bigcart.server.global.auth.JwtProvider;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.member.domain.Nickname;
import com.ssafy.bigcart.server.member.dto.MemberDto;
import com.ssafy.bigcart.server.member.mapper.MemberMapper;
import com.ssafy.bigcart.server.membership.service.MembershipService;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthServiceImpl implements AuthService {

    private final MemberMapper memberMapper;
    private final MembershipService membershipService;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;
    private final PasswordResetStore passwordResetStore;
    private final VerificationCodeSender verificationCodeSender;

    public AuthServiceImpl(MemberMapper memberMapper, MembershipService membershipService,
                           PasswordEncoder passwordEncoder, JwtProvider jwtProvider,
                           PasswordResetStore passwordResetStore, VerificationCodeSender verificationCodeSender) {
        this.memberMapper = memberMapper;
        this.membershipService = membershipService;
        this.passwordEncoder = passwordEncoder;
        this.jwtProvider = jwtProvider;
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
        String nickname = Nickname.parseOptional(request.nickname());
        if (memberMapper.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }
        if (nickname != null && memberMapper.existsByNickname(nickname)) {
            throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
        }
        MemberDto member = new MemberDto();
        member.setEmail(email);
        member.setPasswordHash(encodePassword(request.password()));
        member.setName(request.name().trim());
        member.setNickname(nickname);
        member.setPhone(request.phone().trim());
        member.setRole(role.name());
        try {
            memberMapper.insert(member);
        } catch (DuplicateKeyException e) {
            // 중복 확인과 저장 사이에 같은 이메일이나 닉네임으로 먼저 가입한 경우. 걸린 UNIQUE 키로 나눈다.
            throw new BusinessException(
                    isNicknameKeyViolation(e) ? ErrorCode.NICKNAME_DUPLICATED : ErrorCode.EMAIL_DUPLICATED);
        }
    }

    @Override
    public boolean isEmailAvailable(String email) {
        return !memberMapper.existsByEmail(normalize(email));
    }

    @Override
    public boolean isNicknameAvailable(String nickname) {
        return !memberMapper.existsByNickname(Nickname.parse(nickname));
    }

    @Override
    public LoginResponseDto login(LoginRequestDto request) {
        MemberDto member = memberMapper.findByEmail(normalize(request.email()));
        // 이메일이 없는 경우와 비밀번호가 틀린 경우를 구분하지 않는다(가입 여부 노출 방지).
        if (member == null || !passwordEncoder.matches(request.password(), member.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        Role role = Role.valueOf(member.getRole());
        boolean approved = role != Role.SHOPPER || membershipService.isApproved(member.getId());
        String token = jwtProvider.issue(member.getId(), role);
        return new LoginResponseDto(token, role, approved);
    }

    @Override
    public void logout(long userId) {
        // JWT 는 서버에 저장하지 않으므로 앱이 토큰을 지우는 것으로 끝나고, 서버는 푸시만 끊는다.
        memberMapper.updateFcmToken(userId, null);
    }

    @Override
    public FindEmailResponseDto findEmail(FindEmailRequestDto request) {
        String phoneDigits = request.phone().replaceAll("[^0-9]", "");
        MemberDto member = memberMapper.findLatestByNameAndPhone(request.name().trim(), phoneDigits);
        if (member == null) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        return new FindEmailResponseDto(maskEmail(member.getEmail()), member.getCreatedAt().toLocalDate());
    }

    @Override
    public PasswordResetCodeResponseDto sendPasswordResetCode(PasswordResetCodeRequestDto request) {
        String email = normalize(request.email());
        MemberDto member = memberMapper.findByEmail(email);
        if (member == null || !member.getName().equals(request.name().trim())) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        }
        String code = passwordResetStore.issueCode(email, member.getId());
        verificationCodeSender.send(email, code);
        return new PasswordResetCodeResponseDto((int) PasswordResetStore.CODE_TTL.toSeconds());
    }

    @Override
    public PasswordResetVerifyResponseDto verifyPasswordResetCode(PasswordResetVerifyRequestDto request) {
        String resetToken = passwordResetStore.verify(normalize(request.email()), request.code().trim());
        return new PasswordResetVerifyResponseDto(resetToken);
    }

    @Override
    public void resetPassword(PasswordResetRequestDto request) {
        String passwordHash = encodePassword(request.newPassword());
        long memberId = passwordResetStore.consumeResetToken(request.resetToken());
        memberMapper.updatePasswordHash(memberId, passwordHash);
        // TODO(SCRUM-78): 비밀번호를 바꿔도 전에 발급한 JWT 는 만료(7일) 전까지 쓸 수 있다.
        //  막으려면 users 에 비밀번호 변경 시각을 두고 그보다 먼저 발급한 토큰을 거부해야 한다(DB 변경 + 요청마다 조회).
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
