package com.ssafy.bigcart.server.shopper.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.notification.domain.NotificationType;
import com.ssafy.bigcart.server.notification.service.NotificationService;
import com.ssafy.bigcart.server.order.domain.DeliveryRangeChecker;
import com.ssafy.bigcart.server.order.domain.OrderItemStatus;
import com.ssafy.bigcart.server.order.domain.OrderStateMachine;
import com.ssafy.bigcart.server.order.domain.OrderStatus;
import com.ssafy.bigcart.server.order.domain.RefundCalculator;
import com.ssafy.bigcart.server.order.domain.RefundItem;
import com.ssafy.bigcart.server.order.domain.RefundResult;
import com.ssafy.bigcart.server.shopper.dto.ArriveRequestDto;
import com.ssafy.bigcart.server.shopper.dto.ReceiptAmountRequestDto;
import com.ssafy.bigcart.server.shopper.dto.ReceiptCheckDto;
import com.ssafy.bigcart.server.shopper.dto.ReceiptLineDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderDetailDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderItemDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderItemRowDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderRowDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderSummaryDto;
import com.ssafy.bigcart.server.shopper.mapper.ShopperOrderMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class ShopperOrderServiceImpl implements ShopperOrderService {

    private static final String MEMBERSHIP_APPROVED = "APPROVED";
    /** 수령 방식은 문 앞 배송 하나뿐이다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거 */
    private static final String RECEIVE_TYPE_DELIVERY = "DELIVERY";
    /** 업로드 파일을 내려주는 URL 접두어(시드의 /uploads/... 와 같은 형식). */
    private static final String UPLOAD_URL_PREFIX = "/uploads/";

    private final ShopperOrderMapper mapper;
    private final NotificationService notificationService;
    private final RefundCalculator refundCalculator = new RefundCalculator();
    /** 업로드 파일을 둘 폴더. 운영 컨테이너는 작업 폴더가 /app 이라 기본값이 /app/uploads 볼륨이 된다. */
    private final Path uploadDir;

    public ShopperOrderServiceImpl(ShopperOrderMapper mapper, NotificationService notificationService,
                                   @Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.mapper = mapper;
        this.notificationService = notificationService;
        this.uploadDir = Path.of(uploadDir);
    }

    // ---- 조회 ----

    @Override
    @Transactional(readOnly = true)
    public List<ShopperOrderSummaryDto> getAvailableOrders(AuthUser user) {
        requireApprovedShopper(user);
        return mapper.selectAvailableOrders().stream().map(this::toSummary).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ShopperOrderSummaryDto> getMyOrders(AuthUser user) {
        requireApprovedShopper(user);
        return mapper.selectOrdersByShopper(user.id()).stream().map(this::toSummary).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ShopperOrderDetailDto getOrder(AuthUser user, long orderId) {
        requireApprovedShopper(user);
        loadOwnedOrder(user, orderId, false);
        return detail(orderId);
    }

    // ---- 수락 · 장보기 시작 ----

    @Override
    public ShopperOrderDetailDto accept(AuthUser user, long orderId) {
        requireApprovedShopper(user);
        ShopperOrderRowDto order = mapper.selectOrder(orderId, false);
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        OrderStatus current = OrderStatus.valueOf(order.getStatus());
        if (current != OrderStatus.PLACED && order.getShopperId() != null) {
            throw new BusinessException(ErrorCode.ORDER_ALREADY_ASSIGNED);
        }
        transition(() -> OrderStateMachine.accept(current));
        // 동시 수락: 조건부 UPDATE 가 0행이면 다른 쇼퍼가 먼저 수락한 것이다.
        if (mapper.assignShopper(orderId, user.id()) == 0) {
            throw new BusinessException(ErrorCode.ORDER_ALREADY_ASSIGNED);
        }
        mapper.insertStatusHistory(orderId, OrderStatus.ASSIGNED.name(), user.id());
        notificationService.notifyOrderStatus(orderId, OrderStatus.ASSIGNED);
        return detail(orderId);
    }

    @Override
    public ShopperOrderDetailDto arrive(AuthUser user, long orderId, ArriveRequestDto request) {
        requireApprovedShopper(user);
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        OrderStatus next = transition(() -> OrderStateMachine.startShopping(status(order)));
        if (!isInStoreRadius(order, request)) {
            throw new BusinessException(ErrorCode.NOT_AT_STORE);
        }
        changeStatus(orderId, status(order), next, user.id());
        notificationService.notifyOrderStatus(orderId, next);
        return detail(orderId);
    }

    // ---- 품목 처리 ----

    @Override
    public ShopperOrderDetailDto pick(AuthUser user, long orderId, long orderItemId) {
        requireApprovedShopper(user);
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        processItem(order, orderItemId, OrderItemStatus.PICKED);
        // 담을 때마다 알림함이 쌓이지 않게 화면 갱신용 FCM 만 보낸다.
        notificationService.refreshOrder(orderId, NotificationType.ITEM_PICKED);
        return detail(orderId);
    }

    @Override
    public ShopperOrderDetailDto soldOut(AuthUser user, long orderId, long orderItemId) {
        requireApprovedShopper(user);
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        processItem(order, orderItemId, OrderItemStatus.SOLD_OUT);

        List<ShopperOrderItemRowDto> items = mapper.selectItems(orderId);
        RefundResult refund = refundCalculator.calculate(order.getApprovedAmount(), toRefundItems(items));
        if (refund.allSoldOut()) {
            // 전 품목 품절: 같은 트랜잭션에서 자동 취소하고 수수료·배송비까지 전액 환불한다(O03).
            transition(() -> OrderStateMachine.autoCancelAllSoldOut(status(order), itemStatuses(items)));
            if (mapper.cancelAllSoldOut(orderId) == 0) {
                throw new BusinessException(ErrorCode.INVALID_STATUS);
            }
            mapper.insertStatusHistory(orderId, OrderStatus.CANCELED.name(), null);
            notificationService.notify(order.getCustomerId(), NotificationType.AUTO_CANCELED,
                    "주문이 취소됐어요", "모든 상품이 품절돼 주문이 취소됐어요 · 전액 환불돼요", orderId);
        } else {
            mapper.updateRefund(orderId, refund.refundAmount(), refund.finalAmount());
            ShopperOrderItemRowDto item = findItem(items, orderItemId);
            int itemRefund = item.getUnitPrice() * item.getQuantity();
            notificationService.notify(order.getCustomerId(), NotificationType.ITEM_SOLD_OUT, "품절된 상품이 있어요",
                    item.getProductName() + " x " + item.getQuantity() + " 상품이 품절돼 "
                            + won(itemRefund) + "원을 환불해 드려요.", orderId);
        }
        return detail(orderId);
    }

    // ---- 영수증 · 결제 ----

    /**
     * 영수증에서 확인한 품목 금액을 저장하고 다시 대조한다.
     * TODO(SCRUM-36): 영수증 사진 인식(POST .../receipt) 이 생기면 인식 결과와 합친다. 지금은 입력 금액만으로 대조한다.
     */
    @Override
    public ReceiptCheckDto correctReceiptAmount(AuthUser user, long orderId, ReceiptAmountRequestDto request) {
        requireApprovedShopper(user);
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        if (status(order) != OrderStatus.SHOPPING) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        ShopperOrderItemRowDto item = findItem(mapper.selectItems(orderId), request.orderItemId());
        if (OrderItemStatus.valueOf(item.getStatus()) != OrderItemStatus.PICKED) {
            throw new BusinessException(ErrorCode.INVALID_STATUS, "담은 품목만 영수증 금액을 입력할 수 있어요.");
        }
        mapper.updateItemReceiptPrice(orderId, item.getId(), request.amount());

        ReceiptCheckDto check = receiptCheck(mapper.selectItems(orderId));
        mapper.updateReceiptSummary(orderId, check.recognizedTotal(), check.matchedCount());
        return check;
    }

    /**
     * 결제 완료: 모든 품목을 처리했으면 PAID 로 바꾸고 최종 결제 금액을 확정한다.
     * TODO(SCRUM-36): 영수증 대조가 생기면 불일치일 때 RECEIPT_MISMATCH 로 막는다. 지금은 대조 결과를 보지 않는다.
     */
    @Override
    public ShopperOrderDetailDto pay(AuthUser user, long orderId) {
        requireApprovedShopper(user);
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        if (status(order) != OrderStatus.SHOPPING) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        List<ShopperOrderItemRowDto> items = mapper.selectItems(orderId);
        List<OrderItemStatus> statuses = itemStatuses(items);
        if (!OrderStateMachine.isAllProcessed(statuses)) {
            throw new BusinessException(ErrorCode.ITEMS_PENDING);
        }
        transition(() -> OrderStateMachine.pay(status(order), statuses));

        RefundResult refund = refundCalculator.calculate(order.getApprovedAmount(), toRefundItems(items));
        if (mapper.markPaid(orderId, refund.refundAmount(), refund.finalAmount()) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        mapper.insertStatusHistory(orderId, OrderStatus.PAID.name(), user.id());
        notificationService.notifyOrderStatus(orderId, OrderStatus.PAID);
        return detail(orderId);
    }

    // ---- 배송 · 수령 ----

    @Override
    public ShopperOrderDetailDto depart(AuthUser user, long orderId) {
        requireApprovedShopper(user);
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        OrderStatus next = transition(() -> OrderStateMachine.depart(status(order)));
        changeStatus(orderId, status(order), next, user.id());
        notificationService.notifyOrderStatus(orderId, next);
        return detail(orderId);
    }

    /** 문 앞 배달 완료: 사진을 업로드 폴더의 door 아래에 저장하고 경로를 orders.delivery_photo_url 에 남긴다. */
    @Override
    public ShopperOrderDetailDto doorDelivered(AuthUser user, long orderId, MultipartFile photo) {
        requireApprovedShopper(user);
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        if (photo == null || photo.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "배달 완료 사진이 필요해요.");
        }
        transition(() -> OrderStateMachine.complete(status(order)));
        String photoUrl = saveDoorPhoto(orderId, photo);
        if (mapper.markCompleted(orderId, photoUrl) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        mapper.insertStatusHistory(orderId, OrderStatus.COMPLETED.name(), user.id());
        notificationService.notifyOrderStatus(orderId, OrderStatus.COMPLETED);
        // TODO(F14): Stamp 적립
        return detail(orderId);
    }

    // ---- 공통 확인 ----

    private static String won(int amount) {
        return NumberFormat.getNumberInstance(Locale.KOREA).format(amount);
    }

    /** 쇼퍼 역할이고 최근 회원권 심사가 승인이어야 한다. */
    private void requireApprovedShopper(AuthUser user) {
        user.requireRole(Role.SHOPPER);
        if (!MEMBERSHIP_APPROVED.equals(mapper.selectLatestMembershipStatus(user.id()))) {
            throw new BusinessException(ErrorCode.MEMBERSHIP_NOT_APPROVED);
        }
    }

    /** 주문이 있고 이 쇼퍼가 담당이어야 한다. lock 이면 트랜잭션이 끝날 때까지 주문 행을 잠근다. */
    private ShopperOrderRowDto loadOwnedOrder(AuthUser user, long orderId, boolean lock) {
        ShopperOrderRowDto order = mapper.selectOrder(orderId, lock);
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (order.getShopperId() == null || order.getShopperId() != user.id()) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        return order;
    }

    /** 도메인 규칙 위반(IllegalStateException)을 INVALID_STATUS 로 바꾼다. */
    private static <T> T transition(Supplier<T> domainCall) {
        try {
            return domainCall.get();
        } catch (IllegalStateException e) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
    }

    private void changeStatus(long orderId, OrderStatus expected, OrderStatus next, long userId) {
        if (mapper.updateStatus(orderId, expected.name(), next.name()) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        mapper.insertStatusHistory(orderId, next.name(), userId);
    }

    private void processItem(ShopperOrderRowDto order, long orderItemId, OrderItemStatus next) {
        ShopperOrderItemRowDto item = findItem(mapper.selectItems(order.getId()), orderItemId);
        transition(() -> OrderStateMachine.processItem(
                status(order), OrderItemStatus.valueOf(item.getStatus()), next));
        if (mapper.updateItemStatus(order.getId(), orderItemId, next.name()) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
    }

    private static ShopperOrderItemRowDto findItem(List<ShopperOrderItemRowDto> items, long orderItemId) {
        return items.stream()
                .filter(i -> i.getId() == orderItemId)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /** 위치가 없거나 매장 반경(arrive_radius_m) 밖이면 false. */
    private static boolean isInStoreRadius(ShopperOrderRowDto order, ArriveRequestDto request) {
        if (request == null || request.latitude() == null || request.longitude() == null) {
            return false;
        }
        try {
            double distanceKm = DeliveryRangeChecker.distanceKm(
                    order.getStoreLat().doubleValue(), order.getStoreLng().doubleValue(),
                    request.latitude(), request.longitude());
            return distanceKm * 1000 <= order.getArriveRadiusM();
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "위치 값이 올바르지 않아요.");
        }
    }

    /** 사진을 저장하고 내려줄 URL 경로(/uploads/door/파일명)를 돌려준다. */
    private String saveDoorPhoto(long orderId, MultipartFile photo) {
        try {
            Path dir = uploadDir.resolve("door");
            Files.createDirectories(dir);
            String fileName = orderId + "-" + UUID.randomUUID() + ".jpg";
            photo.transferTo(dir.resolve(fileName).toAbsolutePath());
            return UPLOAD_URL_PREFIX + "door/" + fileName;
        } catch (IOException e) {
            throw new UncheckedIOException("배달 완료 사진을 저장하지 못했습니다", e);
        }
    }

    // ---- 변환 ----

    private static OrderStatus status(ShopperOrderRowDto order) {
        return OrderStatus.valueOf(order.getStatus());
    }

    private static List<OrderItemStatus> itemStatuses(List<ShopperOrderItemRowDto> items) {
        return items.stream().map(i -> OrderItemStatus.valueOf(i.getStatus())).toList();
    }

    private static List<RefundItem> toRefundItems(List<ShopperOrderItemRowDto> items) {
        return items.stream()
                .map(i -> new RefundItem(i.getUnitPrice(), i.getQuantity(),
                        OrderItemStatus.valueOf(i.getStatus()) == OrderItemStatus.SOLD_OUT))
                .toList();
    }

    private ShopperOrderDetailDto detail(long orderId) {
        ShopperOrderRowDto o = mapper.selectOrder(orderId, false);
        List<ShopperOrderItemDto> items = mapper.selectItems(orderId).stream()
                .map(i -> new ShopperOrderItemDto(i.getId(), i.getProductId(), i.getProductName(),
                        i.getQuantity(), i.getUnitPrice(), i.getZone(), i.getStatus()))
                .toList();
        // 장보기 중에도 final_amount 가 환불 반영으로 바뀌므로, 결제 금액은 결제 시각이 있을 때만 보여 준다.
        Integer paidAmount = o.getPaidAt() == null ? null : o.getFinalAmount();
        // 보관함이 없어져 lockerName·lockerAddress 는 null 로 준다. TODO: 앱에서 필드를 지우면 함께 제거
        return new ShopperOrderDetailDto(o.getId(), o.getStoreName(), o.getStatus(), RECEIVE_TYPE_DELIVERY,
                o.getCustomerName(), o.getCustomerPhone(), o.getAddress(), null, null,
                o.getRequestNote(), o.getArrivedAt(), items, o.getItemAmount(), o.getRefundAmount(), paidAmount,
                o.getPaidAt(), o.getCompletedAt(), o.getCreatedAt());
    }

    private ShopperOrderSummaryDto toSummary(ShopperOrderRowDto o) {
        return new ShopperOrderSummaryDto(o.getId(), o.getStoreName(), o.getStatus(), RECEIVE_TYPE_DELIVERY,
                o.getCustomerName(), o.getItemCount(), o.getCreatedAt(), destination(o));
    }

    /** 목록에는 정확한 주소 대신 동네만 보여 준다: 주소 앞 두 단어(예: "대구광역시 북구"). */
    static String destination(ShopperOrderRowDto o) {
        if (o.getAddress() == null || o.getAddress().isBlank()) {
            return null;
        }
        String[] words = o.getAddress().trim().split("\\s+");
        return words.length <= 2 ? String.join(" ", words) : words[0] + " " + words[1];
    }

    /** 담은 품목만 대조한다. 영수증 금액이 아직 없으면 0 으로 보고 불일치로 표시한다. */
    private static ReceiptCheckDto receiptCheck(List<ShopperOrderItemRowDto> items) {
        List<ReceiptLineDto> lines = items.stream()
                .filter(i -> OrderItemStatus.valueOf(i.getStatus()) == OrderItemStatus.PICKED)
                .map(i -> {
                    int recognized = i.getReceiptPrice() == null ? 0 : i.getReceiptPrice();
                    return new ReceiptLineDto(i.getId(), i.getProductName(), recognized, i.amount(),
                            i.getReceiptPrice() != null && recognized == i.amount());
                })
                .toList();
        List<ShopperOrderItemRowDto> soldOut = items.stream()
                .filter(i -> OrderItemStatus.valueOf(i.getStatus()) == OrderItemStatus.SOLD_OUT)
                .toList();
        String soldOutText = soldOut.isEmpty() ? null
                : soldOut.stream()
                        .map(i -> String.format("%s · %,d원", i.getProductName(), i.amount()))
                        .collect(Collectors.joining(", ")) + " 자동 환불";
        return new ReceiptCheckDto(lines,
                (int) lines.stream().filter(ReceiptLineDto::matched).count(),
                lines.stream().mapToInt(ReceiptLineDto::recognizedAmount).sum(),
                lines.stream().mapToInt(ReceiptLineDto::orderAmount).sum(),
                false, soldOutText);
    }
}
