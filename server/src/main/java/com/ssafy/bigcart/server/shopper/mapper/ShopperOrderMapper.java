package com.ssafy.bigcart.server.shopper.mapper;

import com.ssafy.bigcart.server.shopper.dto.ShopperOrderItemRowDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderRowDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 쇼퍼 주문 API 의 쿼리.
 * 상태를 바꾸는 UPDATE 는 모두 WHERE status = 기대 상태 조건을 걸고, 영향 행 수로 성공 여부를 돌려준다.
 */
@Mapper
public interface ShopperOrderMapper {

    /** 수락 대기(PLACED) 주문. 오래된 주문부터. */
    List<ShopperOrderRowDto> selectAvailableOrders();

    /** 쇼퍼가 맡은 주문. 최근 주문부터. */
    List<ShopperOrderRowDto> selectOrdersByShopper(@Param("shopperId") long shopperId);

    /** 주문 한 건. forUpdate 가 true 면 같은 트랜잭션이 끝날 때까지 이 주문 행을 잠근다. */
    ShopperOrderRowDto selectOrder(@Param("orderId") long orderId, @Param("forUpdate") boolean forUpdate);

    List<ShopperOrderItemRowDto> selectItems(@Param("orderId") long orderId);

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
    int updateItemReceiptPrice(@Param("orderId") long orderId, @Param("itemId") long itemId,
                               @Param("receiptPrice") Integer receiptPrice);

    /** 상태 이력. changedBy 가 null 이면 시스템(자동 취소). */
    void insertStatusHistory(@Param("orderId") long orderId, @Param("status") String status,
                             @Param("changedBy") Long changedBy);
}
