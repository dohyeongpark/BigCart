package com.bigcart.server.order.service;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.member.service.MemberService;
import com.bigcart.server.order.domain.DeliveryAvailability;
import com.bigcart.server.order.domain.DeliveryRangeChecker;
import com.bigcart.server.order.domain.OrderLine;
import com.bigcart.server.order.domain.OrderStatus;
import com.bigcart.server.order.domain.PriceCalculator;
import com.bigcart.server.order.domain.PriceItem;
import com.bigcart.server.order.domain.PriceQuote;
import com.bigcart.server.order.domain.PriceSettings;
import com.bigcart.server.order.dto.NewOrderDto;
import com.bigcart.server.order.dto.OrderInsertDto;
import com.bigcart.server.order.dto.OrderStoreRowDto;
import com.bigcart.server.order.mapper.OrderMapper;
import com.bigcart.server.setting.SettingKey;
import com.bigcart.server.setting.service.SettingService;
import com.bigcart.server.stamp.domain.StampGrade;
import com.bigcart.server.stamp.service.StampService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 견적 계산과 주문 저장. 일반 주문과 소분 주문이 같은 금액·배송 범위 규칙을 쓰도록 한곳에 둔다.
 * 트랜잭션은 부르는 서비스가 연다.
 */
@Component
public class OrderPlacer {

    private final OrderMapper mapper;
    private final SettingService settingService;
    private final StampService stampService;
    private final MemberService memberService;
    private final PriceCalculator priceCalculator = new PriceCalculator();
    private final DeliveryRangeChecker deliveryRangeChecker = new DeliveryRangeChecker();

    public OrderPlacer(OrderMapper mapper, SettingService settingService, StampService stampService,
                       MemberService memberService) {
        this.mapper = mapper;
        this.settingService = settingService;
        this.stampService = stampService;
        this.memberService = memberService;
    }

    /**
     * 주문이나 소분 방을 저장하기 직전에 부른다. 그사이 탈퇴한 고객이면 UNAUTHORIZED.
     * 로그인 확인을 지난 요청이 탈퇴 처리와 겹쳐도 탈퇴한 회원의 주문·방이 생기지 않게 한다(MemberService.requireNotWithdrawn).
     * 저장할 때 외래 키가 거는 것과 같은 회원 행 공유 잠금이라 잠그는 순서는 그대로다.
     */
    public void requireActiveCustomer(long customerId) {
        memberService.requireNotWithdrawn(customerId);
    }

    public OrderStoreRowDto loadStore(long storeId) {
        OrderStoreRowDto store = mapper.selectStore(storeId);
        if (store == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "매장을 찾을 수 없어요.");
        }
        return store;
    }

    public DeliveryAvailability checkDelivery(OrderStoreRowDto store, double latitude, double longitude) {
        try {
            return deliveryRangeChecker.check(store.getLat().doubleValue(), store.getLng().doubleValue(),
                    store.getDeliveryRadiusKm(), latitude, longitude);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "배송지 위치 값이 올바르지 않아요.");
        }
    }

    public PriceQuote price(List<OrderLine> lines, StampGrade grade) {
        List<PriceItem> items = lines.stream().map(l -> new PriceItem(l.unitPrice(), l.quantity())).toList();
        return priceCalculator.quote(items, grade.discountRate(), loadSettings());
    }

    /** app_setting 의 금액 설정값. 빠져 있으면 서버 설정 오류다. */
    public PriceSettings loadSettings() {
        Map<String, String> values = new HashMap<>();
        for (String key : List.of(SettingKey.FEE_RATE, SettingKey.DELIVERY_FEE,
                SettingKey.SURCHARGE_FEE, SettingKey.SURCHARGE_ON)) {
            String value = settingService.findValue(key);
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

    /**
     * 주문, 품목, 접수(PLACED) 이력을 저장하고 주문 번호를 돌려준다. 배송지가 매장 반경 밖이면 OUT_OF_DELIVERY_RANGE.
     * 모의 결제라 결제 예정 금액을 그대로 승인한 것으로 본다. 알림은 부르는 쪽이 보낸다.
     * 고객이 본 금액(expectedAmount)이 있는데 계산한 금액과 다르면 저장하지 않고 ORDER_AMOUNT_CHANGED.
     * 같은 고객이 같은 clientOrderKey 로 이미 주문했으면 insertOrder 가 DuplicateKeyException 을 던진다(저장된 것은 없다).
     */
    public long place(NewOrderDto order) {
        DeliveryAvailability availability = checkDelivery(order.store(), order.latitude(), order.longitude());
        if (!availability.available()) {
            throw new BusinessException(ErrorCode.OUT_OF_DELIVERY_RANGE, availability.reason());
        }
        PriceQuote price = price(order.lines(), stampService.gradeOf(order.customerId()));
        if (order.expectedAmount() != null && order.expectedAmount() != price.approvedAmount()) {
            throw new BusinessException(ErrorCode.ORDER_AMOUNT_CHANGED);
        }

        OrderInsertDto row = new OrderInsertDto();
        row.setCustomerId(order.customerId());
        row.setStoreId(order.store().getId());
        row.setSplitRoomId(order.splitRoomId());
        row.setClientOrderKey(order.clientOrderKey());
        row.setAddress(order.address().trim());
        row.setAddressLat(order.latitude());
        row.setAddressLng(order.longitude());
        row.setRequestNote(order.requestNote() == null || order.requestNote().isBlank()
                ? null : order.requestNote().trim());
        row.setDeliveryDate(order.deliveryDate());
        row.setDeliveryTime(order.deliveryTime());
        row.setFeeRate(price.feeRate());
        row.setDiscountRate(price.discountRate());
        row.setSurchargeApplied(price.surchargeApplied());
        row.setItemAmount(price.itemAmount());
        row.setFee(price.fee());
        row.setDeliveryFee(price.deliveryFee());
        row.setApprovedAmount(price.approvedAmount());

        // 배달 완료(doorDelivered)처럼 상품, 고객 순서로 잠근다. 주문부터 저장하면 외래 키가 고객을 먼저 잠가 서로 기다리게 된다.
        mapper.lockProducts(order.lines().stream().map(OrderLine::productId).toList());
        requireActiveCustomer(order.customerId());
        mapper.insertOrder(row);

        long orderId = row.getId();
        for (OrderLine line : order.lines()) {
            mapper.insertItem(orderId, line.productId(), line.productName(), line.quantity(), line.unitPrice());
        }
        mapper.insertStatusHistory(orderId, OrderStatus.PLACED.name(), order.customerId());
        return orderId;
    }

    /**
     * 주문 품목을 새 목록으로 넣기 전에 상품 행을 id 순서로 잠근다.
     * 소분 수량 수정이 외래 키보다 먼저 잠가 배달 완료와 엇갈리지 않게 한다.
     */
    public void lockProducts(List<OrderLine> lines) {
        mapper.lockProducts(lines.stream().map(OrderLine::productId).toList());
    }

    /** 주문 품목 한 줄을 넣는다. 소분 수량 수정이 지운 뒤 다시 넣을 때 쓴다. */
    public void insertItem(long orderId, OrderLine line) {
        mapper.insertItem(orderId, line.productId(), line.productName(), line.quantity(), line.unitPrice());
    }

    /** 주문 상태 이력 한 줄. 소분 취소가 고객 주문과 같은 표에 남긴다. */
    public void insertStatusHistory(long orderId, OrderStatus status, Long changedBy) {
        mapper.insertStatusHistory(orderId, status.name(), changedBy);
    }
}
