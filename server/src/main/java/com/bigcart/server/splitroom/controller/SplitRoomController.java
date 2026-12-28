package com.bigcart.server.splitroom.controller;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginUser;
import com.bigcart.server.order.dto.CreateOrderResponseDto;
import com.bigcart.server.splitroom.domain.SplitRoomStatus;
import com.bigcart.server.splitroom.dto.ChangeSplitItemsRequestDto;
import com.bigcart.server.splitroom.dto.CreateSplitRoomRequestDto;
import com.bigcart.server.splitroom.dto.JoinSplitRoomRequestDto;
import com.bigcart.server.splitroom.dto.SplitProductDto;
import com.bigcart.server.splitroom.dto.SplitQuoteRequestDto;
import com.bigcart.server.splitroom.dto.SplitQuoteResponseDto;
import com.bigcart.server.splitroom.dto.SplitRoomDto;
import com.bigcart.server.splitroom.service.SplitRoomService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "SplitRoom", description = "소분 구매 방 (고객 전용)")
@RestController
@RequestMapping("/api/split-rooms")
public class SplitRoomController {

    private final SplitRoomService splitRoomService;

    public SplitRoomController(SplitRoomService splitRoomService) {
        this.splitRoomService = splitRoomService;
    }

    @Operation(summary = "나눌 수 있는 상품", description = "전체를 한 번에 준다. 많이 주문한 순. 고객만, 다른 역할은 403")
    @GetMapping("/products")
    public List<SplitProductDto> getProducts(@LoginUser AuthUser user) {
        return splitRoomService.getProducts(user);
    }

    @Operation(summary = "방 목록",
            description = "모집 중인 방이 위, 다 찬 방이 아래, 각각 최신순. 닫혔거나 배송일이 지난 방은 뺀다. "
                    + "첫 응답은 내 방(방장이거나 참여한 방) 전부와 그 밖의 방 size 건(기본 50, 최대 100)이다. "
                    + "앞에서 받은 마지막 방(내 방 제외)의 status 와 id 를 afterStatus·afterId 로 보내면 그 뒤의 방만 준다")
    @GetMapping
    public List<SplitRoomDto> getRooms(@LoginUser AuthUser user,
                                       @RequestParam(required = false) Integer size,
                                       @RequestParam(required = false) SplitRoomStatus afterStatus,
                                       @RequestParam(required = false) Long afterId) {
        return splitRoomService.getRooms(user, size, afterStatus, afterId);
    }

    @Operation(summary = "방 상세", description = "닫힌 방도 status 와 함께 준다. 없는 방이면 404 NOT_FOUND")
    @GetMapping("/{roomId}")
    public SplitRoomDto getRoom(@LoginUser AuthUser user, @PathVariable long roomId) {
        return splitRoomService.getRoom(user, roomId);
    }

    @Operation(summary = "방 만들기",
            description = "title 은 30자까지, 비우면 \"함께 나눠요\". 상품은 서로 다른 1~5개. 배송일은 만든 날의 2일 뒤부터 처음 오는 토요일. "
                    + "나눌 수 없는 상품이면 400 INVALID_INPUT, 없는 매장이면 404 NOT_FOUND")
    @PostMapping
    public SplitRoomDto createRoom(@LoginUser AuthUser user, @Valid @RequestBody CreateSplitRoomRequestDto request) {
        return splitRoomService.createRoom(user, request);
    }

    @Operation(summary = "방 삭제",
            description = "방장만(아니면 403), 모집 중이고(아니면 409 SPLIT_ROOM_CLOSED) 다른 참여자가 없을 때만"
                    + "(있으면 409 SPLIT_ROOM_HAS_MEMBERS). 방장의 주문은 전액 환불한다")
    @DeleteMapping("/{roomId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRoom(@LoginUser AuthUser user, @PathVariable long roomId) {
        splitRoomService.deleteRoom(user, roomId);
    }

    @Operation(summary = "수량별 금액",
            description = "이미 참여했으면 items 는 바꿀 최종 수량이고, 금액도 수량 수정과 같다. items 는 5개까지. "
                    + "모집이 끝났으면 409 SPLIT_ROOM_CLOSED, 남은 수량보다 많으면 409 SPLIT_QUANTITY_EXCEEDED. "
                    + "배송지가 매장 반경 밖이면 오류 대신 deliveryAvailable=false 와 사유를 준다")
    @PostMapping("/{roomId}/quote")
    public SplitQuoteResponseDto quote(@LoginUser AuthUser user, @PathVariable long roomId,
                                       @Valid @RequestBody SplitQuoteRequestDto request) {
        return splitRoomService.quote(user, roomId, request);
    }

    @Operation(summary = "참여 (모의 승인)",
            description = "배송 시간대는 받지 않는다. 방의 상품 중 사고 싶은 것만 items 에 넣는다(5개까지). 모집이 끝났으면 409 SPLIT_ROOM_CLOSED, "
                    + "이미 참여했으면 409 SPLIT_ALREADY_JOINED, 남은 수량보다 많으면 409 SPLIT_QUANTITY_EXCEEDED, "
                    + "배송지가 매장 반경 밖이면 400 OUT_OF_DELIVERY_RANGE. "
                    + "expectedAmount(금액 확인의 totalAmount)를 보냈는데 서버 계산과 다르면 409 ORDER_AMOUNT_CHANGED")
    @PostMapping("/{roomId}/orders")
    public CreateOrderResponseDto join(@LoginUser AuthUser user, @PathVariable long roomId,
                                       @Valid @RequestBody JoinSplitRoomRequestDto request) {
        return splitRoomService.join(user, roomId, request);
    }

    @Operation(summary = "내 수량 수정",
            description = "items 는 최종 수량이고(5개까지) 뺀 상품은 사지 않는다. 주문할 때의 수수료율·할인율·배달비로 다시 계산한다. "
                    + "참여하지 않은 방이면 404 NOT_FOUND")
    @PatchMapping("/{roomId}/orders/me")
    public SplitRoomDto changeItems(@LoginUser AuthUser user, @PathVariable long roomId,
                                       @Valid @RequestBody ChangeSplitItemsRequestDto request) {
        return splitRoomService.changeItems(user, roomId, request.items());
    }

    @Operation(summary = "나가기",
            description = "내 주문을 취소하고 전액 환불한다. 모집이 끝났으면 409 SPLIT_ROOM_CLOSED, "
                    + "참여하지 않은 방이면 404 NOT_FOUND, 방장이면 403 FORBIDDEN(방장은 방 삭제로만 빠진다)")
    @DeleteMapping("/{roomId}/orders/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@LoginUser AuthUser user, @PathVariable long roomId) {
        splitRoomService.leave(user, roomId);
    }
}
