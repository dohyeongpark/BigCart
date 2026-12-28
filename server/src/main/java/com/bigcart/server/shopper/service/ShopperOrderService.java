package com.bigcart.server.shopper.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.shopper.dto.ArriveRequestDto;
import com.bigcart.server.shopper.dto.ReceiptSummaryRequestDto;
import com.bigcart.server.shopper.dto.ShopperOrderDetailDto;
import com.bigcart.server.shopper.dto.ShopperOrderSummaryDto;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;

/**
 * 쇼퍼 주문 API (S01~S04, O01~O03). 수령 방식은 문 앞 배송 하나뿐이다.
 * 모든 메서드는 쇼퍼 역할을 확인한다. 수락 대기 목록과 수락은 유효한 회원권 승인도 있어야 한다.
 * 이미 맡은 주문은 담당 쇼퍼인지만 확인한다(승인이 만료돼도 끝까지 처리할 수 있다).
 *
 * 소분 주문이면 수락·매장 도착·담음·품절·결제·배송 출발은 같은 방의 주문 전부에 적용하고,
 * 영수증 요약·문 앞 완료는 연 주문 하나에만 적용한다. 응답은 언제나 연 주문이다.
 */
public interface ShopperOrderService {

    /**
     * 수락 대기 주문. 오래된 주문부터 size 건.
     *
     * @param size    한 번에 줄 건수. null 이면 50, 100 보다 크면 100. 1 보다 작으면 INVALID_INPUT
     * @param afterId 이 주문보다 나중에 들어온 주문부터 준다(앞에서 받은 마지막 주문 번호). null 이면 처음부터.
     *                없는 주문 번호면 빈 목록
     */
    List<ShopperOrderSummaryDto> getAvailableOrders(AuthUser user, Integer size, Long afterId);

    /**
     * 내가 맡은 주문. 진행 중인 주문(ASSIGNED~DELIVERING)을 먼저 모두 주고, 그 뒤에 끝난 주문(COMPLETED·CANCELED)을
     * 최근 주문부터 size 건 준다. 쇼퍼 앱이 이 목록으로 지금 할 일을 찾으므로 진행 중인 주문은 개수와 상관없이 빠지지 않는다.
     *
     * @param size     끝난 주문을 한 번에 줄 건수. null 이면 50, 100 보다 크면 100. 1 보다 작으면 INVALID_INPUT
     * @param beforeId 이 주문보다 오래된 끝난 주문만 준다(앞에서 받은 마지막 주문 번호). 진행 중인 주문은 다시 주지 않는다.
     *                 null 이면 처음부터. 내가 맡았다가 끝난 주문 번호가 아니면 빈 목록
     */
    List<ShopperOrderSummaryDto> getMyOrders(AuthUser user, Integer size, Long beforeId);

    ShopperOrderDetailDto getOrder(AuthUser user, long orderId);

    ShopperOrderDetailDto accept(AuthUser user, long orderId);

    ShopperOrderDetailDto arrive(AuthUser user, long orderId, ArriveRequestDto request);

    ShopperOrderDetailDto pick(AuthUser user, long orderId, long orderItemId);

    ShopperOrderDetailDto soldOut(AuthUser user, long orderId, long orderItemId);

    /**
     * 기기가 계산한 영수증 요약(일치 품목 수, 영수증 합계, 품목별 영수증 금액)을 검증 없이 기록한다.
     * 대조는 기기가 한다. 다시 보내면 통째로 덮어쓴다. 금액은 참고용이고 결제·환불 계산에 쓰지 않는다.
     */
    ShopperOrderDetailDto saveReceiptSummary(AuthUser user, long orderId, ReceiptSummaryRequestDto request);

    ShopperOrderDetailDto pay(AuthUser user, long orderId);

    ShopperOrderDetailDto depart(AuthUser user, long orderId);

    ShopperOrderDetailDto doorDelivered(AuthUser user, long orderId, MultipartFile photo);
}
