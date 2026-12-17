package com.ssafy.bigcart.server.shopper.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.shopper.dto.ArriveRequestDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderDetailDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderSummaryDto;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/**
 * 쇼퍼 주문 API (S01~S04, O01~O03). 수령 방식은 문 앞 배송 하나뿐이다.
 * 모든 메서드는 쇼퍼 역할을 확인한다. 수락 대기 목록과 수락은 유효한 회원권 승인도 있어야 한다.
 * 이미 맡은 주문은 담당 쇼퍼인지만 확인한다(승인이 만료돼도 끝까지 처리할 수 있다).
 */
public interface ShopperOrderService {

    List<ShopperOrderSummaryDto> getAvailableOrders(AuthUser user);

    List<ShopperOrderSummaryDto> getMyOrders(AuthUser user);

    ShopperOrderDetailDto getOrder(AuthUser user, long orderId);

    ShopperOrderDetailDto accept(AuthUser user, long orderId);

    ShopperOrderDetailDto arrive(AuthUser user, long orderId, ArriveRequestDto request);

    ShopperOrderDetailDto pick(AuthUser user, long orderId, long orderItemId);

    ShopperOrderDetailDto soldOut(AuthUser user, long orderId, long orderItemId);

    /**
     * 잘라낸 영수증 사진을 증빙으로 저장하고, 폰이 계산한 요약(일치 품목 수, 인식 합계)을 검증 없이 기록한다.
     * 대조는 폰이 한다. 다시 올리면 덮어쓴다.
     */
    ShopperOrderDetailDto uploadReceipt(AuthUser user, long orderId, MultipartFile image,
                                        Integer matchedCount, Integer recognizedTotal);

    ShopperOrderDetailDto pay(AuthUser user, long orderId);

    ShopperOrderDetailDto depart(AuthUser user, long orderId);

    ShopperOrderDetailDto doorDelivered(AuthUser user, long orderId, MultipartFile photo);
}
