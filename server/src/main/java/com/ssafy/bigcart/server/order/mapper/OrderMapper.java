package com.ssafy.bigcart.server.order.mapper;

import com.ssafy.bigcart.server.order.dto.OrderDeliveryRowDto;
import com.ssafy.bigcart.server.order.dto.OrderInsertDto;
import com.ssafy.bigcart.server.order.dto.OrderItemDto;
import com.ssafy.bigcart.server.order.dto.OrderRowDto;
import com.ssafy.bigcart.server.order.dto.OrderStatusHistoryDto;
import com.ssafy.bigcart.server.order.dto.OrderStoreRowDto;
import com.ssafy.bigcart.server.product.dto.ProductDto;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 고객 주문 API 의 쿼리. SQL 위치: src/main/resources/mapper/order/OrderMapper.xml
 * 상태를 바꾸는 UPDATE 는 WHERE status = 기대 상태 조건을 걸고, 영향 행 수로 성공 여부를 돌려준다.
 */
@Mapper
public interface OrderMapper {

    /** 없는 매장이면 null. */
    OrderStoreRowDto selectStore(@Param("storeId") long storeId);

    /** 주문할 수 있는 상품만 (빼는 카테고리 제외). 없는 id 는 결과에서 빠진다. */
    List<ProductDto> selectOrderableProducts(@Param("productIds") Collection<Long> productIds,
                                             @Param("excludedCategories") List<String> excludedCategories);

    /** 상품 행을 id 순서로 공유 잠금한다. 외래 키가 거는 것과 같은 잠금을 주문 저장보다 먼저 건다. */
    List<Long> lockProducts(@Param("productIds") Collection<Long> productIds);

    /** 저장 뒤 order.id 가 채워진다. 상태는 기본값 PLACED. */
    void insertOrder(OrderInsertDto order);

    void insertItem(@Param("orderId") long orderId, @Param("productId") long productId,
                    @Param("productName") String productName, @Param("quantity") int quantity,
                    @Param("unitPrice") int unitPrice);

    void insertStatusHistory(@Param("orderId") long orderId, @Param("status") String status,
                             @Param("changedBy") Long changedBy);

    /** 고객의 주문. 최근 주문부터. */
    List<OrderRowDto> selectOrdersByCustomer(@Param("customerId") long customerId);

    /** 주문 한 건. forUpdate 가 true 면 같은 트랜잭션이 끝날 때까지 이 주문 행을 잠근다. */
    OrderRowDto selectOrder(@Param("orderId") long orderId, @Param("forUpdate") boolean forUpdate);

    List<OrderItemDto> selectItems(@Param("orderId") long orderId);

    List<OrderStatusHistoryDto> selectHistory(@Param("orderId") long orderId);

    /**
     * 주문과 같은 길로 배송하는 주문 가운데 출발한 것(DELIVERING·COMPLETED).
     * 일반 주문이면 그 주문 하나, 소분 주문이면 같은 방의 주문 전부다. 주문이 출발하지 않았으면 빈 목록.
     */
    List<OrderDeliveryRowDto> selectDeliveryRoute(@Param("orderId") long orderId);

    /** 고객 취소: PLACED 이고 쇼퍼가 없을 때만 바뀐다. 전액 환불. */
    int cancelByCustomer(@Param("orderId") long orderId);
}
