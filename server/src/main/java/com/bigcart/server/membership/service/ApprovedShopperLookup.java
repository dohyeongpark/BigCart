package com.bigcart.server.membership.service;

import com.bigcart.server.notification.dto.PushDeviceDto;
import java.util.List;

/**
 * 지금 주문을 맡을 수 있는 쇼퍼의 푸시 주소.
 * {@link MembershipService} 와 나누어 둔 이유: 회원권 심사는 알림을 보내고, 알림은 승인된 쇼퍼 명단이 필요해서
 * 서로를 생성자로 부르면 순환이 생긴다.
 */
public interface ApprovedShopperLookup {

    /** 회원권 승인이 유효하고 FCM 토큰이 있는 쇼퍼. 토큰이 없는 쇼퍼는 뺀다. */
    List<PushDeviceDto> approvedShopperDevices();
}
