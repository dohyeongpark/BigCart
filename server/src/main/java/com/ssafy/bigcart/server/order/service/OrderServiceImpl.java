package com.ssafy.bigcart.server.order.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.member.domain.NameMasker;
import com.ssafy.bigcart.server.notification.service.NotificationService;
import com.ssafy.bigcart.server.order.domain.DeliveryAvailability;
import com.ssafy.bigcart.server.order.domain.DeliveryProgress;
import com.ssafy.bigcart.server.order.domain.DeliverySchedule;
import com.ssafy.bigcart.server.order.domain.OrderLine;
import com.ssafy.bigcart.server.order.domain.OrderStateMachine;
import com.ssafy.bigcart.server.order.domain.OrderStatus;
import com.ssafy.bigcart.server.order.domain.PriceQuote;
import com.ssafy.bigcart.server.order.dto.CreateOrderRequestDto;
import com.ssafy.bigcart.server.order.dto.CreateOrderResponseDto;
import com.ssafy.bigcart.server.order.dto.DeliveryDateDto;
import com.ssafy.bigcart.server.order.dto.NewOrderDto;
import com.ssafy.bigcart.server.order.dto.OrderDeliveryDto;
import com.ssafy.bigcart.server.order.dto.OrderDeliveryRowDto;
import com.ssafy.bigcart.server.order.dto.OrderDeliveryStopDto;
import com.ssafy.bigcart.server.order.dto.OrderDetailDto;
import com.ssafy.bigcart.server.order.dto.OrderItemRequestDto;
import com.ssafy.bigcart.server.order.dto.OrderRowDto;
import com.ssafy.bigcart.server.order.dto.OrderStoreRowDto;
import com.ssafy.bigcart.server.order.dto.OrderSummaryDto;
import com.ssafy.bigcart.server.order.dto.QuoteRequestDto;
import com.ssafy.bigcart.server.order.dto.QuoteResponseDto;
import com.ssafy.bigcart.server.order.mapper.OrderMapper;
import com.ssafy.bigcart.server.product.dto.ProductDto;
import com.ssafy.bigcart.server.product.service.ProductServiceImpl;
import com.ssafy.bigcart.server.shopper.service.ShopperLocationService;
import com.ssafy.bigcart.server.stamp.domain.StampGrade;
import com.ssafy.bigcart.server.stamp.service.StampService;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrderServiceImpl implements OrderService {

    /** 수령 방식은 문 앞 배송 하나뿐이다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거 */
    private static final String RECEIVE_TYPE_DELIVERY = "DELIVERY";

    private final OrderMapper mapper;
    private final OrderPlacer placer;
    private final NotificationService notificationService;
    private final StampService stampService;
    private final ShopperLocationService shopperLocationService;
    private final Clock clock;

    public OrderServiceImpl(OrderMapper mapper, OrderPlacer placer,
                            NotificationService notificationService, StampService stampService,
                            ShopperLocationService shopperLocationService, Clock clock) {
        this.mapper = mapper;
        this.placer = placer;
        this.notificationService = notificationService;
        this.stampService = stampService;
        this.shopperLocationService = shopperLocationService;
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
        OrderStoreRowDto store = placer.loadStore(request.storeId());
        List<OrderLine> lines = loadLines(request.items());
        long orderId = placer.place(new NewOrderDto(user.id(), store, lines, request.address(),
                request.latitude(), request.longitude(), request.requestNote(),
                request.deliveryDate(), chosenTime(request.deliveryDate(), request.deliveryTime()), null));
        notificationService.notifyOrderStatus(orderId, OrderStatus.PLACED);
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
    public List<OrderSummaryDto> getMyOrders(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        return mapper.selectOrdersByCustomer(user.id()).stream()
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
        notificationService.notifyOrderStatus(orderId, OrderStatus.CANCELED);
        notificationService.refreshAvailableOrders(orderId);
        return detail(mapper.selectOrder(orderId, false));
    }

    // ---- 공통 ----

    /**
     * 요청 품목을 DB 상품 값으로 채운다. 클라이언트가 보낸 가격·이름은 쓰지 않는다.
     * 없는 상품이나 주문할 수 없는 카테고리(푸드코트)가 하나라도 있으면 INVALID_INPUT.
     */
    private List<OrderLine> loadLines(List<OrderItemRequestDto> items) {
        Set<Long> ids = items.stream().map(OrderItemRequestDto::productId).collect(Collectors.toSet());
        Map<Long, ProductDto> products = mapper
                .selectOrderableProducts(ids, ProductServiceImpl.EXCLUDED_CATEGORIES).stream()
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
     * lock 이면 트랜잭션이 끝날 때까지 주문 행을 잠근다.
     */
    private OrderRowDto loadOwnedOrder(AuthUser user, long orderId, boolean lock) {
        OrderRowDto order = mapper.selectOrder(orderId, lock);
        if (order == null || order.getCustomerId() != user.id()) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "주문을 찾을 수 없어요.");
        }
        return order;
    }

    private OrderDetailDto detail(OrderRowDto o) {
        return new OrderDetailDto(o.getId(), o.getStoreName(), o.getStatus(), RECEIVE_TYPE_DELIVERY,
                o.getShopperName(), o.getShopperPhone(), mapper.selectItems(o.getId()),
                o.getItemAmount(), o.getFee(), o.getDeliveryFee(), o.getRefundAmount(), o.currentAmount(),
                o.getAddress(), null, o.getCreatedAt(), o.getRequestNote(), o.getApprovedAmount(),
                mapper.selectHistory(o.getId()), o.getDeliveryDate(), o.getDeliveryTime(), o.getSplitRoom(),
                delivery(o));
    }

    /**
     * 배송 중인 주문의 배달 현황. 그 밖의 상태는 null.
     * 소분 주문은 쇼퍼 화면과 같은 순서(매장에서 가까운 순, 같으면 주문 번호 순)로 배달한다고 보고,
     * 나보다 먼저 받는 고객까지만 길에 넣는다.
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
        List<OrderDeliveryStopDto> stopsBeforeMe = IntStream.range(0, mine)
                .mapToObj(i -> {
                    OrderDeliveryRowDto r = route.get(i);
                    return new OrderDeliveryStopDto(NameMasker.displayName(r.getCustomerNickname(), r.getCustomerName()),
                            r.getCustomerProfileImageUrl(), progress.stopPercents().get(i),
                            r.getSecondsSinceDelivered() != null);
                })
                .toList();
        return new OrderDeliveryDto(progress.shopperPercent(), progress.estimated(),
                me.getShopperProfileImageUrl(), me.getCustomerProfileImageUrl(), stopsBeforeMe);
    }
}
