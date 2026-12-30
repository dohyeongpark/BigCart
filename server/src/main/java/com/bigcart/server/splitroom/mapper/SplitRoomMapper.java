package com.bigcart.server.splitroom.mapper;

import com.bigcart.server.order.domain.OrderCancelReason;
import com.bigcart.server.order.domain.PriceQuote;
import com.bigcart.server.splitroom.domain.SplitRoomStatus;
import com.bigcart.server.splitroom.dto.SplitOrderRowDto;
import com.bigcart.server.splitroom.dto.SplitProductRowDto;
import com.bigcart.server.splitroom.dto.SplitRoomProductRowDto;
import com.bigcart.server.splitroom.dto.SplitRoomRowDto;
import com.bigcart.server.splitroom.dto.SplitRoomViewRowDto;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 소분 방의 쿼리. SQL 위치: src/main/resources/mapper/splitroom/SplitRoomMapper.xml */
@Mapper
public interface SplitRoomMapper {

    /**
     * 방 행을 트랜잭션이 끝날 때까지 잠그고 읽는다. 없으면 null.
     * 방이나 그 방의 주문을 바꾸는 요청은 고객·쇼퍼·자동 취소 모두 주문보다 이 행을 먼저 잠근다.
     * 순서가 섞이면 두 요청이 서로를 기다리다 실패한다.
     *
     * 부르는 트랜잭션은 READ_COMMITTED 로 연다. MySQL 기본값(REPEATABLE READ)은 트랜잭션의 첫 조회 시점을
     * 계속 보여 준다. 쇼퍼 쪽은 방 번호를 알려고 주문을 먼저 읽으므로, 기본값이면 잠금을 기다리는 동안 바뀐 품목을
     * 못 보고 환불액이 틀린다. 고객 쪽도 수량 수정·나가기·삭제가 자격을 확인하려고 방을 먼저 읽는다.
     */
    SplitRoomRowDto lockRoom(@Param("roomId") long roomId);

    /** 상태가 expected 일 때만 next 로 바꾼다. 바뀐 행 수를 돌려준다. */
    int changeStatus(@Param("roomId") long roomId, @Param("expected") SplitRoomStatus expected,
                     @Param("next") SplitRoomStatus next);

    /** 나눌 수 있는 상품 전체. 순서는 상품 목록 기본값과 같다(많이 주문한 순, 같으면 id 순). */
    List<SplitProductRowDto> selectProducts();

    /** 없는 상품이거나 나눌 수 없는 상품이면 null. */
    SplitProductRowDto selectProduct(@Param("productId") long productId);

    /** 저장 뒤 room.id 가 채워진다. 상태는 기본값 OPEN. */
    void insertRoom(SplitRoomRowDto room);

    /** 방에 나눌 상품을 더한다. 가격과 낱개 수는 지금 상품 값으로 고정된다. */
    void insertRoomProduct(@Param("roomId") long roomId, @Param("product") SplitProductRowDto product);

    /**
     * 내 방(방장이거나 취소되지 않은 주문이 있는 방) 전부. 모집 중인 방, 다 찬 방 순서로 각각 최신순.
     * 닫혔거나 모집 마감·배송일이 지난 방은 뺀다. products 는 비어 있다.
     */
    List<SplitRoomViewRowDto> selectMyRooms(@Param("userId") long userId, @Param("now") LocalDateTime now);

    /**
     * 내 방이 아닌 방을 같은 순서로 size 건. 닫혔거나 모집 마감·배송일이 지난 방은 뺀다. products 는 비어 있다.
     * afterId 가 있으면 (afterFull, afterId) 자리보다 뒤에 오는 방만 준다. afterFull 은 그 자리가 다 찬 방인지다.
     */
    List<SplitRoomViewRowDto> selectOtherRooms(@Param("userId") long userId, @Param("now") LocalDateTime now,
                                               @Param("afterFull") boolean afterFull, @Param("afterId") Long afterId,
                                               @Param("size") int size);

    /** 방 한 건. 닫힌 방도 준다. 없으면 null. products 는 비어 있다. */
    SplitRoomViewRowDto selectRoom(@Param("roomId") long roomId, @Param("userId") long userId);

    /** 여러 방이 나누는 상품과 참여 현황. 방마다 방장이 고른 순서다. */
    List<SplitRoomProductRowDto> selectRoomProducts(@Param("roomIds") Collection<Long> roomIds,
                                                    @Param("userId") long userId);

    /**
     * 지금 이 방에 있는 고객: 방장과, 취소되지 않은 주문이 있는 참여자. 방이 바뀌었다는 신호를 받을 사람이다.
     * 방장은 참여하지 않고 방만 열어 두었어도 들어가고, 나갔거나 주문이 취소된 고객은 빠진다.
     */
    List<Long> selectMemberIds(@Param("roomId") long roomId);

    /** 아직 쇼퍼가 맡지 않은(PLACED) 방의 주문. id 순. 모집 중인 방이면 참여자 전원이다. */
    List<SplitOrderRowDto> selectPlacedOrders(@Param("roomId") long roomId);

    /** 주문에 저장된 금액과 수수료율·할인율·할증 여부. */
    PriceQuote selectOrderPrice(@Param("orderId") long orderId);

    /** 주문 금액을 바꾼다. PLACED 일 때만 바뀐다. */
    int updateOrderPrice(@Param("orderId") long orderId, @Param("price") PriceQuote price);

    /** 주문의 품목을 모두 지운다. 수량을 고칠 때 새 품목을 넣기 전에만 쓴다. */
    void deleteOrderItems(@Param("orderId") long orderId);

    /** 전액 환불하고 취소한다. PLACED 이고 쇼퍼가 없을 때만 바뀐다. */
    int cancelOrder(@Param("orderId") long orderId, @Param("reason") OrderCancelReason reason);

    /** 자동 취소를 확인할 방. 취소할지는 방을 잠근 뒤 SplitRoomSchedule 이 정한다. */
    List<Long> selectAutoCancelCandidates(@Param("now") LocalDateTime now);

    /** 이 회원이 방장인 방 중 모집 중(OPEN)인 것이 있는지(탈퇴 전 확인). */
    boolean existsOpenRoomByHost(@Param("hostId") long hostId);
}
