package com.ssafy.bigcart.server.splitroom.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.notification.domain.NotificationType;
import com.ssafy.bigcart.server.notification.service.NotificationService;
import com.ssafy.bigcart.server.order.domain.DeliveryAvailability;
import com.ssafy.bigcart.server.order.domain.OrderCancelReason;
import com.ssafy.bigcart.server.order.domain.OrderLine;
import com.ssafy.bigcart.server.order.domain.OrderStatus;
import com.ssafy.bigcart.server.order.domain.PriceCalculator;
import com.ssafy.bigcart.server.order.domain.PriceItem;
import com.ssafy.bigcart.server.order.domain.PriceQuote;
import com.ssafy.bigcart.server.order.domain.PriceSettings;
import com.ssafy.bigcart.server.order.dto.CreateOrderResponseDto;
import com.ssafy.bigcart.server.order.dto.NewOrderDto;
import com.ssafy.bigcart.server.order.dto.OrderStoreRowDto;
import com.ssafy.bigcart.server.order.mapper.OrderMapper;
import com.ssafy.bigcart.server.order.service.OrderPlacer;
import com.ssafy.bigcart.server.splitroom.domain.SplitRoomSchedule;
import com.ssafy.bigcart.server.splitroom.domain.SplitRoomStatus;
import com.ssafy.bigcart.server.splitroom.dto.CreateSplitRoomRequestDto;
import com.ssafy.bigcart.server.splitroom.dto.JoinSplitRoomRequestDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitItemRequestDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitOrderRowDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitProductDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitProductRowDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitQuoteItemDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitQuoteRequestDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitQuoteResponseDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitRoomDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitRoomProductRowDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitRoomRowDto;
import com.ssafy.bigcart.server.splitroom.dto.SplitRoomViewRowDto;
import com.ssafy.bigcart.server.splitroom.mapper.SplitRoomMapper;
import com.ssafy.bigcart.server.stamp.service.StampService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 방을 잠그는 트랜잭션이라 READ_COMMITTED 로 연다. 이유는 SplitRoomMapper.lockRoom 에 있다. */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class SplitRoomServiceImpl implements SplitRoomService {

    private static final String DEFAULT_TITLE = "함께 나눠요";

    private final SplitRoomMapper mapper;
    private final OrderMapper orderMapper;
    private final OrderPlacer placer;
    private final StampService stampService;
    private final NotificationService notificationService;
    private final Clock clock;
    private final PriceCalculator priceCalculator = new PriceCalculator();

    public SplitRoomServiceImpl(SplitRoomMapper mapper, OrderMapper orderMapper, OrderPlacer placer,
                                StampService stampService, NotificationService notificationService, Clock clock) {
        this.mapper = mapper;
        this.orderMapper = orderMapper;
        this.placer = placer;
        this.stampService = stampService;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    // ---- 조회 ----

    @Override
    @Transactional(readOnly = true)
    public List<SplitProductDto> getProducts(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        return mapper.selectProducts().stream().map(SplitProductRowDto::toDto).toList();
    }

    /** 방과 상품을 따로 읽는 조회는 같은 시점으로 읽는다. 시점이 다르면 참여 인원과 모인 수량이 어긋난다. */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<SplitRoomDto> getRooms(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        int deliveryFee = placer.loadSettings().appliedDeliveryFee();
        return withProducts(user, mapper.selectRooms(user.id(), LocalDateTime.now(clock))).stream()
                .map(room -> SplitRoomDto.of(room, user.id(), deliveryFee))
                .toList();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SplitRoomDto getRoom(AuthUser user, long roomId) {
        user.requireRole(Role.CUSTOMER);
        return toDto(user, loadRoom(user, roomId));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public SplitQuoteResponseDto quote(AuthUser user, long roomId, SplitQuoteRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        SplitRoomViewRowDto room = loadRoom(user, roomId);
        requireRecruiting(room);
        List<OrderLine> lines = orderLines(room, request.items());
        PriceQuote price = room.isJoined()
                ? repriced(room, lines)
                : placer.price(lines, stampService.gradeOf(user.id()));

        DeliveryAvailability delivery = request.latitude() == null || request.longitude() == null
                ? null
                : placer.checkDelivery(placer.loadStore(room.getStoreId()), request.latitude(), request.longitude());
        boolean available = delivery == null || delivery.available();
        List<SplitQuoteItemDto> items = lines.stream()
                .map(l -> new SplitQuoteItemDto(l.productId(), l.quantity(), l.unitPrice(), l.unitPrice() * l.quantity()))
                .toList();
        return new SplitQuoteResponseDto(items, price.itemAmount(), price.fee(), price.deliveryFee(),
                price.approvedAmount(), available, available ? null : delivery.reason());
    }

    // ---- 방 만들기 · 삭제 ----

    @Override
    public SplitRoomDto createRoom(AuthUser user, CreateSplitRoomRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        OrderStoreRowDto store = placer.loadStore(request.storeId());
        List<SplitProductRowDto> products = loadProducts(request.productIds());
        LocalDate deliveryDate = SplitRoomSchedule.deliveryDate(LocalDate.now(clock));

        SplitRoomRowDto room = new SplitRoomRowDto();
        room.setStoreId(store.getId());
        room.setHostId(user.id());
        room.setTitle(request.title() == null || request.title().isBlank() ? DEFAULT_TITLE : request.title().trim());
        room.setDeliveryDate(deliveryDate);
        room.setClosesAt(SplitRoomSchedule.closesAt(deliveryDate));
        mapper.insertRoom(room);
        products.forEach(product -> mapper.insertRoomProduct(room.getId(), product));
        notificationService.refreshSplitRooms(room.getId());
        return toDto(user, loadRoom(user, room.getId()));
    }

    private List<SplitProductRowDto> loadProducts(List<Long> productIds) {
        if (new HashSet<>(productIds).size() < productIds.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "같은 상품을 두 번 골랐어요.");
        }
        List<SplitProductRowDto> products = productIds.stream()
                .map(mapper::selectProduct).filter(Objects::nonNull).toList();
        if (products.size() < productIds.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "나눌 수 없는 상품이에요. 다른 상품을 골라 주세요.");
        }
        return products;
    }

    @Override
    public void deleteRoom(AuthUser user, long roomId) {
        user.requireRole(Role.CUSTOMER);
        SplitRoomViewRowDto room = lockRoom(user, roomId);
        if (room.getHostId() != user.id()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "방장만 방을 지울 수 있어요.");
        }
        requireRecruiting(room);
        if (room.hasOtherMembers()) {
            throw new BusinessException(ErrorCode.SPLIT_ROOM_HAS_MEMBERS);
        }
        changeStatus(room, SplitRoomStatus.CANCELED);
        if (room.isJoined()) {
            cancelMyOrder(user, room, OrderCancelReason.ROOM_DELETED);
        }
        notificationService.refreshSplitRooms(roomId);
    }

    // ---- 참여 · 수량 수정 · 나가기 ----

    @Override
    public CreateOrderResponseDto join(AuthUser user, long roomId, JoinSplitRoomRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        SplitRoomViewRowDto room = lockRoom(user, roomId);
        requireRecruiting(room);
        if (room.isJoined()) {
            throw new BusinessException(ErrorCode.SPLIT_ALREADY_JOINED);
        }
        List<OrderLine> lines = orderLines(room, request.items());

        long orderId = placer.place(new NewOrderDto(user.id(), placer.loadStore(room.getStoreId()),
                lines, request.address(), request.latitude(), request.longitude(),
                request.requestNote(), room.getDeliveryDate(), null, roomId));
        fillIfComplete(loadRoom(user, roomId));
        notificationService.refreshSplitRooms(roomId);
        return new CreateOrderResponseDto(orderId);
    }

    @Override
    public SplitRoomDto changeItems(AuthUser user, long roomId, List<SplitItemRequestDto> items) {
        user.requireRole(Role.CUSTOMER);
        SplitRoomViewRowDto room = lockRoom(user, roomId);
        requireRecruiting(room);
        requireJoined(room);
        List<OrderLine> lines = orderLines(room, items);
        long orderId = room.getMyOrderId();
        if (mapper.updateOrderPrice(orderId, repriced(room, lines)) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        mapper.deleteOrderItems(orderId);
        // 품목을 넣으면 외래 키가 상품을 잠근다. 배달 완료(doorDelivered)와 엇갈리지 않게 먼저 id 순서로 잠근다.
        orderMapper.lockProducts(lines.stream().map(OrderLine::productId).toList());
        for (OrderLine line : lines) {
            orderMapper.insertItem(orderId, line.productId(), line.productName(), line.quantity(), line.unitPrice());
        }
        fillIfComplete(loadRoom(user, roomId));
        notificationService.refreshSplitRooms(roomId);
        return toDto(user, loadRoom(user, roomId));
    }

    @Override
    public void leave(AuthUser user, long roomId) {
        user.requireRole(Role.CUSTOMER);
        SplitRoomViewRowDto room = lockRoom(user, roomId);
        requireRecruiting(room);
        requireJoined(room);
        if (room.getHostId() == user.id()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "방장은 참여를 취소할 수 없어요. 다른 참여자가 없으면 방을 삭제해 주세요.");
        }
        cancelMyOrder(user, room, OrderCancelReason.ROOM_LEFT);
        notificationService.refreshSplitRooms(roomId);
    }

    // ---- 자동 취소 ----

    @Override
    public void autoCancel(long roomId) {
        SplitRoomRowDto room = mapper.lockRoom(roomId);
        Optional<OrderCancelReason> due = SplitRoomSchedule.autoCancelReason(
                room.getStatus(), room.getClosesAt(), room.getDeliveryDate(), LocalDateTime.now(clock));
        if (due.isEmpty()) {
            return;
        }
        OrderCancelReason reason = due.get();
        List<SplitOrderRowDto> orders = mapper.selectPlacedOrders(roomId);
        if (reason == OrderCancelReason.NO_SHOPPER && orders.isEmpty()) {
            return; // 쇼퍼가 이미 맡았다
        }
        changeStatus(room, SplitRoomStatus.CANCELED);
        for (SplitOrderRowDto order : orders) {
            cancelOrder(order.id(), reason, null);
            notificationService.notify(order.customerId(), NotificationType.AUTO_CANCELED, "주문이 취소됐어요",
                    autoCancelMessage(reason), order.id());
        }
        if (reason == OrderCancelReason.NO_SHOPPER) {
            notificationService.refreshAvailableOrders(orders.getFirst().id());
        }
        notificationService.refreshSplitRooms(roomId);
    }

    private static String autoCancelMessage(OrderCancelReason reason) {
        String why = reason == OrderCancelReason.NO_SHOPPER
                ? "배송일 낮 12시까지 수락한 쇼퍼가 없어 소분 주문이 취소됐어요"
                : "마감까지 수량이 다 모이지 않아 소분 주문이 취소됐어요";
        return why + " · 전액 환불돼요";
    }

    // ---- 공통 확인 ----

    /** 방을 잠근 뒤 참여 현황을 읽는다. 순서를 바꾸면 기다리는 동안 앞사람이 넣은 주문을 못 센다. */
    private SplitRoomViewRowDto lockRoom(AuthUser user, long roomId) {
        mapper.lockRoom(roomId);
        return loadRoom(user, roomId);
    }

    private SplitRoomViewRowDto loadRoom(AuthUser user, long roomId) {
        SplitRoomViewRowDto room = mapper.selectRoom(roomId, user.id());
        if (room == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "방을 찾을 수 없어요.");
        }
        return withProducts(user, List.of(room)).getFirst();
    }

    private List<SplitRoomViewRowDto> withProducts(AuthUser user, List<SplitRoomViewRowDto> rooms) {
        if (rooms.isEmpty()) {
            return rooms;
        }
        Map<Long, List<SplitRoomProductRowDto>> products = mapper
                .selectRoomProducts(rooms.stream().map(SplitRoomViewRowDto::getId).toList(), user.id()).stream()
                .collect(Collectors.groupingBy(SplitRoomProductRowDto::splitRoomId));
        rooms.forEach(room -> room.setProducts(products.get(room.getId())));
        return rooms;
    }

    private void requireRecruiting(SplitRoomRowDto room) {
        if (!SplitRoomSchedule.isRecruiting(room.getStatus(), room.getClosesAt(), LocalDateTime.now(clock))) {
            throw new BusinessException(ErrorCode.SPLIT_ROOM_CLOSED);
        }
    }

    private static void requireJoined(SplitRoomViewRowDto room) {
        if (!room.isJoined()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "참여하지 않은 방이에요.");
        }
    }

    // ---- 금액 ----

    /** 고른 상품을 방의 상품 순서와 가격으로 주문 줄로 바꾼다. 방에 없는 상품, 두 번 고른 상품, 넘치는 수량은 거절한다. */
    private static List<OrderLine> orderLines(SplitRoomViewRowDto room, List<SplitItemRequestDto> items) {
        Map<Long, Integer> quantities = new HashMap<>();
        for (SplitItemRequestDto item : items) {
            if (quantities.put(item.productId(), item.quantity()) != null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "같은 상품을 두 번 골랐어요.");
            }
        }
        List<OrderLine> lines = new ArrayList<>();
        for (SplitRoomProductRowDto product : room.getProducts()) {
            Integer quantity = quantities.remove(product.productId());
            if (quantity == null) {
                continue;
            }
            if (quantity > product.selectableCount()) {
                throw new BusinessException(ErrorCode.SPLIT_QUANTITY_EXCEEDED);
            }
            lines.add(new OrderLine(product.productId(), product.name(), product.unitPrice(), quantity));
        }
        if (!quantities.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "이 방에서 나누지 않는 상품이에요.");
        }
        return lines;
    }

    /** 내 주문을 이 수량으로 바꾼 금액. 그사이 설정이나 등급이 바뀌었어도 주문에 저장된 비율과 배달비로 계산한다. */
    private PriceQuote repriced(SplitRoomViewRowDto room, List<OrderLine> lines) {
        PriceQuote saved = mapper.selectOrderPrice(room.getMyOrderId());
        PriceSettings settings = new PriceSettings(
                saved.feeRate(), saved.deliveryFee(), saved.deliveryFee(), saved.surchargeApplied());
        List<PriceItem> items = lines.stream().map(l -> new PriceItem(l.unitPrice(), l.quantity())).toList();
        return priceCalculator.quote(items, saved.discountRate(), settings);
    }

    // ---- 상태 변경 ----

    /** 모든 상품이 딱 맞게 모였으면 모집을 끝내고, 쇼퍼에게 한 번, 참여자 모두에게 알린다. room 은 주문을 저장한 뒤 다시 읽은 값이다. */
    private void fillIfComplete(SplitRoomViewRowDto room) {
        if (!room.isFilled()) {
            return;
        }
        changeStatus(room, SplitRoomStatus.FULL);
        List<SplitOrderRowDto> orders = mapper.selectPlacedOrders(room.getId());
        notificationService.notifyNewOrder(orders.getFirst().id(), room.getStoreName(), room.getProducts().size());
        for (SplitOrderRowDto order : orders) {
            notificationService.notify(order.customerId(), NotificationType.STATUS_CHANGED, "소분 방이 다 찼어요",
                    "'" + room.getTitle() + "' 방의 수량이 모두 모였어요. 쇼퍼가 주문을 수락하면 알려 드릴게요.", order.id());
        }
    }

    private void changeStatus(SplitRoomRowDto room, SplitRoomStatus next) {
        if (mapper.changeStatus(room.getId(), room.getStatus(), next) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
    }

    private void cancelMyOrder(AuthUser user, SplitRoomViewRowDto room, OrderCancelReason reason) {
        cancelOrder(room.getMyOrderId(), reason, user.id());
        notificationService.notifyOrderStatus(room.getMyOrderId(), OrderStatus.CANCELED);
    }

    /** 전액 환불하고 이력을 남긴다. changedBy 가 null 이면 자동 취소다. */
    private void cancelOrder(long orderId, OrderCancelReason reason, Long changedBy) {
        if (mapper.cancelOrder(orderId, reason) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        orderMapper.insertStatusHistory(orderId, OrderStatus.CANCELED.name(), changedBy);
    }

    private SplitRoomDto toDto(AuthUser user, SplitRoomViewRowDto room) {
        return SplitRoomDto.of(room, user.id(), placer.loadSettings().appliedDeliveryFee());
    }
}
