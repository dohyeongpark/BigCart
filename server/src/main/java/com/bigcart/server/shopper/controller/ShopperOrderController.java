package com.bigcart.server.shopper.controller;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginUser;
import com.bigcart.server.shopper.dto.ArriveRequestDto;
import com.bigcart.server.shopper.dto.ReceiptSummaryRequestDto;
import com.bigcart.server.shopper.dto.ShopperOrderDetailDto;
import com.bigcart.server.shopper.dto.ShopperOrderSummaryDto;
import com.bigcart.server.shopper.service.ShopperOrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 쇼퍼 앱 API. 경로는 앱 core/network/api/ShopperApi.kt 와 같다.
 * 동작 API 는 바뀐 주문 전체를 돌려주고, 앱은 그 값을 표시만 한다.
 */
@Tag(name = "Shopper Order", description = "쇼퍼 주문 수락·장보기·결제·문 앞 배송")
@RestController
@RequestMapping("/api/shopper/orders")
public class ShopperOrderController {

    private final ShopperOrderService service;

    public ShopperOrderController(ShopperOrderService service) {
        this.service = service;
    }

    @Operation(summary = "수락 대기 주문 (S01)",
            description = "회원권 승인이 없거나 만료됐으면 MEMBERSHIP_NOT_APPROVED. 소분 주문은 다 찬 방만, 방마다 한 건만 준다. "
                    + "오래된 주문부터 size 건(기본 50, 최대 100). afterId 를 보내면 그 주문보다 나중에 들어온 것부터 준다")
    @GetMapping("/available")
    public List<ShopperOrderSummaryDto> getAvailableOrders(@LoginUser AuthUser user,
                                                           @RequestParam(required = false) Integer size,
                                                           @RequestParam(required = false) Long afterId) {
        return service.getAvailableOrders(user, size, afterId);
    }

    @Operation(summary = "내가 맡은 주문",
            description = "회원권 승인이 만료돼도 맡은 주문은 조회하고 끝까지 처리할 수 있다. 진행 중인 주문(ASSIGNED~DELIVERING)을 "
                    + "먼저 모두 주고, 그 뒤에 끝난 주문을 최근 주문부터 size 건(기본 50, 최대 100) 준다. "
                    + "beforeId 를 보내면 그 주문보다 오래된 끝난 주문만 준다")
    @GetMapping
    public List<ShopperOrderSummaryDto> getMyOrders(@LoginUser AuthUser user,
                                                    @RequestParam(required = false) Integer size,
                                                    @RequestParam(required = false) Long beforeId) {
        return service.getMyOrders(user, size, beforeId);
    }

    @Operation(summary = "주문 상세 (담당 쇼퍼, 수락 전이면 승인된 쇼퍼)",
            description = "고객 전화번호·요청 사항·전체 주소는 담당 쇼퍼가 맡아 일하는 동안(ASSIGNED~DELIVERING)에만 준다. "
                    + "수락 전과 배달 완료·취소 뒤에는 전화번호·요청 사항을 null 로, 주소는 동네만 준다")
    @GetMapping("/{orderId}")
    public ShopperOrderDetailDto getOrder(@LoginUser AuthUser user, @PathVariable long orderId) {
        return service.getOrder(user, orderId);
    }

    @Operation(summary = "주문 수락 PLACED → ASSIGNED (S01)",
            description = "회원권 승인이 없거나 만료됐으면 MEMBERSHIP_NOT_APPROVED, 다른 쇼퍼가 먼저 수락했으면 ORDER_ALREADY_ASSIGNED. "
                    + "소분 주문이면 방의 주문을 모두 맡는다. 모집 중인 방이면 INVALID_STATUS")
    @PostMapping("/{orderId}/accept")
    public ShopperOrderDetailDto accept(@LoginUser AuthUser user, @PathVariable long orderId) {
        return service.accept(user, orderId);
    }

    @Operation(summary = "장보기 시작 ASSIGNED → SHOPPING (S02)", description = "매장 반경 밖이거나 위치가 없으면 NOT_AT_STORE")
    @PostMapping("/{orderId}/arrive")
    public ShopperOrderDetailDto arrive(@LoginUser AuthUser user, @PathVariable long orderId,
                                        @RequestBody(required = false) ArriveRequestDto request) {
        return service.arrive(user, orderId, request);
    }

    @Operation(summary = "품목 담음 (S03)")
    @PostMapping("/{orderId}/items/{orderItemId}/pick")
    public ShopperOrderDetailDto pick(@LoginUser AuthUser user, @PathVariable long orderId,
                                      @PathVariable long orderItemId) {
        return service.pick(user, orderId, orderItemId);
    }

    @Operation(summary = "품목 품절 (S03, O02, O03)",
            description = "환불액을 다시 계산하고, 전 품목 품절이면 주문을 자동 취소한다. 소분 주문이면 방의 주문을 모두 취소한다")
    @PostMapping("/{orderId}/items/{orderItemId}/sold-out")
    public ShopperOrderDetailDto soldOut(@LoginUser AuthUser user, @PathVariable long orderId,
                                         @PathVariable long orderItemId) {
        return service.soldOut(user, orderId, orderItemId);
    }

    @Operation(summary = "영수증 요약 기록 (S04, A03)",
            description = "JSON: matchedCount(일치 품목 수, 필수), recognizedTotal(영수증 합계, 선택), "
                    + "itemPrices(orderItemId → 영수증 품목 줄 금액, 담은 품목만, 선택). 대조는 기기가 하고 서버는 검증 없이 기록한다. "
                    + "다시 보내면 통째로 덮어쓴다(빠진 품목 금액은 null). SHOPPING 일 때만. 바뀐 주문 상세를 돌려준다")
    @PostMapping("/{orderId}/receipt")
    public ShopperOrderDetailDto saveReceiptSummary(@LoginUser AuthUser user, @PathVariable long orderId,
                                                    @Valid @RequestBody ReceiptSummaryRequestDto request) {
        return service.saveReceiptSummary(user, orderId, request);
    }

    @Operation(summary = "결제 완료 SHOPPING → PAID (S04)",
            description = "대기 품목이 남아 있으면 ITEMS_PENDING. 영수증은 결제 조건이 아니다")
    @PostMapping("/{orderId}/pay")
    public ShopperOrderDetailDto pay(@LoginUser AuthUser user, @PathVariable long orderId) {
        return service.pay(user, orderId);
    }

    @Operation(summary = "배송 출발 PAID → DELIVERING",
            description = "소분 주문이면 방의 주문이 모두 출발한다. splitRoom.orders 의 순서(매장에서 가까운 순)대로 배달한다")
    @PostMapping("/{orderId}/depart")
    public ShopperOrderDetailDto depart(@LoginUser AuthUser user, @PathVariable long orderId) {
        return service.depart(user, orderId);
    }

    @Operation(summary = "문 앞 배달 완료 DELIVERING → COMPLETED",
            description = "multipart 파트 이름 photo. 소분 주문도 배송지마다 부르고, 마지막 배송지를 마치면 splitRoom.status 가 COMPLETED 다")
    @PostMapping(value = "/{orderId}/door-delivered", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ShopperOrderDetailDto doorDelivered(@LoginUser AuthUser user, @PathVariable long orderId,
                                               @RequestPart("photo") MultipartFile photo) {
        return service.doorDelivered(user, orderId, photo);
    }
}
