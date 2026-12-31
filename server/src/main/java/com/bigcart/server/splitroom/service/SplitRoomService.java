package com.bigcart.server.splitroom.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.order.dto.CreateOrderResponseDto;
import com.bigcart.server.splitroom.domain.SplitRoomStatus;
import com.bigcart.server.splitroom.dto.CreateSplitRoomRequestDto;
import com.bigcart.server.splitroom.dto.JoinSplitRoomRequestDto;
import com.bigcart.server.splitroom.dto.SplitItemRequestDto;
import com.bigcart.server.splitroom.dto.SplitProductDto;
import com.bigcart.server.splitroom.dto.SplitQuoteRequestDto;
import com.bigcart.server.splitroom.dto.SplitQuoteResponseDto;
import com.bigcart.server.splitroom.dto.SplitRoomDto;
import java.util.List;

/**
 * 소분 구매 방. autoCancel 과 hasOpenRoomAsHost 를 뺀 모든 메서드는 고객(CUSTOMER)만 부를 수 있다.
 * 없는 방이면 NOT_FOUND, 모집이 끝난 방을 바꾸거나 금액을 물으면 SPLIT_ROOM_CLOSED.
 */
public interface SplitRoomService {

    List<SplitProductDto> getProducts(AuthUser user);

    /**
     * 모집 중인 방, 다 찬 방 순서로 각각 최신순. 첫 응답(afterId 없음)은 내 방(방장이거나 참여한 방) 전부와
     * 그 밖의 방 size 건을 그 순서로 섞어 준다. 고객 앱이 이 목록에서 내 방을 찾으므로 내 방은 개수와 상관없이 빠지지 않는다.
     *
     * @param size        내 방이 아닌 방을 한 번에 줄 건수. null 이면 50, 100 보다 크면 100. 1 보다 작으면 INVALID_INPUT
     * @param afterStatus 앞에서 받은 마지막 방(내 방 제외)의 상태. 받았을 때의 값 그대로 OPEN 이나 FULL
     * @param afterId     그 방의 번호. afterStatus 와 함께 보내면 그 자리 뒤의 방만 준다(내 방은 다시 주지 않는다).
     *                    둘 중 하나만 보내거나 afterStatus 가 CANCELED 면 INVALID_INPUT
     */
    List<SplitRoomDto> getRooms(AuthUser user, Integer size, SplitRoomStatus afterStatus, Long afterId);

    /** 닫힌 방도 준다. */
    SplitRoomDto getRoom(AuthUser user, long roomId);

    /** 나눌 수 없는 상품이면 INVALID_INPUT, 없는 매장이면 NOT_FOUND. */
    SplitRoomDto createRoom(AuthUser user, CreateSplitRoomRequestDto request);

    /** 방장만 지운다. 다른 참여자가 있으면 SPLIT_ROOM_HAS_MEMBERS. 방장의 주문은 전액 환불한다. */
    void deleteRoom(AuthUser user, long roomId);

    /** 수량별 금액. 남은 수량보다 많으면 SPLIT_QUANTITY_EXCEEDED. */
    SplitQuoteResponseDto quote(AuthUser user, long roomId, SplitQuoteRequestDto request);

    /**
     * 주문하고 참여한다. 방에 없는 상품이면 INVALID_INPUT. 모든 상품이 딱 맞게 모이면 방이 FULL 이 되고 쇼퍼에게 알린다.
     * 요청에 고객이 본 금액(expectedAmount)이 있는데 계산한 금액과 다르면 주문하지 않고 ORDER_AMOUNT_CHANGED.
     */
    CreateOrderResponseDto join(AuthUser user, long roomId, JoinSplitRoomRequestDto request);

    /** 내 주문의 상품과 수량을 items 로 바꾼다. 참여하지 않았으면 NOT_FOUND. 딱 맞게 모이면 참여와 똑같이 FULL 이 된다. */
    SplitRoomDto changeItems(AuthUser user, long roomId, List<SplitItemRequestDto> items);

    /** 내 주문을 취소하고 전액 환불한다. 참여하지 않았으면 NOT_FOUND, 방장이면 FORBIDDEN(방장은 방 삭제로만 빠진다). */
    void leave(AuthUser user, long roomId);

    /**
     * 취소할 때가 된 방이면 방을 닫고 남은 주문을 모두 전액 환불한다. 아니면 아무것도 바꾸지 않는다.
     * SplitRoomAutoCancelScheduler 가 부른다. 여러 번 불러도 결과가 같다.
     */
    void autoCancel(long roomId);

    /**
     * 탈퇴 처리가 부른다. 이 회원이 방장인 방 중에 아직 모집 중(OPEN)인 것이 있는지. 역할을 확인하지 않는다.
     * 방장은 참여하지 않고 방만 열어 둘 수 있어서 끝나지 않은 주문과 따로 본다.
     */
    boolean hasOpenRoomAsHost(long userId);

    /**
     * 방 행을 트랜잭션이 끝날 때까지 잠근다. 쇼퍼 동작이 주문보다 먼저 부른다. 역할 검사는 하지 않는다.
     * 방이나 그 방의 주문을 바꾸는 요청은 고객·쇼퍼·자동 취소 모두 주문보다 이 행을 먼저 잠근다.
     * 부르는 트랜잭션은 READ_COMMITTED 로 연다. MySQL 기본값(REPEATABLE READ)은 트랜잭션의 첫 조회 시점을
     * 계속 보여 준다. 쇼퍼 쪽은 방 번호를 알려고 주문을 먼저 읽으므로, 기본값이면 잠금을 기다리는 동안 바뀐 품목을
     * 못 보고 환불액이 틀린다.
     */
    void lockRoom(long roomId);

    /**
     * 상태가 expected 일 때만 next 로 바꾼다. 바뀌었으면 true.
     * 쇼퍼의 전 품목 품절이 다 찬 방을 닫을 때 쓴다. 역할 검사는 하지 않는다.
     */
    boolean changeStatus(long roomId, SplitRoomStatus expected, SplitRoomStatus next);

    /**
     * 지금 이 방에 있는 고객: 방장과, 취소되지 않은 주문이 있는 참여자.
     * 쇼퍼의 품절 처리 뒤 화면 갱신 신호를 보낼 때 쓴다. 역할 검사는 하지 않는다.
     */
    List<Long> memberIds(long roomId);
}
