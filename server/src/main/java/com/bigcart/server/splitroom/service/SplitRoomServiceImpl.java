package com.bigcart.server.splitroom.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.service.NotificationService;
import com.bigcart.server.order.domain.DeliveryAvailability;
import com.bigcart.server.order.domain.OrderCancelReason;
import com.bigcart.server.order.domain.OrderLine;
import com.bigcart.server.order.domain.OrderStatus;
import com.bigcart.server.order.domain.OrderStatusNotice;
import com.bigcart.server.order.domain.PriceCalculator;
import com.bigcart.server.order.domain.PriceItem;
import com.bigcart.server.order.domain.PriceQuote;
import com.bigcart.server.order.domain.PriceSettings;
import com.bigcart.server.order.dto.CreateOrderResponseDto;
import com.bigcart.server.order.dto.NewOrderDto;
import com.bigcart.server.order.dto.OrderStoreRowDto;
import com.bigcart.server.order.service.OrderPlacer;
import com.bigcart.server.splitroom.domain.SplitRoomSchedule;
import com.bigcart.server.splitroom.domain.SplitRoomStatus;
import com.bigcart.server.splitroom.dto.CreateSplitRoomRequestDto;
import com.bigcart.server.splitroom.dto.JoinSplitRoomRequestDto;
import com.bigcart.server.splitroom.dto.SplitItemRequestDto;
import com.bigcart.server.splitroom.dto.SplitOrderRowDto;
import com.bigcart.server.splitroom.dto.SplitProductDto;
import com.bigcart.server.splitroom.dto.SplitProductRowDto;
import com.bigcart.server.splitroom.dto.SplitQuoteItemDto;
import com.bigcart.server.splitroom.dto.SplitQuoteRequestDto;
import com.bigcart.server.splitroom.dto.SplitQuoteResponseDto;
import com.bigcart.server.splitroom.dto.SplitRoomDto;
import com.bigcart.server.splitroom.dto.SplitRoomProductRowDto;
import com.bigcart.server.splitroom.dto.SplitRoomRowDto;
import com.bigcart.server.splitroom.dto.SplitRoomViewRowDto;
import com.bigcart.server.splitroom.mapper.SplitRoomMapper;
import com.bigcart.server.stamp.service.StampService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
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
    private final OrderPlacer placer;
    private final StampService stampService;
    private final NotificationService notificationService;
    private final Clock clock;
    private final PriceCalculator priceCalculator = new PriceCalculator();

    public SplitRoomServiceImpl(SplitRoomMapper mapper, OrderPlacer placer,
                                StampService stampService, NotificationService notificationService, Clock clock) {
        this.mapper = mapper;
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
    public List<SplitRoomDto> getRooms(AuthUser user, Integer size, SplitRoomStatus afterStatus, Long afterId) {
        user.requireRole(Role.CUSTOMER);
        if (size != null && size < 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "size 는 1 이상이어야 해요.");
        }
        if ((afterStatus == null) != (afterId == null) || afterStatus == SplitRoomStatus.CANCELED) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "afterStatus(OPEN·FULL)와 afterId 는 함께 보내야 해요.");
        }
        int limit = size == null ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        LocalDateTime now = LocalDateTime.now(clock);
        List<SplitRoomViewRowDto> rooms = new ArrayList<>();
        // 내 방은 나누지 않는다. 다른 방이 많아 첫 묶음 밖으로 밀리면 앱의 "내 방"과 방 상세에서 사라진다.
        if (afterId == null) {
            rooms.addAll(mapper.selectMyRooms(user.id(), now));
        }
        rooms.addAll(mapper.selectOtherRooms(user.id(), now, afterStatus == SplitRoomStatus.FULL, afterId, limit));
        rooms.sort(LIST_ORDER);
        int deliveryFee = placer.loadSettings().appliedDeliveryFee();
        return withProducts(user, rooms).stream()
                .map(room -> SplitRoomDto.of(room, user.id(), deliveryFee))
                .toList();
    }

    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;
    /** 방 목록 순서: 모집 중인 방이 위, 다 찬 방이 아래, 각각 최신순. 매퍼의 ORDER BY 와 같다. */
    private static final Comparator<SplitRoomViewRowDto> LIST_ORDER = Comparator
            .comparing((SplitRoomViewRowDto room) -> room.getStatus() == SplitRoomStatus.FULL)
            .thenComparing(Comparator.comparingLong(SplitRoomViewRowDto::getId).reversed());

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
        placer.requireActiveCustomer(user.id());
        mapper.insertRoom(room);
        products.forEach(product -> mapper.insertRoomProduct(room.getId(), product));
        // 막 만든 방에는 방장뿐이라 방이 바뀌었다는 신호를 받을 사람이 없다. 다른 고객은 소분 화면의 10초 갱신으로 새 방을 본다.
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
        // 모집 중인지와 다른 참여자가 있는지는 잠근 뒤의 값으로만 본다
        SplitRoomViewRowDto room = lockRoomIfAllowed(user, roomId, r -> requireHost(user, r));
        requireRecruiting(room);
        if (room.hasOtherMembers()) {
            throw new BusinessException(ErrorCode.SPLIT_ROOM_HAS_MEMBERS);
        }
        changeStatus(room, SplitRoomStatus.CANCELED);
        if (room.isJoined()) {
            cancelMyOrder(user, room, OrderCancelReason.ROOM_DELETED);
        }
        // 다른 참여자가 없을 때만 지울 수 있어 신호를 받을 사람이 없다.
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
                request.requestNote(), room.getDeliveryDate(), null, roomId, request.expectedAmount(), null));
        signalMembers(roomId, user.id(), fillIfComplete(loadRoom(user, roomId)));
        return new CreateOrderResponseDto(orderId);
    }

    @Override
    public SplitRoomDto changeItems(AuthUser user, long roomId, List<SplitItemRequestDto> items) {
        user.requireRole(Role.CUSTOMER);
        SplitRoomViewRowDto room = lockRoomIfAllowed(user, roomId, this::requireRecruitingMember);
        List<OrderLine> lines = orderLines(room, items);
        if (sameAsMine(room, lines)) {
            return toDto(user, room); // 바뀌는 것이 없으면 저장하지도, 다른 참여자에게 신호를 보내지도 않는다.
        }
        long orderId = room.getMyOrderId();
        if (mapper.updateOrderPrice(orderId, repriced(room, lines)) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        mapper.deleteOrderItems(orderId);
        // 품목을 넣으면 외래 키가 상품을 잠근다. 배달 완료(doorDelivered)와 엇갈리지 않게 먼저 id 순서로 잠근다.
        placer.lockProducts(lines);
        for (OrderLine line : lines) {
            placer.insertItem(orderId, line);
        }
        signalMembers(roomId, user.id(), fillIfComplete(loadRoom(user, roomId)));
        return toDto(user, loadRoom(user, roomId));
    }

    @Override
    public void leave(AuthUser user, long roomId) {
        user.requireRole(Role.CUSTOMER);
        SplitRoomViewRowDto room = lockRoomIfAllowed(user, roomId, this::requireRecruitingMember);
        if (room.getHostId() == user.id()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "방장은 참여를 취소할 수 없어요. 다른 참여자가 없으면 방을 삭제해 주세요.");
        }
        cancelMyOrder(user, room, OrderCancelReason.ROOM_LEFT);
        signalMembers(roomId, user.id(), List.of());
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
        // 주문이 취소된 참여자는 위의 "주문이 취소됐어요" 알림으로 안다. 참여하지 않은 방장만 신호로 알린다.
        signalMembers(roomId, null, orders.stream().map(SplitOrderRowDto::customerId).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasOpenRoomAsHost(long userId) {
        return mapper.existsOpenRoomByHost(userId);
    }

    private static String autoCancelMessage(OrderCancelReason reason) {
        String why = reason == OrderCancelReason.NO_SHOPPER
                ? "배송일 낮 12시까지 수락한 쇼퍼가 없어 소분 주문이 취소됐어요"
                : "마감까지 수량이 다 모이지 않아 소분 주문이 취소됐어요";
        return why + " · 전액 환불돼요";
    }

    // ---- 방이 바뀌었다는 신호 ----

    /**
     * 방이 바뀌었다는 화면 갱신 신호를 지금 방에 있는 고객(방장과 참여자)에게만 보낸다. 방을 다 바꾼 뒤에 부른다.
     * 방금 나갔거나 주문이 취소된 고객은 이미 방에 없어 빠진다. 이 변경을 이미 아는 고객도 뺀다:
     * 요청한 본인(화면이 요청의 응답으로 바뀐다)과, 같은 변경으로 알림을 따로 받은 고객이다.
     * 방에 없는 고객에게는 보내지 않는다. 소분 화면이 보이는 동안 10초마다 다시 받아 목록이 바뀐다.
     *
     * @param actorId  요청한 고객. 자동 취소처럼 요청한 고객이 없으면 null
     * @param notified 같은 변경으로 알림("소분 방이 다 찼어요", "주문이 취소됐어요")을 받은 고객
     */
    private void signalMembers(long roomId, Long actorId, Collection<Long> notified) {
        List<Long> members = new ArrayList<>(mapper.selectMemberIds(roomId));
        members.remove(actorId);
        members.removeAll(notified);
        notificationService.refreshSplitRooms(roomId, members);
    }

    /** 고른 상품과 수량이 지금 내 주문과 똑같은지. */
    private static boolean sameAsMine(SplitRoomViewRowDto room, List<OrderLine> lines) {
        Map<Long, Integer> mine = room.getProducts().stream()
                .filter(product -> product.myQuantity() > 0)
                .collect(Collectors.toMap(SplitRoomProductRowDto::productId, SplitRoomProductRowDto::myQuantity));
        Map<Long, Integer> asked = lines.stream()
                .collect(Collectors.toMap(OrderLine::productId, OrderLine::quantity));
        return mine.equals(asked);
    }

    // ---- 공통 확인 ----

    /** 방을 잠근 뒤 참여 현황을 읽는다. 순서를 바꾸면 기다리는 동안 앞사람이 넣은 주문을 못 센다. */
    private SplitRoomViewRowDto lockRoom(AuthUser user, long roomId) {
        mapper.lockRoom(roomId);
        return loadRoom(user, roomId);
    }

    /**
     * 방장이나 참여자만 하는 동작이 쓴다. 자격을 잠그지 않고 먼저 확인하고, 통과했을 때만 방을 잠근 뒤 같은 확인을 다시 한다.
     * 자격이 없는 고객이 요청을 되풀이해 남의 방을 잠가 두면 그 방의 참여와 쇼퍼 동작이 기다린다.
     * 참여(join)는 누구나 할 수 있고 남은 수량을 세려면 먼저 잠가야 해서 쓰지 않는다.
     */
    private SplitRoomViewRowDto lockRoomIfAllowed(AuthUser user, long roomId, Consumer<SplitRoomViewRowDto> allowed) {
        SplitRoomViewRowDto unlocked = mapper.selectRoom(roomId, user.id());
        if (unlocked == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "방을 찾을 수 없어요.");
        }
        allowed.accept(unlocked);
        SplitRoomViewRowDto room = lockRoom(user, roomId);
        allowed.accept(room);
        return room;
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

    private static void requireHost(AuthUser user, SplitRoomRowDto room) {
        if (room.getHostId() != user.id()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "방장만 방을 지울 수 있어요.");
        }
    }

    /** 모집이 끝난 방은 참여하지 않은 고객에게도 SPLIT_ROOM_CLOSED 다. 모집이 끝난 방은 다시 열리지 않아 잠그기 전에 봐도 된다. */
    private void requireRecruitingMember(SplitRoomViewRowDto room) {
        requireRecruiting(room);
        requireJoined(room);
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

    /**
     * 모든 상품이 딱 맞게 모였으면 모집을 끝내고, 쇼퍼에게 한 번, 참여자 모두에게 알린다. room 은 주문을 저장한 뒤 다시 읽은 값이다.
     *
     * @return 알림을 받은 참여자. 다 차지 않았으면 빈 목록
     */
    private List<Long> fillIfComplete(SplitRoomViewRowDto room) {
        if (!room.isFilled()) {
            return List.of();
        }
        changeStatus(room, SplitRoomStatus.FULL);
        List<SplitOrderRowDto> orders = mapper.selectPlacedOrders(room.getId());
        notificationService.notifyNewOrder(orders.getFirst().id(), room.getStoreName(), room.getProducts().size());
        for (SplitOrderRowDto order : orders) {
            notificationService.notify(order.customerId(), NotificationType.STATUS_CHANGED, "소분 방이 다 찼어요",
                    "'" + room.getTitle() + "' 방의 수량이 모두 모였어요. 쇼퍼가 주문을 수락하면 알려 드릴게요.", order.id());
        }
        return orders.stream().map(SplitOrderRowDto::customerId).toList();
    }

    private void changeStatus(SplitRoomRowDto room, SplitRoomStatus next) {
        if (mapper.changeStatus(room.getId(), room.getStatus(), next) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
    }

    private void cancelMyOrder(AuthUser user, SplitRoomViewRowDto room, OrderCancelReason reason) {
        cancelOrder(room.getMyOrderId(), reason, user.id());
        OrderStatusNotice notice = OrderStatusNotice.of(OrderStatus.CANCELED);
        notificationService.notify(user.id(), NotificationType.STATUS_CHANGED, notice.title(), notice.body(),
                room.getMyOrderId());
    }

    /** 전액 환불하고 이력을 남긴다. changedBy 가 null 이면 자동 취소다. */
    private void cancelOrder(long orderId, OrderCancelReason reason, Long changedBy) {
        if (mapper.cancelOrder(orderId, reason) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        placer.insertStatusHistory(orderId, OrderStatus.CANCELED, changedBy);
    }

    @Override
    public void lockRoom(long roomId) {
        mapper.lockRoom(roomId);
    }

    @Override
    public boolean changeStatus(long roomId, SplitRoomStatus expected, SplitRoomStatus next) {
        return mapper.changeStatus(roomId, expected, next) > 0;
    }

    @Override
    public List<Long> memberIds(long roomId) {
        return mapper.selectMemberIds(roomId);
    }

    private SplitRoomDto toDto(AuthUser user, SplitRoomViewRowDto room) {
        return SplitRoomDto.of(room, user.id(), placer.loadSettings().appliedDeliveryFee());
    }
}
