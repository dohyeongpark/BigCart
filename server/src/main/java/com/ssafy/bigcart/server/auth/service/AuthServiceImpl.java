package com.ssafy.bigcart.server.auth.service;

import com.ssafy.bigcart.server.auth.dto.LoginRequestDto;
import com.ssafy.bigcart.server.auth.dto.LoginResponseDto;
import com.ssafy.bigcart.server.auth.dto.SignupRequestDto;
import com.ssafy.bigcart.server.global.auth.JwtProvider;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.member.dto.MemberDto;
import com.ssafy.bigcart.server.member.mapper.MemberMapper;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthServiceImpl implements AuthService {

    private final MemberMapper memberMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtProvider jwtProvider;

    public AuthServiceImpl(MemberMapper memberMapper, PasswordEncoder passwordEncoder, JwtProvider jwtProvider) {
        this.memberMapper = memberMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtProvider = jwtProvider;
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
        if (memberMapper.existsByEmail(email)) {
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }
        MemberDto member = new MemberDto();
        member.setEmail(email);
        member.setPasswordHash(passwordEncoder.encode(request.password()));
        member.setName(request.name().trim());
        member.setPhone(request.phone().trim());
        member.setRole(role.name());
        try {
            memberMapper.insert(member);
        } catch (DuplicateKeyException e) {
            // 중복 확인과 저장 사이에 같은 이메일이 먼저 가입한 경우
            throw new BusinessException(ErrorCode.EMAIL_DUPLICATED);
        }
        // TODO(SCRUM-37): 쇼퍼는 가입 후 회원권 사진을 따로 제출한다(제출 전에는 approved=false).
    }

    @Override
    public boolean isEmailAvailable(String email) {
        return !memberMapper.existsByEmail(normalize(email));
    }

    @Override
    public LoginResponseDto login(LoginRequestDto request) {
        MemberDto member = memberMapper.findByEmail(normalize(request.email()));
        // 이메일이 없는 경우와 비밀번호가 틀린 경우를 구분하지 않는다(가입 여부 노출 방지).
        if (member == null || !passwordEncoder.matches(request.password(), member.getPasswordHash())) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        Role role = Role.valueOf(member.getRole());
        boolean approved = role != Role.SHOPPER
                || "APPROVED".equals(memberMapper.findLatestMembershipStatus(member.getId()));
        String token = jwtProvider.issue(member.getId(), role);
        return new LoginResponseDto(token, role, approved);
    }

    @Override
    public void logout(long userId) {
        // JWT 는 서버에 저장하지 않으므로 앱이 토큰을 지우는 것으로 끝나고, 서버는 푸시만 끊는다.
        memberMapper.updateFcmToken(userId, null);
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
