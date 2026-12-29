package com.bigcart.server.auth.service;

import com.bigcart.server.auth.dto.WithdrawRequestDto;
import com.bigcart.server.global.auth.AuthUser;

/** 회원 탈퇴. 여러 기능의 데이터를 함께 정리하므로 회원(member)이 아니라 여기에 둔다. */
public interface WithdrawalService {

    /**
     * 비밀번호를 다시 확인하고 탈퇴시킨다. 고객과 쇼퍼만 된다(관리자는 FORBIDDEN).
     *
     * <ul>
     *   <li>비밀번호가 틀리면 INVALID_PASSWORD. 로그인과 같은 횟수 제한을 쓴다:
     *       같은 접속 주소(clientIp)에서 10분에 5번 넘게 틀리면 TOO_MANY_REQUESTS.</li>
     *   <li>끝나지 않은 주문(고객으로 한 주문, 쇼퍼로 맡은 주문)이나 방장으로 모집 중인 소분 방이 있으면 WITHDRAWAL_BLOCKED.</li>
     *   <li>users 행은 남기고 개인정보를 비운다(이름은 "탈퇴한 회원"). 토큰 버전을 올려 로그인 토큰을 모두 무효로 만든다.</li>
     *   <li>배송지·장바구니·찜·알림함을 지우고 프로필 사진 파일을 지운다. 주문 기록과 후기는 남긴다.</li>
     * </ul>
     */
    void withdraw(AuthUser user, WithdrawRequestDto request, String clientIp);
}
