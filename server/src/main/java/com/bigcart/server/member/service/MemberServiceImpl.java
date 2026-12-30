package com.bigcart.server.member.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.member.domain.MemberName;
import com.bigcart.server.member.domain.Nickname;
import com.bigcart.server.member.dto.MeResponseDto;
import com.bigcart.server.member.dto.MemberDto;
import com.bigcart.server.member.dto.MemberUpdateRequestDto;
import com.bigcart.server.member.mapper.MemberMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class MemberServiceImpl implements MemberService {

    private final MemberMapper memberMapper;
    private final ProfileImageStorage profileImageStorage;
    private final TransactionTemplate transaction;

    public MemberServiceImpl(MemberMapper memberMapper, ProfileImageStorage profileImageStorage,
                             TransactionTemplate transaction) {
        this.memberMapper = memberMapper;
        this.profileImageStorage = profileImageStorage;
        this.transaction = transaction;
    }

    @Override
    @Transactional(readOnly = true)
    public MeResponseDto getMe(AuthUser user) {
        return MeResponseDto.from(requireMember(memberMapper.findById(user.id())));
    }

    @Override
    public MeResponseDto updateMe(AuthUser user, MemberUpdateRequestDto request) {
        String name = MemberName.parse(request.name());
        MemberDto member = requireMember(memberMapper.findByIdForUpdate(user.id()));
        member.setName(name);
        member.setPhone(request.phone().trim());
        memberMapper.updateNameAndPhone(user.id(), member.getName(), member.getPhone());
        return MeResponseDto.from(member);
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

    /**
     * 트랜잭션 없이 시작해, 사진을 다 열어 JPEG 바이트를 만든 뒤에 트랜잭션을 연다.
     * 사진을 여는 일은 이 서버에서 가장 느리고 무겁다. 그동안 DB 연결과 회원 행 잠금을 쥐고 있으면
     * 느린 올리기 몇 개가 연결 풀을 다 써서 사진과 상관없는 요청까지 연결을 기다린다.
     * 거절되는 사진(빈 파일, 2MB 초과, 사진으로 읽히지 않음)은 DB 에 닿지 않고 끝난다.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public MeResponseDto updateProfileImage(AuthUser user, MultipartFile image) {
        byte[] jpeg = profileImageStorage.reencode(image);
        // 같은 클래스의 메서드를 부르면 @Transactional 이 걸리지 않아 트랜잭션을 직접 연다.
        return transaction.execute(status -> replaceProfileImage(user.id(), jpeg));
    }

    private MeResponseDto replaceProfileImage(long userId, byte[] jpeg) {
        MemberDto member = requireMember(memberMapper.findByIdForUpdate(userId));
        String oldUrl = member.getProfileImageUrl();
        member.setProfileImageUrl(profileImageStorage.save(jpeg));
        memberMapper.updateProfileImageUrl(userId, member.getProfileImageUrl());
        profileImageStorage.deleteAfterCommit(oldUrl);
        return MeResponseDto.from(member);
    }

    @Override
    public void deleteProfileImage(AuthUser user) {
        MemberDto member = requireMember(memberMapper.findByIdForUpdate(user.id()));
        memberMapper.updateProfileImageUrl(user.id(), null);
        profileImageStorage.deleteAfterCommit(member.getProfileImageUrl());
    }

    /**
     * READ_COMMITTED 로 연다. fcm_token 에 인덱스가 없어 clearFcmTokenOfOthers 가 users 를 처음부터 끝까지 읽는데,
     * 기본 격리 수준(REPEATABLE_READ)에서는 읽은 행을 모두 커밋할 때까지 잠근다. 그동안 다른 회원의 주문·알림 저장과 가입이 기다리고,
     * 여러 회원에게 알림을 넣는 쇼퍼 동작과는 서로 기다리다 한쪽이 실패한다. READ_COMMITTED 에서는 토큰이 같아 실제로 고치는 행만 잠근다.
     */
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateFcmToken(AuthUser user, String token) {
        // 같은 폰에서 로그아웃 없이 계정을 바꾸면 앞 계정에 토큰이 남아 그 계정 알림이 이 폰으로 온다
        memberMapper.clearFcmTokenOfOthers(user.id(), token);
        memberMapper.updateFcmToken(user.id(), token);
    }

    @Override
    public void clearFcmTokenIfSame(long userId, String token) {
        memberMapper.clearFcmTokenIfSame(userId, token);
    }

    @Override
    public void requireNotWithdrawn(long userId) {
        if (memberMapper.lockActiveForShare(userId) == null) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
    }

    private static MemberDto requireMember(MemberDto member) {
        if (member == null || member.getWithdrawnAt() != null) {
            // 토큰은 유효하지만 계정이 없어졌거나, 이 요청이 로그인 확인을 지난 뒤에 탈퇴한 경우
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return member;
    }
}
