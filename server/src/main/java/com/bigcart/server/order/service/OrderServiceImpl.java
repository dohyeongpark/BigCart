package com.bigcart.server.order.service;

import com.bigcart.server.cart.service.CartService;
import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.member.domain.NameMasker;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.service.NotificationService;
import com.bigcart.server.order.domain.DeliveryAvailability;
import com.bigcart.server.order.domain.DeliveryProgress;
import com.bigcart.server.order.domain.DeliverySchedule;
import com.bigcart.server.order.domain.OrderItemStatus;
import com.bigcart.server.order.domain.OrderLine;
import com.bigcart.server.order.domain.OrderStateMachine;
import com.bigcart.server.order.domain.OrderStatus;
import com.bigcart.server.order.domain.OrderStatusNotice;
import com.bigcart.server.order.domain.PriceQuote;
import com.bigcart.server.order.dto.CreateOrderRequestDto;
import com.bigcart.server.order.dto.CreateOrderResponseDto;
import com.bigcart.server.order.dto.DeliveryDateDto;
import com.bigcart.server.order.dto.NewOrderDto;
import com.bigcart.server.order.dto.OrderDeliveryDto;
import com.bigcart.server.order.dto.OrderDeliveryRowDto;
import com.bigcart.server.order.dto.OrderDetailDto;
import com.bigcart.server.order.dto.OrderItemDto;
import com.bigcart.server.order.dto.OrderItemRequestDto;
import com.bigcart.server.order.dto.OrderRowDto;
import com.bigcart.server.order.dto.OrderStoreRowDto;
import com.bigcart.server.order.dto.OrderSummaryDto;
import com.bigcart.server.order.dto.QuoteRequestDto;
import com.bigcart.server.order.dto.QuoteResponseDto;
import com.bigcart.server.order.mapper.OrderMapper;
import com.bigcart.server.product.domain.ProductVisibility;
import com.bigcart.server.product.dto.ProductDto;
import com.bigcart.server.review.dto.ReviewWriteWindowDto;
import com.bigcart.server.review.service.ReviewService;
import com.bigcart.server.shopper.service.ShopperLocationService;
import com.bigcart.server.stamp.domain.StampGrade;
import com.bigcart.server.stamp.service.StampService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrderServiceImpl implements OrderService {

    /** 수령 방식은 문 앞 배송 하나뿐이다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거 */
    private static final String RECEIVE_TYPE_DELIVERY = "DELIVERY";

    /** 주문 목록을 한 번에 주는 건수. */
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;

    private final OrderMapper mapper;
    private final OrderPlacer placer;
    private final NotificationService notificationService;
    private final StampService stampService;
    private final ShopperLocationService shopperLocationService;
    private final ReviewService reviewService;
    private final CartService cartService;
    private final Clock clock;

    public OrderServiceImpl(OrderMapper mapper, OrderPlacer placer,
                            NotificationService notificationService, StampService stampService,
                            ShopperLocationService shopperLocationService, ReviewService reviewService,
                            CartService cartService, Clock clock) {
        this.mapper = mapper;
        this.placer = placer;
        this.notificationService = notificationService;
        this.stampService = stampService;
        this.shopperLocationService = shopperLocationService;
        this.reviewService = reviewService;
        this.cartService = cartService;
        this.clock = clock;
    }

    // ---- 견적 · 주문 ----

    @Override
    @Transactional(readOnly = true)
    public QuoteResponseDto quote(AuthUser user, QuoteRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        OrderStoreRowDto store = placer.loadStore(request.storeId());
        StampGrade grade = stampService.gradeOf(user.id());
        PriceQuote q = placer.price(loadLines(request.items()), grade);

        // 배송지 좌표가 아직 없으면(주소 입력 전) 거리 판정을 하지 않고 금액만 준다.
        DeliveryAvailability delivery = request.latitude() == null || request.longitude() == null
                ? null
                : placer.checkDelivery(store, request.latitude(), request.longitude());
        boolean available = delivery == null || delivery.available();
        return new QuoteResponseDto(q.itemAmount(), q.fee(), q.deliveryFee(), q.approvedAmount(),
                available, available ? null : delivery.reason(), grade.name(), grade.discountPercent());
    }

    @Override
    public List<DeliveryDateDto> getDeliverySlots(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        LocalDateTime now = LocalDateTime.now(clock);
        return DeliverySchedule.openDates(now).stream()
                .map(date -> new DeliveryDateDto(date, DeliverySchedule.openTimes(date, now)))
                .toList();
    }

    @Override
    public CreateOrderResponseDto createOrder(AuthUser user, CreateOrderRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        String clientOrderKey = request.clientOrderKey() == null || request.clientOrderKey().isBlank()
                ? null : request.clientOrderKey();
        // 응답을 못 받은 앱이 같은 주문을 다시 보낸 경우다. 그 사이 가격이나 배송 시간이 바뀌었어도 처음 만든 주문을 알려 준다.
        if (clientOrderKey != null) {
            Long existing = mapper.selectOrderIdByClientKey(user.id(), clientOrderKey, false);
            if (existing != null) {
                return new CreateOrderResponseDto(existing);
            }
        }
        OrderStoreRowDto store = placer.loadStore(request.storeId());
        List<OrderLine> lines = loadLines(request.items());
        long orderId;
        try {
            orderId = placer.place(new NewOrderDto(user.id(), store, lines, request.address(),
                    request.latitude(), request.longitude(), request.requestNote(),
                    request.deliveryDate(), chosenTime(request.deliveryDate(), request.deliveryTime()), null,
                    request.expectedAmount(), clientOrderKey));
        } catch (DuplicateKeyException e) {
            // 같은 키의 요청 둘이 동시에 와서 위 조회를 둘 다 지나친 경우. 먼저 저장된 주문을 돌려준다.
            // orders 의 UNIQUE 는 uk_orders_client_key 하나이고, 중복으로 실패한 INSERT 는 아무것도 남기지 않는다.
            Long existing = clientOrderKey == null
                    ? null : mapper.selectOrderIdByClientKey(user.id(), clientOrderKey, true);
            if (existing == null) {
                throw e;
            }
            return new CreateOrderResponseDto(existing);
        }
        // 일반 주문은 앱이 장바구니에서 만든다. 주문한 상품을 같은 트랜잭션에서 장바구니에서 빼서, 앱이 따로 지우지 못해도
        // (주문 직후 앱 삭제, 다른 기기) 주문한 상품이 장바구니에 남지 않게 한다. 소분 주문은 장바구니를 거치지 않아 빼지 않는다.
        // 잠금은 place 가 잡은 상품 → 회원 다음에 장바구니 행이라 장바구니 담기(CartServiceImpl.setQuantity)와 순서가 같다.
        cartService.removeOrdered(user.id(), lines.stream().map(OrderLine::productId).collect(Collectors.toSet()));
        notifyCustomerStatus(user.id(), orderId, OrderStatus.PLACED);
        notificationService.notifyNewOrder(orderId, store.getName(), lines.size());
        return new CreateOrderResponseDto(orderId);
    }

    /** 고객이 고른 희망 배송 시간. 날짜와 시간을 둘 다 보내지 않았으면 null. */
    private LocalTime chosenTime(LocalDate date, LocalTime time) {
        if (date == null && time == null) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (date == null || time == null
                || !DeliverySchedule.isDeliveryDate(date, now) || !DeliverySchedule.isDeliveryTime(time)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "배송 날짜와 시간을 다시 골라 주세요.");
        }
        if (DeliverySchedule.isTooSoon(date, time, now)) {
            throw new BusinessException(ErrorCode.DELIVERY_SLOT_CLOSED);
        }
        return time;
    }

    // ---- 조회 ----

    @Override
    @Transactional(readOnly = true)
    public List<OrderSummaryDto> getMyOrders(AuthUser user, Integer size, Long beforeId) {
        user.requireRole(Role.CUSTOMER);
        if (size != null && size < 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "size 는 1 이상이어야 해요.");
        }
        int limit = size == null ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        return mapper.selectOrdersByCustomer(user.id(), beforeId, limit).stream()
                .map(o -> new OrderSummaryDto(o.getId(), o.getStoreName(), o.getStatus(), o.currentAmount(),
                        o.getCreatedAt(), o.getItemCount(), o.getRefundAmount(),
                        o.getDeliveryDate(), o.getDeliveryTime(), o.getSplitRoom()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public OrderDetailDto getOrder(AuthUser user, long orderId) {
        user.requireRole(Role.CUSTOMER);
        return detail(loadOwnedOrder(user, orderId, false));
    }

    // ---- 취소 ----

    @Override
    public OrderDetailDto cancel(AuthUser user, long orderId) {
        user.requireRole(Role.CUSTOMER);
        OrderRowDto order = loadOwnedOrder(user, orderId, true);
        // 소분 주문은 모집 중에 방에서 나가는 것으로만 취소한다.
        if (order.getSplitRoom() != null) {
            throw new BusinessException(ErrorCode.ORDER_NOT_CANCELABLE);
        }
        try {
            OrderStateMachine.cancelByCustomer(OrderStatus.valueOf(order.getStatus()));
        } catch (IllegalStateException e) {
            throw new BusinessException(ErrorCode.ORDER_NOT_CANCELABLE);
        }
        // 행을 잠갔지만 조건부 UPDATE 로 한 번 더 막는다: 같은 순간 쇼퍼가 수락했으면 0행이다.
        if (mapper.cancelByCustomer(orderId) == 0) {
            throw new BusinessException(ErrorCode.ORDER_NOT_CANCELABLE);
        }
        mapper.insertStatusHistory(orderId, OrderStatus.CANCELED.name(), user.id());
        notifyCustomerStatus(user.id(), orderId, OrderStatus.CANCELED);
        notificationService.refreshAvailableOrders(orderId);
        return detail(mapper.selectOrder(orderId, false));
    }

    /** 고객에게 상태 알림을 맡긴다. 문구는 {@link OrderStatusNotice} 가 고르고, 알림은 제목·본문만 받는다. */
    private void notifyCustomerStatus(long customerId, long orderId, OrderStatus status) {
        OrderStatusNotice notice = OrderStatusNotice.of(status);
        notificationService.notify(customerId, NotificationType.STATUS_CHANGED, notice.title(), notice.body(), orderId);
    }

    // ---- 공통 ----

    /**
     * 요청 품목을 DB 상품 값으로 채운다. 클라이언트가 보낸 가격·이름은 쓰지 않는다.
     * 없는 상품이나 주문할 수 없는 카테고리(푸드코트)가 하나라도 있으면 INVALID_INPUT.
     * 품목이 장바구니 가짓수 상한(CartService.MAX_KINDS)보다 많으면 상품을 읽지 않고 ORDER_ITEM_LIMIT_EXCEEDED.
     */
    private List<OrderLine> loadLines(List<OrderItemRequestDto> items) {
        if (items.size() > CartService.MAX_KINDS) {
            throw new BusinessException(ErrorCode.ORDER_ITEM_LIMIT_EXCEEDED,
                    "한 번에 주문할 수 있는 상품은 " + CartService.MAX_KINDS + "가지까지예요.");
        }
        Set<Long> ids = items.stream().map(OrderItemRequestDto::productId).collect(Collectors.toSet());
        Map<Long, ProductDto> products = mapper
                .selectOrderableProducts(ids, ProductVisibility.EXCLUDED_CATEGORIES).stream()
                .collect(Collectors.toMap(ProductDto::getId, Function.identity()));
        if (products.size() != ids.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "주문할 수 없는 상품이 있어요. 장바구니를 확인해 주세요.");
        }
        return items.stream()
                .map(item -> {
                    ProductDto p = products.get(item.productId());
                    return new OrderLine(p.getId(), p.getName(), p.getPrice(), item.quantity());
                })
                .toList();
    }

    /**
     * 본인 주문만 돌려준다. 남의 주문은 있는지 없는지도 알 수 없게 NOT_FOUND 로 답한다.
     * lock 이면 트랜잭션이 끝날 때까지 주문 행을 잠근다. 남의 주문 번호로는 잠기지 않게 잠그지 않고 먼저 주인을 확인한다
     * (잠그는 조회에 고객 조건을 더해도 InnoDB 는 id 로 찾은 행을 잠근 뒤에 조건을 본다).
     */
    private OrderRowDto loadOwnedOrder(AuthUser user, long orderId, boolean lock) {
        OrderRowDto order = mapper.selectOrder(orderId, false);
        if (order == null || order.getCustomerId() != user.id()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "주문을 찾을 수 없어요.");
        }
        // 주문의 고객은 바뀌지 않으므로 잠근 뒤에 다시 비교하지 않는다. 잠금 읽기는 방금 커밋된 상태를 돌려준다.
        return lock ? mapper.selectOrder(orderId, true) : order;
    }

    private OrderDetailDto detail(OrderRowDto o) {
        // 쇼퍼 실명은 내보내지 않는다. 전화번호는 쇼퍼가 맡아 일하는 동안에만 준다(수령 완료·취소 뒤에는 주지 않는다).
        String shopperName = o.getShopperId() == null
                ? null : NameMasker.displayName(o.getShopperNickname(), o.getShopperName());
        String shopperPhone = OrderStatus.valueOf(o.getStatus()).isShopperWorking() ? o.getShopperPhone() : null;
        return new OrderDetailDto(o.getId(), o.getStoreName(), o.getStatus(), RECEIVE_TYPE_DELIVERY,
                shopperName, shopperPhone, itemsWithReviewWindow(o),
                o.getItemAmount(), o.getFee(), o.getDeliveryFee(), o.getRefundAmount(), o.currentAmount(),
                o.getAddress(), null, o.getCreatedAt(), o.getRequestNote(), o.getApprovedAmount(),
                mapper.selectHistory(o.getId()), o.getDeliveryDate(), o.getDeliveryTime(), o.getSplitRoom(),
                delivery(o));
    }

    /**
     * 주문 품목. 수령 완료한 주문이면 받은 품목(PICKED)마다 후기를 쓸 수 있는 마지막 날과 지금 쓸 수 있는지를 붙인다.
     * 기한 규칙은 후기 기능(ReviewService)이 정한다. 완료 시각이 없는 옛 주문은 주문한 시각부터 센다(후기를 쓸 때의 기준과 같다).
     */
    private List<OrderItemDto> itemsWithReviewWindow(OrderRowDto o) {
        List<OrderItemDto> items = mapper.selectItems(o.getId());
        if (OrderStatus.valueOf(o.getStatus()) != OrderStatus.COMPLETED) {
            return items;
        }
        ReviewWriteWindowDto window = reviewService.writeWindow(
                o.getCompletedAt() != null ? o.getCompletedAt() : o.getCreatedAt());
        return items.stream()
                .map(item -> OrderItemStatus.PICKED.name().equals(item.status())
                        ? item.withReviewWindow(window.until(), window.open())
                        : item)
                .toList();
    }

    /**
     * 배송 중인 주문의 배달 현황. 그 밖의 상태는 null.
     * 소분 주문은 쇼퍼 화면과 같은 순서(매장에서 가까운 순, 같으면 주문 번호 순)로 배달한다고 보고,
     * 나보다 먼저 받는 배송지까지만 길에 넣는다. 먼저 받는 고객이 누구인지는 주지 않고 남은 배송지 수만 준다.
     */
    private OrderDeliveryDto delivery(OrderRowDto o) {
        if (OrderStatus.valueOf(o.getStatus()) != OrderStatus.DELIVERING) {
            return null;
        }
        List<OrderDeliveryRowDto> departed = mapper.selectDeliveryRoute(o.getId()).stream()
                .sorted(Comparator.comparingInt(OrderDeliveryRowDto::distanceFromStoreM)
                        .thenComparingLong(OrderDeliveryRowDto::getOrderId))
                .toList();
        int mine = IntStream.range(0, departed.size())
                .filter(i -> departed.get(i).getOrderId() == o.getId()).findFirst().orElse(-1);
        if (mine < 0) {
            return null;
        }
        List<OrderDeliveryRowDto> route = departed.subList(0, mine + 1);
        OrderDeliveryRowDto me = route.getLast();
        DeliveryProgress.Result progress = DeliveryProgress.of(
                new DeliveryProgress.Point(me.getStoreLat(), me.getStoreLng()),
                route.stream()
                        .map(r -> new DeliveryProgress.Stop(
                                new DeliveryProgress.Point(r.getAddressLat(), r.getAddressLng()),
                                r.getSecondsSinceDelivered()))
                        .toList(),
                me.getSecondsSinceDeparted() == null ? 0 : me.getSecondsSinceDeparted(),
                shopperLocationService.lastFix(o.getShopperId()));
        int remainingStopsBeforeMe = (int) route.subList(0, mine).stream()
                .filter(r -> r.getSecondsSinceDelivered() == null).count();
        return new OrderDeliveryDto(progress.shopperPercent(), progress.estimated(),
                me.getShopperProfileImageUrl(), me.getCustomerProfileImageUrl(), remainingStopsBeforeMe);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasUnfinishedOrders(long userId) {
        return mapper.existsUnfinishedOrder(userId);
    }
}
