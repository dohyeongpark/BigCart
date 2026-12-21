package com.ssafy.bigcart.server.shopper.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.member.domain.NameMasker;
import com.ssafy.bigcart.server.membership.service.MembershipService;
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
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderDetailDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderItemDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderItemRowDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderRowDto;
import com.ssafy.bigcart.server.shopper.dto.ShopperOrderSummaryDto;
import com.ssafy.bigcart.server.shopper.mapper.ShopperOrderMapper;
import com.ssafy.bigcart.server.stamp.service.StampService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class ShopperOrderServiceImpl implements ShopperOrderService {

    /** 수령 방식은 문 앞 배송 하나뿐이다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거 */
    private static final String RECEIVE_TYPE_DELIVERY = "DELIVERY";
    /** 업로드 파일을 내려주는 URL 접두어(시드의 /uploads/... 와 같은 형식). */
    private static final Logger log = LoggerFactory.getLogger(ShopperOrderServiceImpl.class);
    private static final String UPLOAD_URL_PREFIX = "/uploads/";

    private final ShopperOrderMapper mapper;
    private final MembershipService membershipService;
    private final NotificationService notificationService;
    private final StampService stampService;
    private final RefundCalculator refundCalculator = new RefundCalculator();
    /** 업로드 파일을 둘 폴더. 운영 컨테이너는 작업 폴더가 /app 이라 기본값이 /app/uploads 볼륨이 된다. */
    private final Path uploadDir;

    public ShopperOrderServiceImpl(ShopperOrderMapper mapper, MembershipService membershipService,
                                   NotificationService notificationService, StampService stampService,
                                   @Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.mapper = mapper;
        this.membershipService = membershipService;
        this.notificationService = notificationService;
        this.stampService = stampService;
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
        user.requireRole(Role.SHOPPER);
        return mapper.selectOrdersByShopper(user.id()).stream().map(this::toSummary).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ShopperOrderDetailDto getOrder(AuthUser user, long orderId) {
        user.requireRole(Role.SHOPPER);
        ShopperOrderRowDto order = mapper.selectOrder(orderId, false);
        if (order != null && order.getShopperId() == null && status(order) == OrderStatus.PLACED) {
            // 수락 전 주문은 승인된 쇼퍼가 수락할지 보려고 연다. 개인정보는 detail 이 뺀다.
            requireApprovedShopper(user);
        } else {
            loadOwnedOrder(user, orderId, false);
        }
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
        notificationService.refreshAvailableOrders(orderId);
        return detail(orderId);
    }

    @Override
    public ShopperOrderDetailDto arrive(AuthUser user, long orderId, ArriveRequestDto request) {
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
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        processItem(order, orderItemId, OrderItemStatus.PICKED);
        // 담을 때마다 알림함이 쌓이지 않게 화면 갱신용 FCM 만 보낸다.
        notificationService.refreshOrder(orderId, NotificationType.ITEM_PICKED);
        return detail(orderId);
    }

    @Override
    public ShopperOrderDetailDto soldOut(AuthUser user, long orderId, long orderItemId) {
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
     * 영수증 업로드(A03): OCR 과 주문 대조는 폰에서만 한다(2026-12-14 확정).
     * 서버는 잘라낸 사진을 분쟁 대비 증빙으로 저장하고, 폰이 보낸 요약 숫자는 검증 없이 기록만 한다. 다시 올리면 덮어쓴다.
     */
    @Override
    public ShopperOrderDetailDto uploadReceipt(AuthUser user, long orderId, MultipartFile image,
                                               Integer matchedCount, Integer recognizedTotal) {
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        if (status(order) != OrderStatus.SHOPPING) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        if (image == null || image.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "영수증 사진이 필요해요.");
        }
        if ((matchedCount != null && matchedCount < 0) || (recognizedTotal != null && recognizedTotal < 0)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "일치 품목 수와 합계는 0 이상이어야 해요.");
        }
        mapper.updateReceipt(orderId, saveUpload("receipt", orderId, image, order.getReceiptImageUrl()),
                matchedCount, recognizedTotal);
        return detail(orderId);
    }

    /**
     * 결제 완료: 모든 품목을 처리했으면 PAID 로 바꾸고 최종 결제 금액을 확정한다.
     * 영수증은 결제 조건이 아니다(결제 정책 B, 2026-12-14): 영수증을 올리지 않아도 결제된다.
     */
    @Override
    public ShopperOrderDetailDto pay(AuthUser user, long orderId) {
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
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        OrderStatus next = transition(() -> OrderStateMachine.depart(status(order)));
        changeStatus(orderId, status(order), next, user.id());
        notificationService.notifyOrderStatus(orderId, next);
        return detail(orderId);
    }

    /** 문 앞 배달 완료: 사진을 업로드 폴더의 door 아래에 저장하고 경로를 orders.delivery_photo_url 에 남긴다. */
    @Override
    public ShopperOrderDetailDto doorDelivered(AuthUser user, long orderId, MultipartFile photo) {
        ShopperOrderRowDto order = loadOwnedOrder(user, orderId, true);
        if (photo == null || photo.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "배달 완료 사진이 필요해요.");
        }
        transition(() -> OrderStateMachine.complete(status(order)));
        String photoUrl = saveUpload("door", orderId, photo, null);
        if (mapper.markCompleted(orderId, photoUrl) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        mapper.insertStatusHistory(orderId, OrderStatus.COMPLETED.name(), user.id());
        // 상품 목록 "많이 주문한 순"에는 바로, 앱 카탈로그 인기도에는 새벽 버전 올리기 뒤에 반영된다
        mapper.addPickedQuantityToProducts(orderId);
        // 받은 주문 한 건마다 고객에게 Stamp 1개 (F14). 취소된 주문은 여기까지 오지 않는다.
        stampService.earn(order.getCustomerId(), orderId);
        notificationService.notifyOrderStatus(orderId, OrderStatus.COMPLETED);
        return detail(orderId);
    }

    // ---- 공통 확인 ----

    private static String won(int amount) {
        return NumberFormat.getNumberInstance(Locale.KOREA).format(amount);
    }

    /** 쇼퍼 역할이고 회원권 승인이 유효해야 한다. 새 주문을 보거나 맡을 때만 확인한다. */
    private void requireApprovedShopper(AuthUser user) {
        user.requireRole(Role.SHOPPER);
        if (!membershipService.isApproved(user.id())) {
            throw new BusinessException(ErrorCode.MEMBERSHIP_NOT_APPROVED);
        }
    }

    /**
     * 쇼퍼 역할이고 이 주문의 담당이어야 한다. lock 이면 트랜잭션이 끝날 때까지 주문 행을 잠근다.
     * 회원권 승인은 보지 않는다. 승인된 쇼퍼만 주문을 맡을 수 있고, 배송 중에 승인이 만료돼도 맡은 주문은 끝내야 한다.
     */
    private ShopperOrderRowDto loadOwnedOrder(AuthUser user, long orderId, boolean lock) {
        user.requireRole(Role.SHOPPER);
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

    /**
     * 업로드 폴더의 folder 아래에 {주문id}-{uuid}.확장자 로 저장하고, 내려줄 URL 경로(/uploads/folder/파일명)를 돌려준다.
     * 공개 주소로 내려가므로 사진(image/*)만 받고, 확장자는 형식에 맞춘다(회원권 사진과 같은 규칙).
     * 트랜잭션이 커밋되면 바꿔 끼운 앞 파일(replacedUrl, 없으면 null)을, 롤백되면 방금 저장한 파일을 지운다.
     */
    private String saveUpload(String folder, long orderId, MultipartFile file, String replacedUrl) {
        String contentType = file.getContentType();
        if (contentType == null || !contentType.startsWith("image/")) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진 파일만 올릴 수 있어요.");
        }
        try {
            Path dir = uploadDir.resolve(folder);
            Files.createDirectories(dir);
            String fileName = orderId + "-" + UUID.randomUUID() + switch (contentType) {
                case "image/png" -> ".png";
                case "image/webp" -> ".webp";
                default -> ".jpg";
            };
            file.transferTo(dir.resolve(fileName).toAbsolutePath());
            String savedUrl = UPLOAD_URL_PREFIX + folder + "/" + fileName;
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    deleteUpload(folder, status == STATUS_COMMITTED ? replacedUrl : savedUrl);
                }
            });
            return savedUrl;
        } catch (IOException e) {
            throw new UncheckedIOException("업로드 파일을 저장하지 못했습니다: " + folder, e);
        }
    }

    /**
     * 저장 경로(/uploads/folder/파일명)의 파일을 지운다. folder 바로 아래 파일만 지우고(옛 시드 경로처럼 밖을 가리키면 둔다),
     * 이미 끝난 요청을 실패로 만들지 않도록 예외는 경고 로그로 끝낸다.
     */
    private void deleteUpload(String folder, String url) {
        String prefix = UPLOAD_URL_PREFIX + folder + "/";
        if (url == null || !url.startsWith(prefix)) {
            return;
        }
        Path dir = uploadDir.resolve(folder);
        Path target = dir.resolve(url.substring(prefix.length())).normalize();
        if (!dir.equals(target.getParent())) {
            return;
        }
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            log.warn("업로드 파일을 지우지 못했습니다: {}, 원인={}", url, e.getClass().getSimpleName());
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

    /** 담당 쇼퍼가 정해지기 전에는 전화번호·요청 사항(공동현관 비밀번호 등)을 빼고 주소는 동네만 준다. */
    private ShopperOrderDetailDto detail(long orderId) {
        ShopperOrderRowDto o = mapper.selectOrder(orderId, false);
        List<ShopperOrderItemDto> items = mapper.selectItems(orderId).stream()
                .map(i -> new ShopperOrderItemDto(i.getId(), i.getProductId(), i.getProductName(),
                        i.getQuantity(), i.getUnitPrice(), i.getZone(), i.getStatus(), i.getImage()))
                .toList();
        boolean assigned = o.getShopperId() != null;
        // 장보기 중에도 final_amount 가 환불 반영으로 바뀌므로, 결제 금액은 결제 시각이 있을 때만 보여 준다.
        Integer paidAmount = o.getPaidAt() == null ? null : o.getFinalAmount();
        // 보관함이 없어져 lockerName·lockerAddress 는 null 로 준다. TODO: 앱에서 필드를 지우면 함께 제거
        return new ShopperOrderDetailDto(o.getId(), o.getStoreName(), o.getStatus(), RECEIVE_TYPE_DELIVERY,
                customerDisplayName(o), assigned ? o.getCustomerPhone() : null,
                assigned ? o.getAddress() : destination(o), null, null,
                assigned ? o.getRequestNote() : null, o.getArrivedAt(), items, o.getItemAmount(), o.getRefundAmount(), paidAmount,
                o.getPaidAt(), o.getCompletedAt(), o.getCreatedAt(),
                o.getReceiptImageUrl(), o.getReceiptMatchCount(), o.getReceiptTotal(),
                o.getStoreLat().doubleValue(), o.getStoreLng().doubleValue());
    }

    private ShopperOrderSummaryDto toSummary(ShopperOrderRowDto o) {
        return new ShopperOrderSummaryDto(o.getId(), o.getStoreName(), o.getStatus(), RECEIVE_TYPE_DELIVERY,
                customerDisplayName(o), o.getItemCount(), o.getCreatedAt(), destination(o),
                o.getStoreLat().doubleValue(), o.getStoreLng().doubleValue());
    }

    /**
     * 쇼퍼에게는 고객 실명을 보내지 않는다. 닉네임, 없으면 가린 실명("김○○")이다.
     * 배송에는 주소와 전화번호를 쓰고, 쇼퍼 앱도 이름을 표시에만 쓴다.
     */
    private static String customerDisplayName(ShopperOrderRowDto o) {
        return NameMasker.displayName(o.getCustomerNickname(), o.getCustomerName());
    }

    /** 목록에는 정확한 주소 대신 동네만 보여 준다: 주소 앞 두 단어(예: "대구광역시 북구"). */
    static String destination(ShopperOrderRowDto o) {
        if (o.getAddress() == null || o.getAddress().isBlank()) {
            return null;
        }
        String[] words = o.getAddress().trim().split("\\s+");
        return words.length <= 2 ? String.join(" ", words) : words[0] + " " + words[1];
    }

}
