package com.ssafy.bigcart.server.order.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.notification.service.NotificationService;
import com.ssafy.bigcart.server.order.domain.DeliveryAvailability;
import com.ssafy.bigcart.server.order.domain.DeliveryRangeChecker;
import com.ssafy.bigcart.server.order.domain.DeliverySchedule;
import com.ssafy.bigcart.server.order.domain.DeliverySlot;
import com.ssafy.bigcart.server.order.domain.DeliveryWindow;
import com.ssafy.bigcart.server.order.domain.OrderStateMachine;
import com.ssafy.bigcart.server.order.domain.OrderStatus;
import com.ssafy.bigcart.server.order.domain.PriceCalculator;
import com.ssafy.bigcart.server.order.domain.PriceItem;
import com.ssafy.bigcart.server.order.domain.PriceQuote;
import com.ssafy.bigcart.server.order.domain.PriceSettings;
import com.ssafy.bigcart.server.order.dto.CreateOrderRequestDto;
import com.ssafy.bigcart.server.order.dto.CreateOrderResponseDto;
import com.ssafy.bigcart.server.order.dto.DeliveryDateDto;
import com.ssafy.bigcart.server.order.dto.DeliverySlotDto;
import com.ssafy.bigcart.server.order.dto.OrderDetailDto;
import com.ssafy.bigcart.server.order.dto.OrderInsertDto;
import com.ssafy.bigcart.server.order.dto.OrderItemRequestDto;
import com.ssafy.bigcart.server.order.dto.OrderRowDto;
import com.ssafy.bigcart.server.order.dto.OrderStoreRowDto;
import com.ssafy.bigcart.server.order.dto.OrderSummaryDto;
import com.ssafy.bigcart.server.order.dto.QuoteRequestDto;
import com.ssafy.bigcart.server.order.dto.QuoteResponseDto;
import com.ssafy.bigcart.server.order.mapper.OrderMapper;
import com.ssafy.bigcart.server.product.dto.ProductDto;
import com.ssafy.bigcart.server.product.service.ProductServiceImpl;
import com.ssafy.bigcart.server.setting.SettingKey;
import com.ssafy.bigcart.server.setting.mapper.AppSettingMapper;
import com.ssafy.bigcart.server.stamp.domain.StampGrade;
import com.ssafy.bigcart.server.stamp.service.StampService;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class OrderServiceImpl implements OrderService {

    /** 수령 방식은 문 앞 배송 하나뿐이다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거 */
    private static final String RECEIVE_TYPE_DELIVERY = "DELIVERY";

    private final OrderMapper mapper;
    private final AppSettingMapper settingMapper;
    private final NotificationService notificationService;
    private final StampService stampService;
    private final Clock clock;
    private final PriceCalculator priceCalculator = new PriceCalculator();
    private final DeliveryRangeChecker deliveryRangeChecker = new DeliveryRangeChecker();

    public OrderServiceImpl(OrderMapper mapper, AppSettingMapper settingMapper,
                            NotificationService notificationService, StampService stampService, Clock clock) {
        this.mapper = mapper;
        this.settingMapper = settingMapper;
        this.notificationService = notificationService;
        this.stampService = stampService;
        this.clock = clock;
    }

    // ---- 견적 · 주문 ----

    @Override
    @Transactional(readOnly = true)
    public QuoteResponseDto quote(AuthUser user, QuoteRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        OrderStoreRowDto store = loadStore(request.storeId());
        Priced priced = price(user.id(), request.items());

        // 배송지 좌표가 아직 없으면(주소 입력 전) 거리 판정을 하지 않고 금액만 준다.
        DeliveryAvailability delivery = request.latitude() == null || request.longitude() == null
                ? null
                : checkDelivery(store, request.latitude(), request.longitude());
        boolean available = delivery == null || delivery.available();
        PriceQuote q = priced.quote();
        return new QuoteResponseDto(q.itemAmount(), q.fee(), q.deliveryFee(), q.approvedAmount(),
                available, available ? null : delivery.reason(),
                priced.grade().name(), priced.grade().discountPercent());
    }

    @Override
    public List<DeliveryDateDto> getDeliverySlots(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        LocalDateTime now = LocalDateTime.now(clock);
        return DeliverySchedule.openDates(now).stream()
                .map(date -> new DeliveryDateDto(date, Arrays.stream(DeliverySlot.values())
                        .map(slot -> new DeliverySlotDto(slot.id(), slot.start().toString(), slot.end().toString(),
                                new DeliveryWindow(date, slot).isClosed(now)))
                        .toList()))
                .toList();
    }

    @Override
    public CreateOrderResponseDto createOrder(AuthUser user, CreateOrderRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        OrderStoreRowDto store = loadStore(request.storeId());
        DeliveryAvailability delivery = checkDelivery(store, request.latitude(), request.longitude());
        if (!delivery.available()) {
            throw new BusinessException(ErrorCode.OUT_OF_DELIVERY_RANGE, delivery.reason());
        }
        DeliverySlot slot = chosenSlot(request.deliveryDate(), request.slotId());
        Priced priced = price(user.id(), request.items());
        PriceQuote q = priced.quote();

        // 모의 결제: 결제 예정 금액을 그대로 승인한 것으로 보고 저장한다.
        OrderInsertDto order = new OrderInsertDto();
        order.setCustomerId(user.id());
        order.setStoreId(store.getId());
        order.setAddress(request.address().trim());
        order.setAddressLat(request.latitude());
        order.setAddressLng(request.longitude());
        order.setRequestNote(request.requestNote() == null || request.requestNote().isBlank()
                ? null : request.requestNote().trim());
        order.setDeliveryDate(request.deliveryDate());
        order.setDeliverySlot(slot == null ? null : slot.id());
        order.setFeeRate(q.feeRate());
        order.setDiscountRate(q.discountRate());
        order.setSurchargeApplied(q.surchargeApplied());
        order.setItemAmount(q.itemAmount());
        order.setFee(q.fee());
        order.setDeliveryFee(q.deliveryFee());
        order.setApprovedAmount(q.approvedAmount());
        mapper.insertOrder(order);
        long orderId = order.getId();

        // 상품명·단가는 주문 시점 값을 복사해 둔다.
        for (OrderItemRequestDto item : request.items()) {
            ProductDto p = priced.products().get(item.productId());
            mapper.insertItem(orderId, p.getId(), p.getName(), item.quantity(), p.getPrice());
        }
        mapper.insertStatusHistory(orderId, OrderStatus.PLACED.name(), user.id());
        notificationService.notifyNewOrder(orderId, store.getName(), request.items().size());
        return new CreateOrderResponseDto(orderId);
    }

    /** 고객이 고른 시간대. 날짜와 시간대를 둘 다 보내지 않았으면 null. */
    private DeliverySlot chosenSlot(LocalDate date, String slotId) {
        if (date == null && slotId == null) {
            return null;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        DeliverySlot slot = DeliverySlot.find(slotId).orElse(null);
        if (slot == null || date == null || !DeliverySchedule.isDeliveryDate(date, now)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "배송 날짜와 시간대를 다시 골라 주세요.");
        }
        if (new DeliveryWindow(date, slot).isClosed(now)) {
            throw new BusinessException(ErrorCode.DELIVERY_SLOT_CLOSED);
        }
        return slot;
    }

    // ---- 조회 ----

    @Override
    @Transactional(readOnly = true)
    public List<OrderSummaryDto> getMyOrders(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        return mapper.selectOrdersByCustomer(user.id()).stream()
                .map(o -> new OrderSummaryDto(o.getId(), o.getStoreName(), o.getStatus(), o.currentAmount(),
                        o.getCreatedAt(), o.getItemCount(), o.getRefundAmount(),
                        o.getDeliveryDate(), o.getDeliverySlot()))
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

    /** DB 상품 값으로 계산한 견적, 계산에 쓴 상품(id → 상품), 할인에 쓴 고객 등급. */
    private record Priced(PriceQuote quote, Map<Long, ProductDto> products, StampGrade grade) {
    }

    /**
     * 요청 품목을 DB 상품 값으로 계산한다. 클라이언트가 보낸 가격·이름은 쓰지 않는다.
     * 없는 상품이나 주문할 수 없는 카테고리(푸드코트)가 하나라도 있으면 INVALID_INPUT.
     * 수수료 할인은 지금 고객의 Stamp 등급으로 정하고, 주문에는 orders.discount_rate 로 남는다.
     */
    private Priced price(long customerId, List<OrderItemRequestDto> items) {
        Set<Long> ids = items.stream().map(OrderItemRequestDto::productId).collect(Collectors.toSet());
        Map<Long, ProductDto> products = mapper
                .selectOrderableProducts(ids, ProductServiceImpl.EXCLUDED_CATEGORIES).stream()
                .collect(Collectors.toMap(ProductDto::getId, Function.identity()));
        if (products.size() != ids.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "주문할 수 없는 상품이 있어요. 장바구니를 확인해 주세요.");
        }
        List<PriceItem> priceItems = items.stream()
                .map(i -> new PriceItem(products.get(i.productId()).getPrice(), i.quantity()))
                .toList();
        StampGrade grade = stampService.gradeOf(customerId);
        return new Priced(priceCalculator.quote(priceItems, grade.discountRate(), loadSettings()), products, grade);
    }

    /** app_setting 의 금액 설정값. 빠져 있으면 서버 설정 오류다. */
    private PriceSettings loadSettings() {
        Map<String, String> values = new HashMap<>();
        for (String key : List.of(SettingKey.FEE_RATE, SettingKey.DELIVERY_FEE,
                SettingKey.SURCHARGE_FEE, SettingKey.SURCHARGE_ON)) {
            String value = settingMapper.selectValue(key);
            if (value != null) {
                values.put(key, value);
            }
        }
        try {
            return PriceSettings.from(values);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("app_setting 금액 설정값이 잘못됐습니다", e);
        }
    }

    private OrderStoreRowDto loadStore(long storeId) {
        OrderStoreRowDto store = mapper.selectStore(storeId);
        if (store == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "매장을 찾을 수 없어요.");
        }
        return store;
    }

    private DeliveryAvailability checkDelivery(OrderStoreRowDto store, double latitude, double longitude) {
        try {
            return deliveryRangeChecker.check(store.getLat().doubleValue(), store.getLng().doubleValue(),
                    store.getDeliveryRadiusKm(), latitude, longitude);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "배송지 위치 값이 올바르지 않아요.");
        }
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
                mapper.selectHistory(o.getId()), o.getDeliveryDate(), o.getDeliverySlot());
    }
}
