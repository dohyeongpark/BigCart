package com.ssafy.bigcart.server.member.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.member.domain.Nickname;
import com.ssafy.bigcart.server.member.dto.MeResponseDto;
import com.ssafy.bigcart.server.member.dto.MemberDto;
import com.ssafy.bigcart.server.member.mapper.MemberMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class MemberServiceImpl implements MemberService {

    private final MemberMapper memberMapper;
    private final ProfileImageStorage profileImageStorage;

    public MemberServiceImpl(MemberMapper memberMapper, ProfileImageStorage profileImageStorage) {
        this.memberMapper = memberMapper;
        this.profileImageStorage = profileImageStorage;
    }

    @Override
    @Transactional(readOnly = true)
    public MeResponseDto getMe(AuthUser user) {
        return MeResponseDto.from(requireMember(memberMapper.findById(user.id())));
    }

    @Override
    public void updateNickname(AuthUser user, String nickname) {
        String newNickname = Nickname.parse(nickname);
        try {
            memberMapper.updateNickname(user.id(), newNickname);
        } catch (DuplicateKeyException e) {
            // 미리 조회하지 않고 UNIQUE 키로만 판단한다. 동시 요청도 걸리고, 내 닉네임을 다시 보내면 걸리지 않는다.
            throw new BusinessException(ErrorCode.NICKNAME_DUPLICATED);
        }
    }

    @Override
    public MeResponseDto updateProfileImage(AuthUser user, MultipartFile image) {
        MemberDto member = requireMember(memberMapper.findByIdForUpdate(user.id()));
        String oldUrl = member.getProfileImageUrl();
        member.setProfileImageUrl(profileImageStorage.save(user.id(), image));
        memberMapper.updateProfileImageUrl(user.id(), member.getProfileImageUrl());
        profileImageStorage.deleteAfterCommit(oldUrl);
        return MeResponseDto.from(member);
    }

    @Override
    public void deleteProfileImage(AuthUser user) {
        MemberDto member = requireMember(memberMapper.findByIdForUpdate(user.id()));
        memberMapper.updateProfileImageUrl(user.id(), null);
        profileImageStorage.deleteAfterCommit(member.getProfileImageUrl());
    }

    @Override
    public void updateFcmToken(AuthUser user, String token) {
        // 같은 폰에서 로그아웃 없이 계정을 바꾸면 앞 계정에 토큰이 남아 그 계정 알림이 이 폰으로 온다
        memberMapper.clearFcmTokenOfOthers(user.id(), token);
        memberMapper.updateFcmToken(user.id(), token);
    }

    private static MemberDto requireMember(MemberDto member) {
        if (member == null) {
            // 토큰은 유효하지만 계정이 없어진 경우
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return member;
    }
}
