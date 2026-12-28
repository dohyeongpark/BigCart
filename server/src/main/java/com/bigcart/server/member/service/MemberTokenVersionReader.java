package com.bigcart.server.member.service;

import com.bigcart.server.global.auth.TokenVersionReader;
import com.bigcart.server.member.mapper.MemberMapper;
import org.springframework.stereotype.Component;

/** 로그인 토큰을 확인할 때 쓰는 회원의 지금 토큰 버전(users.token_version). */
@Component
public class MemberTokenVersionReader implements TokenVersionReader {

    private final MemberMapper memberMapper;

    public MemberTokenVersionReader(MemberMapper memberMapper) {
        this.memberMapper = memberMapper;
    }

    @Override
    public Integer currentTokenVersion(long userId) {
        return memberMapper.findTokenVersion(userId);
    }
}
