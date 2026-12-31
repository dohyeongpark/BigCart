package com.bigcart.server.member.service;

import com.bigcart.server.member.dto.MemberDto;
import com.bigcart.server.member.mapper.MemberMapper;
import org.springframework.stereotype.Service;

/**
 * 회원 행 저장소. 호출한 서비스의 트랜잭션에 그대로 합류해야
 * 탈퇴의 {@code FOR UPDATE} 잠금이 커밋까지 유지된다.
 */
@Service
public class MemberAccountServiceImpl implements MemberAccountService {

    private final MemberMapper memberMapper;

    public MemberAccountServiceImpl(MemberMapper memberMapper) {
        this.memberMapper = memberMapper;
    }

    @Override
    public MemberDto findByEmail(String email) {
        return memberMapper.findByEmail(email);
    }

    @Override
    public MemberDto findById(long id) {
        return memberMapper.findById(id);
    }

    @Override
    public MemberDto findByIdForUpdate(long id) {
        return memberMapper.findByIdForUpdate(id);
    }

    @Override
    public boolean existsByEmail(String email) {
        return memberMapper.existsByEmail(email);
    }

    @Override
    public boolean existsByNickname(String nickname) {
        return memberMapper.existsByNickname(nickname);
    }

    @Override
    public MemberDto findLatestByNameAndPhone(String name, String phoneDigits) {
        return memberMapper.findLatestByNameAndPhone(name, phoneDigits);
    }

    @Override
    public void insert(MemberDto member) {
        memberMapper.insert(member);
    }

    @Override
    public int updatePasswordHash(long userId, String passwordHash) {
        return memberMapper.updatePasswordHash(userId, passwordHash);
    }

    @Override
    public void updateFcmToken(long userId, String fcmToken) {
        memberMapper.updateFcmToken(userId, fcmToken);
    }

    @Override
    public void clearFcmTokenIfSame(long userId, String fcmToken) {
        memberMapper.clearFcmTokenIfSame(userId, fcmToken);
    }

    @Override
    public int withdraw(long userId, String email, String name, String phone, String passwordHash) {
        return memberMapper.withdraw(userId, email, name, phone, passwordHash);
    }
}
