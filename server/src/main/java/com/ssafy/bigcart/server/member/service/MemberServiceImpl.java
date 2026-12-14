package com.ssafy.bigcart.server.member.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.member.dto.MeResponseDto;
import com.ssafy.bigcart.server.member.dto.MemberDto;
import com.ssafy.bigcart.server.member.mapper.MemberMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class MemberServiceImpl implements MemberService {

    private final MemberMapper memberMapper;

    public MemberServiceImpl(MemberMapper memberMapper) {
        this.memberMapper = memberMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public MeResponseDto getMe(AuthUser user) {
        MemberDto member = memberMapper.findById(user.id());
        if (member == null) {
            // 토큰은 유효하지만 계정이 없어진 경우
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return MeResponseDto.from(member);
    }

    @Override
    public void updateFcmToken(AuthUser user, String token) {
        memberMapper.updateFcmToken(user.id(), token);
    }
}
