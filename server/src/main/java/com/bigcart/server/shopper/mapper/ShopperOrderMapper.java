package com.bigcart.server.shopper.mapper;

import com.bigcart.server.shopper.dto.ShopperOrderItemRowDto;
import com.bigcart.server.shopper.dto.ShopperOrderRowDto;
import com.bigcart.server.shopper.dto.ShopperSplitRoomItemRowDto;
import com.bigcart.server.shopper.dto.ShopperSplitRoomProductRowDto;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 쇼퍼 주문 API 의 쿼리.
 * 상태를 바꾸는 UPDATE 는 모두 WHERE status = 기대 상태 조건을 걸고, 영향 행 수로 성공 여부를 돌려준다.
 */
@Mapper
public interface ShopperOrderMapper {

    /**
     * 수락 대기(PLACED) 주문. 오래된 주문부터(created_at, id 오름차순) size 건.
     * 소분 주문은 다 찬 방만, 방마다 id 가 가장 작은 주문 하나만 준다.
     * afterId 가 있으면 그 주문보다 뒤에 오는 것만 준다. afterId 가 없는 주문 번호면 빈 목록.
     */
    List<ShopperOrderRowDto> selectAvailableOrders(@Param("afterId") Long afterId, @Param("size") int size);

    /** 쇼퍼가 맡아 진행 중인 주문(ASSIGNED~DELIVERING) 전부. 최근 주문부터. */
    List<ShopperOrderRowDto> selectActiveOrdersByShopper(@Param("shopperId") long shopperId);

    /**
     * 쇼퍼가 맡았다가 끝난 주문(COMPLETED·CANCELED). 최근 주문부터(created_at, id 내림차순) size 건.
     * beforeId 가 있으면 그 주문보다 뒤에 오는 것만 준다. beforeId 가 이 쇼퍼가 맡았다가 끝난 주문이 아니면 빈 목록.
     */
    List<ShopperOrderRowDto> selectFinishedOrdersByShopper(@Param("shopperId") long shopperId,
                                                           @Param("beforeId") Long beforeId, @Param("size") int size);

    /** 쇼퍼가 from 이상 to 미만에 배달을 완료한 주문. 최근에 완료한 주문부터(배달비 정산). */
    List<ShopperOrderRowDto> selectCompletedOrders(@Param("shopperId") long shopperId,
                                                   @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    ShopperOrderRowDto selectOrder(@Param("orderId") long orderId);

    /** 쇼퍼가 지금 배송 중(DELIVERING)인 주문이 있다. */
    boolean existsDeliveringOrder(@Param("shopperId") long shopperId);

    /**
     * 쇼퍼의 한 동작이 처리할 주문을 트랜잭션이 끝날 때까지 잠그고 읽는다.
     * 일반 주문(splitRoomId 가 null)이면 그 주문 하나, 소분 주문이면 방의 취소되지 않은 주문 전부(id 순서)다.
     */
    List<ShopperOrderRowDto> lockOrders(@Param("orderId") long orderId, @Param("splitRoomId") Long splitRoomId);

    /** 여러 소분 방의 주문. 나간 사람의 주문은 빼고, 쇼퍼가 맡은 뒤 품절로 취소된 주문은 남긴다. */
    List<ShopperOrderRowDto> selectSplitRoomOrders(@Param("splitRoomIds") Collection<Long> splitRoomIds);

    List<ShopperOrderItemRowDto> selectItems(@Param("orderId") long orderId);

    /**
     * 소분 방에서 장 볼 품목. 상품마다 한 줄이고 수량은 묶음 1개, 가격은 묶음 가격이다.
     * id 는 그 상품을 고른 주문 중 한 곳의 품목 id 다. 방의 같은 상품은 늘 함께 바뀌어 상태가 모두 같다.
     */
    List<ShopperOrderItemRowDto> selectSplitRoomItems(@Param("splitRoomId") long splitRoomId);

    /** 여러 소분 방이 나누는 상품. */
    List<ShopperSplitRoomProductRowDto> selectSplitRoomProducts(@Param("splitRoomIds") Collection<Long> splitRoomIds);

    /** 여러 소분 방의 주문마다 나눠 줄 상품. 품절된 상품은 뺀다. */
    List<ShopperSplitRoomItemRowDto> selectSplitRoomOrderItems(@Param("splitRoomIds") Collection<Long> splitRoomIds);

    /** 수락. PLACED 이고 아직 쇼퍼가 없을 때만 바뀐다(동시 수락은 한 명만 성공). */
    int assignShopper(@Param("orderId") long orderId, @Param("shopperId") long shopperId);

    /** 단순 상태 전이(장보기 시작, 배송 출발). */
    int updateStatus(@Param("orderId") long orderId, @Param("expected") String expected, @Param("next") String next);

    /** 장보기 중 품절 환불액 갱신. */
    int updateRefund(@Param("orderId") long orderId, @Param("refundAmount") int refundAmount,
                     @Param("finalAmount") int finalAmount);

    /** 결제 완료: SHOPPING → PAID, 최종 금액 확정. */
    int markPaid(@Param("orderId") long orderId, @Param("refundAmount") int refundAmount,
                 @Param("finalAmount") int finalAmount);

    /** 문 앞 배달 완료: DELIVERING → COMPLETED, 사진 경로 저장. */
    int markCompleted(@Param("orderId") long orderId, @Param("deliveryPhotoUrl") String deliveryPhotoUrl);

    /** 수령 완료한 주문의 담은(PICKED) 수량을 상품 누적 주문 수(total_order_count)에 더한다. */
    void addPickedQuantityToProducts(@Param("orderId") long orderId);

    /** 전 품목 품절 자동 취소: SHOPPING → CANCELED, 전액 환불. */
    int cancelAllSoldOut(@Param("orderId") long orderId);

    /** 품목 담음·품절. 대기(PENDING) 품목만 바뀐다. */
    int updateItemStatus(@Param("orderId") long orderId, @Param("itemId") long itemId, @Param("next") String next);

    /** 기기가 계산한 영수증 요약(일치 품목 수, 영수증 합계)을 덮어쓴다. 검증하지 않는다. */
    int updateReceiptSummary(@Param("orderId") long orderId, @Param("matchCount") Integer matchCount,
                             @Param("receiptTotal") Integer receiptTotal);

    /** 품목의 영수증 금액을 덮어쓴다. null 이면 비운다. */
    int updateItemReceiptPrice(@Param("itemId") long itemId, @Param("receiptPrice") Integer receiptPrice);

    /** 상태 이력. changedBy 가 null 이면 시스템(자동 취소). */
    void insertStatusHistory(@Param("orderId") long orderId, @Param("status") String status,
                             @Param("changedBy") Long changedBy);
}
