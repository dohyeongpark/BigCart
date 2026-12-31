package com.bigcart.server.admin.service;

import com.bigcart.server.global.auth.LoginAttemptLimiter;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.member.dto.MemberDto;
import com.bigcart.server.member.service.MemberAccountService;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AdminAuthServiceImpl implements AdminAuthService {

    private static final Logger log = LoggerFactory.getLogger(AdminAuthServiceImpl.class);
    private static final int MIN_PASSWORD_LENGTH = 8;
    /** BCrypt 가 받는 최대 길이 */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final MemberAccountService memberAccountService;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptLimiter loginAttemptLimiter;

    public AdminAuthServiceImpl(MemberAccountService memberAccountService, PasswordEncoder passwordEncoder,
                                LoginAttemptLimiter loginAttemptLimiter) {
        this.memberAccountService = memberAccountService;
        this.passwordEncoder = passwordEncoder;
        this.loginAttemptLimiter = loginAttemptLimiter;
    }

    @Override
    public Long login(String email, String password, String clientIp) {
        if (email == null || password == null) {
            return null;
        }
        MemberDto member = memberAccountService.findByEmail(normalize(email));
        // 계정이 없는 경우·비밀번호가 틀린 경우·관리자가 아닌 경우를 구분해 알려 주지 않는다.
        if (member == null) {
            return null;
        }
        loginAttemptLimiter.acquire(member.getId(), clientIp);
        if (!Role.ADMIN.name().equals(member.getRole())
                || !passwordEncoder.matches(password, member.getPasswordHash())) {
            return null;
        }
        loginAttemptLimiter.reset(member.getId(), clientIp);
        return member.getId();
    }

    @Override
    public Integer adminTokenVersion(long adminId) {
        MemberDto member = memberAccountService.findById(adminId);
        return member != null && Role.ADMIN.name().equals(member.getRole()) ? member.getTokenVersion() : null;
    }

    @Override
    public void createAdminIfAbsent(String email, String password) {
        String normalized = normalize(email);
        MemberDto existing = memberAccountService.findByEmail(normalized);
        if (existing != null) {
            if (!Role.ADMIN.name().equals(existing.getRole())) {
                log.warn("관리자로 정한 이메일을 이미 다른 역할의 회원이 쓰고 있어 관리자 계정을 만들지 않았어요.");
            }
            return;
        }
        if (password.length() < MIN_PASSWORD_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalStateException("bigcart.admin.password 는 8자 이상, 72바이트 이하여야 해요");
        }
        MemberDto admin = new MemberDto();
        admin.setEmail(normalized);
        admin.setPasswordHash(passwordEncoder.encode(password));
        admin.setName("관리자");
        admin.setPhone("-");
        admin.setRole(Role.ADMIN.name());
        memberAccountService.insert(admin);
        log.info("관리자 계정을 만들었어요 (id {})", admin.getId());
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
