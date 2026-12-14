package com.ssafy.bigcart.server.admin.service;

import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.member.dto.MemberDto;
import com.ssafy.bigcart.server.member.mapper.MemberMapper;
import java.util.Locale;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AdminAuthServiceImpl implements AdminAuthService {

    private final MemberMapper memberMapper;
    private final PasswordEncoder passwordEncoder;

    public AdminAuthServiceImpl(MemberMapper memberMapper, PasswordEncoder passwordEncoder) {
        this.memberMapper = memberMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Long login(String email, String password) {
        if (email == null || password == null) {
            return null;
        }
        MemberDto member = memberMapper.findByEmail(email.trim().toLowerCase(Locale.ROOT));
        // 계정이 없는 경우·비밀번호가 틀린 경우·관리자가 아닌 경우를 구분해 알려 주지 않는다.
        if (member == null || !Role.ADMIN.name().equals(member.getRole())
                || !passwordEncoder.matches(password, member.getPasswordHash())) {
            return null;
        }
        return member.getId();
    }
}
