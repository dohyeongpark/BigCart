package com.bigcart.server.shopper.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.global.image.ImageReencoder;
import com.bigcart.server.member.domain.NameMasker;
import com.bigcart.server.member.service.MemberService;
import com.bigcart.server.membership.service.MembershipService;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.service.NotificationService;
import com.bigcart.server.order.domain.DeliveryRangeChecker;
import com.bigcart.server.order.domain.OrderItemStatus;
import com.bigcart.server.order.domain.OrderStateMachine;
import com.bigcart.server.order.domain.OrderStatus;
import com.bigcart.server.order.domain.RefundCalculator;
import com.bigcart.server.order.domain.RefundItem;
import com.bigcart.server.order.domain.RefundResult;
import com.bigcart.server.shopper.dto.ArriveRequestDto;
import com.bigcart.server.shopper.dto.ReceiptSummaryRequestDto;
import com.bigcart.server.shopper.dto.ShopperOrderDetailDto;
import com.bigcart.server.shopper.dto.ShopperOrderItemDto;
import com.bigcart.server.shopper.dto.ShopperOrderItemRowDto;
import com.bigcart.server.shopper.dto.ShopperOrderRowDto;
import com.bigcart.server.shopper.dto.ShopperOrderSummaryDto;
import com.bigcart.server.shopper.dto.ShopperSplitRoomDto;
import com.bigcart.server.shopper.dto.ShopperSplitRoomItemDto;
import com.bigcart.server.shopper.dto.ShopperSplitRoomItemRowDto;
import com.bigcart.server.shopper.dto.ShopperSplitRoomOrderDto;
import com.bigcart.server.shopper.dto.ShopperSplitRoomProductDto;
import com.bigcart.server.shopper.dto.ShopperSplitRoomProductRowDto;
import com.bigcart.server.shopper.mapper.ShopperOrderMapper;
import com.bigcart.server.splitroom.domain.SplitRoomStatus;
import com.bigcart.server.splitroom.mapper.SplitRoomMapper;
import com.bigcart.server.stamp.service.StampService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

/**
 * 쇼퍼의 한 동작은 주문 목록을 처리한다. 일반 주문이면 그 주문 하나, 소분 주문이면 같은 방의 주문 전부다({@link #lockOrders}).
 * 장 볼 품목도 소분 주문이면 방 전체의 것이다({@link #itemsToShop}). 문 앞 완료·영수증 요약만 연 주문 하나에 적용한다.
 * 격리 수준이 READ_COMMITTED 인 이유는 {@link SplitRoomMapper#lockRoom} 에 있다.
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED)
public class ShopperOrderServiceImpl implements ShopperOrderService {

    /** 수령 방식은 문 앞 배송 하나뿐이다. TODO: 앱에서 수령 방식 필드를 지우면 함께 제거 */
    private static final String RECEIVE_TYPE_DELIVERY = "DELIVERY";
    /** 업로드 파일을 내려주는 URL 접두어(시드의 /uploads/... 와 같은 형식). */
    private static final Logger log = LoggerFactory.getLogger(ShopperOrderServiceImpl.class);
    private static final String UPLOAD_URL_PREFIX = "/uploads/";
    /** 문 앞 배달 사진을 저장할 때의 긴 변 상한(px). 쇼퍼 앱이 올리기 전에 줄이는 크기(UPLOAD_MAX_SIDE)와 같다. */
    private static final int UPLOAD_PHOTO_MAX_SIDE = 1600;

    private final ShopperOrderMapper mapper;
    private final SplitRoomMapper splitRoomMapper;
    private final MembershipService membershipService;
    private final MemberService memberService;
    private final NotificationService notificationService;
    private final StampService stampService;
    private final RefundCalculator refundCalculator = new RefundCalculator();
    /** 업로드 파일을 둘 폴더. 운영 컨테이너는 작업 폴더가 /app 이라 기본값이 /app/uploads 볼륨이 된다. */
    private final Path uploadDir;
    /** 사진을 연 뒤에 시작하는 트랜잭션({@link #doorDelivered}). 격리 수준은 이 클래스의 다른 동작과 같다. */
    private final TransactionTemplate readCommitted;

    public ShopperOrderServiceImpl(ShopperOrderMapper mapper, SplitRoomMapper splitRoomMapper,
                                   MembershipService membershipService, MemberService memberService,
                                   NotificationService notificationService, StampService stampService,
                                   PlatformTransactionManager transactionManager,
                                   @Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.mapper = mapper;
        this.splitRoomMapper = splitRoomMapper;
        this.membershipService = membershipService;
        this.memberService = memberService;
        this.notificationService = notificationService;
        this.stampService = stampService;
        this.uploadDir = Path.of(uploadDir);
        this.readCommitted = new TransactionTemplate(transactionManager);
        this.readCommitted.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    // ---- 조회 ----

    /** 주문과 방의 배송지를 같은 시점으로 읽는다. 시점이 다르면 그사이 다른 쇼퍼가 수락한 방의 전체 주소가 보인다. */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<ShopperOrderSummaryDto> getAvailableOrders(AuthUser user, Integer size, Long afterId) {
        requireApprovedShopper(user);
        return toSummaries(mapper.selectAvailableOrders(afterId, pageLimit(size)));
    }

    /** 진행 중인 주문과 끝난 주문을 같은 시점으로 읽는다. 시점이 다르면 그사이 끝난 주문이 두 번 나오거나 빠진다. */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<ShopperOrderSummaryDto> getMyOrders(AuthUser user, Integer size, Long beforeId) {
        user.requireRole(Role.SHOPPER);
        int limit = pageLimit(size);
        List<ShopperOrderRowDto> orders = new ArrayList<>();
        // 진행 중인 주문은 나누지 않는다. 오래전에 수락해 멈춰 있는 주문이 첫 묶음 밖으로 밀리면 앱에서 사라진다.
        if (beforeId == null) {
            orders.addAll(mapper.selectActiveOrdersByShopper(user.id()));
        }
        orders.addAll(mapper.selectFinishedOrdersByShopper(user.id(), beforeId, limit));
        return toSummaries(orders);
    }

    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE_SIZE = 100;

    /** 목록을 한 번에 주는 건수. 고객 주문 목록(OrderServiceImpl)과 같은 규칙이다. */
    private static int pageLimit(Integer size) {
        if (size != null && size < 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "size 는 1 이상이어야 해요.");
        }
        return size == null ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
    }

    /**
     * 권한 확인과 응답을 같은 시점으로 읽는다. 시점이 다르면 수락 전 주문을 여는 사이에 다른 쇼퍼가 수락했을 때
     * 그 주문의 전화번호·전체 주소가 담당이 아닌 쇼퍼에게 나간다. DB 기본 격리 수준에 기대지 않게 적어 둔다.
     */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ShopperOrderDetailDto getOrder(AuthUser user, long orderId) {
        user.requireRole(Role.SHOPPER);
        ShopperOrderRowDto order = loadOrder(orderId);
        if (order.getShopperId() == null && status(order) == OrderStatus.PLACED && !isRecruiting(order)) {
            // 수락 전 주문은 승인된 쇼퍼가 수락할지 보려고 연다. 개인정보는 detail 이 뺀다.
            requireApprovedShopper(user);
        } else {
            requireOwner(user, order);
        }
        return detail(orderId);
    }

    // ---- 수락 · 장보기 시작 ----

    @Override
    public ShopperOrderDetailDto accept(AuthUser user, long orderId) {
        requireApprovedShopper(user);
        List<ShopperOrderRowDto> orders = lockOrders(orderId);
        // 로그인 확인을 지난 뒤에 탈퇴한 쇼퍼가 주문을 맡지 못하게 한다. 맡으면 그 주문을 진행할 사람이 없다.
        // 배정할 때 외래 키가 거는 것과 같은 회원 행 공유 잠금이라 주문, 쇼퍼 순서는 그대로다.
        memberService.requireNotWithdrawn(user.id());
        for (ShopperOrderRowDto order : orders) {
            if (isRecruiting(order)) {
                throw new BusinessException(ErrorCode.INVALID_STATUS);
            }
            OrderStatus current = status(order);
            if (current != OrderStatus.PLACED && order.getShopperId() != null) {
                throw new BusinessException(ErrorCode.ORDER_ALREADY_ASSIGNED);
            }
            transition(() -> OrderStateMachine.accept(current));
            // 동시 수락: 조건부 UPDATE 가 0행이면 다른 쇼퍼가 먼저 수락한 것이다.
            if (mapper.assignShopper(order.getId(), user.id()) == 0) {
                throw new BusinessException(ErrorCode.ORDER_ALREADY_ASSIGNED);
            }
            mapper.insertStatusHistory(order.getId(), OrderStatus.ASSIGNED.name(), user.id());
            notificationService.notifyOrderStatus(order.getId(), OrderStatus.ASSIGNED);
        }
        notificationService.refreshAvailableOrders(orderId);
        ShopperOrderDetailDto accepted = detail(orderId);
        notifyAccepted(user.id(), accepted);
        return accepted;
    }

    /** 수락한 쇼퍼에게 어떤 장보기를 맡았는지 알린다. 소분 방은 주문이 여러 개여도 한 번만 알린다. */
    private void notifyAccepted(long shopperId, ShopperOrderDetailDto order) {
        ShopperSplitRoomDto room = order.splitRoom();
        String title = room == null
                ? "주문 #" + order.id() + " 장보기를 맡았어요"
                : "소분 구매 장보기를 맡았어요";
        String goods = room == null
                ? itemsText(order.items())
                : productsText(room.products()) + " · 배송지 " + room.orders().size() + "곳";
        notificationService.notify(shopperId, NotificationType.STATUS_CHANGED, title,
                order.storeName() + " · " + goods + " · 나에게 배정됐어요", order.id());
    }

    /** 첫 상품 이름과 나머지 품목 수. 예: "베이글 외 2개" */
    private static String itemsText(List<ShopperOrderItemDto> items) {
        return firstAndRest(items.getFirst().name(), items.size());
    }

    private static String productsText(List<ShopperSplitRoomProductDto> products) {
        return firstAndRest(products.getFirst().productName(), products.size());
    }

    private static String firstAndRest(String first, int count) {
        return count == 1 ? first : first + " 외 " + (count - 1) + "개";
    }

    @Override
    public ShopperOrderDetailDto arrive(AuthUser user, long orderId, ArriveRequestDto request) {
        for (ShopperOrderRowDto order : lockOwnedOrders(user, orderId)) {
            OrderStatus next = transition(() -> OrderStateMachine.startShopping(status(order)));
            if (!isInStoreRadius(order, request)) {
                throw new BusinessException(ErrorCode.NOT_AT_STORE);
            }
            changeStatus(order.getId(), status(order), next, user.id());
            notificationService.notifyOrderStatus(order.getId(), next);
        }
        return detail(orderId);
    }

    // ---- 품목 처리 ----

    @Override
    public ShopperOrderDetailDto pick(AuthUser user, long orderId, long orderItemId) {
        List<ShopperOrderRowDto> orders = lockOwnedOrders(user, orderId);
        for (ProcessedItem processed : processItem(orders, orderItemId, OrderItemStatus.PICKED)) {
            // 담을 때마다 알림함이 쌓이지 않게 화면 갱신용 FCM 만 보낸다.
            notificationService.refreshOrder(processed.order().getId(), NotificationType.ITEM_PICKED);
        }
        return detail(orderId);
    }

    @Override
    public ShopperOrderDetailDto soldOut(AuthUser user, long orderId, long orderItemId) {
        List<ShopperOrderRowDto> orders = lockOwnedOrders(user, orderId);
        int canceled = 0;
        for (ProcessedItem processed : processItem(orders, orderItemId, OrderItemStatus.SOLD_OUT)) {
            ShopperOrderRowDto order = processed.order();
            ShopperOrderItemRowDto item = processed.item();
            List<ShopperOrderItemRowDto> items = mapper.selectItems(order.getId());
            RefundResult refund = refundCalculator.calculate(order.getApprovedAmount(), toRefundItems(items));
            if (refund.allSoldOut()) {
                // 전 품목 품절: 같은 트랜잭션에서 자동 취소하고 수수료·배송비까지 전액 환불한다(O03).
                transition(() -> OrderStateMachine.autoCancelAllSoldOut(status(order), itemStatuses(items)));
                if (mapper.cancelAllSoldOut(order.getId()) == 0) {
                    throw new BusinessException(ErrorCode.INVALID_STATUS);
                }
                canceled++;
                mapper.insertStatusHistory(order.getId(), OrderStatus.CANCELED.name(), null);
                notificationService.notify(order.getCustomerId(), NotificationType.AUTO_CANCELED,
                        "주문이 취소됐어요", "모든 상품이 품절돼 주문이 취소됐어요 · 전액 환불돼요", order.getId());
            } else {
                mapper.updateRefund(order.getId(), refund.refundAmount(), refund.finalAmount());
                int itemRefund = item.getUnitPrice() * item.getQuantity();
                notificationService.notify(order.getCustomerId(), NotificationType.ITEM_SOLD_OUT, "품절된 상품이 있어요",
                        item.getProductName() + " x " + item.getQuantity() + " 상품이 품절돼 "
                                + won(itemRefund) + "원을 환불해 드려요.", order.getId());
            }
        }
        Long splitRoomId = orders.getFirst().getSplitRoomId();
        if (splitRoomId != null && canceled > 0) {
            // 남은 주문이 하나도 없으면 방도 닫는다.
            if (canceled == orders.size()
                    && splitRoomMapper.changeStatus(splitRoomId, SplitRoomStatus.FULL, SplitRoomStatus.CANCELED) == 0) {
                throw new BusinessException(ErrorCode.INVALID_STATUS);
            }
            // 일부만 취소돼도 방의 인원과 모인 수량이 줄어든다. 방에 남은 고객(방장과 참여자)에게만 알린다.
            // 주문이 취소된 고객은 위의 "주문이 취소됐어요" 알림으로 안다.
            notificationService.refreshSplitRooms(splitRoomId, splitRoomMapper.selectMemberIds(splitRoomId));
        }
        return detail(orderId);
    }

    // ---- 영수증 · 결제 ----

    /**
     * 영수증 요약(A03): OCR 과 주문 대조는 기기에서만 한다. 서버는 기기가 보낸 숫자를 검증 없이 기록만 한다.
     * 요청 한 번이 요약 전체라, 주문의 모든 품목 금액을 이번 요청 값(없으면 null)으로 덮어쓴다.
     */
    @Override
    public ShopperOrderDetailDto saveReceiptSummary(AuthUser user, long orderId, ReceiptSummaryRequestDto request) {
        // 소분 주문은 방의 품목을 대조하므로, 연 주문이 품절로 취소됐어도 방을 장보는 중이면 받는다.
        ShopperOrderRowDto order = lockOwnedOrders(user, orderId).getFirst();
        if (status(order) != OrderStatus.SHOPPING) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        List<ShopperOrderItemRowDto> items = itemsToShop(orderId, order.getSplitRoomId());
        Set<Long> pickedIds = items.stream()
                .filter(i -> OrderItemStatus.valueOf(i.getStatus()) == OrderItemStatus.PICKED)
                .map(ShopperOrderItemRowDto::getId)
                .collect(Collectors.toSet());
        if (!pickedIds.containsAll(request.itemPrices().keySet())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "이 주문에서 담은 품목이 아니에요.");
        }
        mapper.updateReceiptSummary(orderId, request.matchedCount(), request.recognizedTotal());
        for (ShopperOrderItemRowDto item : items) {
            mapper.updateItemReceiptPrice(item.getId(), request.itemPrices().get(item.getId()));
        }
        return detail(orderId);
    }

    /**
     * 결제 완료: 모든 품목을 처리했으면 PAID 로 바꾸고 최종 결제 금액을 확정한다.
     * 영수증은 결제 조건이 아니다(결제 정책 B, 2026-12-14): 영수증을 올리지 않아도 결제된다.
     */
    @Override
    public ShopperOrderDetailDto pay(AuthUser user, long orderId) {
        for (ShopperOrderRowDto order : lockOwnedOrders(user, orderId)) {
            if (status(order) != OrderStatus.SHOPPING) {
                throw new BusinessException(ErrorCode.INVALID_STATUS);
            }
            List<ShopperOrderItemRowDto> items = mapper.selectItems(order.getId());
            List<OrderItemStatus> statuses = itemStatuses(items);
            if (!OrderStateMachine.isAllProcessed(statuses)) {
                throw new BusinessException(ErrorCode.ITEMS_PENDING);
            }
            transition(() -> OrderStateMachine.pay(status(order), statuses));

            RefundResult refund = refundCalculator.calculate(order.getApprovedAmount(), toRefundItems(items));
            if (mapper.markPaid(order.getId(), refund.refundAmount(), refund.finalAmount()) == 0) {
                throw new BusinessException(ErrorCode.INVALID_STATUS);
            }
            mapper.insertStatusHistory(order.getId(), OrderStatus.PAID.name(), user.id());
            notificationService.notifyOrderStatus(order.getId(), OrderStatus.PAID);
        }
        return detail(orderId);
    }

    // ---- 배송 · 수령 ----

    @Override
    public ShopperOrderDetailDto depart(AuthUser user, long orderId) {
        for (ShopperOrderRowDto order : lockOwnedOrders(user, orderId)) {
            OrderStatus next = transition(() -> OrderStateMachine.depart(status(order)));
            changeStatus(order.getId(), status(order), next, user.id());
            notificationService.notifyOrderStatus(order.getId(), next);
        }
        return detail(orderId);
    }

    /**
     * 문 앞 배달 완료: 사진을 업로드 폴더의 door 아래에 저장하고 경로를 orders.delivery_photo_url 에 남긴다.
     *
     * <p>사진을 여는 일은 이 서버에서 가장 무겁고 자리를 기다릴 수도 있다({@link ImageReencoder}). 그동안 DB 연결과
     * 주문 잠금을 쥐고 있지 않도록 이 메서드는 트랜잭션 없이 시작해 사진을 먼저 열고, 그 뒤에 트랜잭션을 연다.
     * 담당 쇼퍼인지와 주문 상태는 잠그지 않고 먼저 본다. 남의 주문이나 이미 끝난 주문에 사진을 보내 서버가 사진을
     * 열게 하지 못한다. 잠근 뒤에 다시 확인한다.
     *
     * <p>먼저 하는 조회도 짧은 트랜잭션으로 감싼다. 트랜잭션 없는 메서드에서 매퍼를 바로 부르면 MyBatis 가 그 DB 연결을
     * 메서드가 끝날 때까지 쥐고 있어서, 사진을 여는 동안에도 연결 하나를 차지한다.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ShopperOrderDetailDto doorDelivered(AuthUser user, long orderId, MultipartFile photo) {
        user.requireRole(Role.SHOPPER);
        ShopperOrderRowDto opened = readCommitted.execute(tx -> loadOrder(orderId));
        requireOwner(user, opened);
        if (photo == null || photo.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "배달 완료 사진이 필요해요.");
        }
        transition(() -> OrderStateMachine.complete(status(opened)));
        byte[] jpeg = toUploadJpeg(photo);
        return readCommitted.execute(tx -> completeAtDoor(user, orderId, jpeg));
    }

    /** 주문을 잠그고 다시 확인한 뒤, 이미 JPEG 로 만든 사진을 저장하고 수령 완료로 바꾼다. 트랜잭션 안에서 부른다. */
    private ShopperOrderDetailDto completeAtDoor(AuthUser user, long orderId, byte[] jpeg) {
        ShopperOrderRowDto order = lockOwnedOrder(user, orderId);
        transition(() -> OrderStateMachine.complete(status(order)));
        String photoUrl = saveUpload("door", orderId, jpeg);
        if (mapper.markCompleted(orderId, photoUrl) == 0) {
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        mapper.insertStatusHistory(orderId, OrderStatus.COMPLETED.name(), user.id());
        // 상품 목록 "많이 주문한 순"에는 바로, 앱 카탈로그 인기도에는 새벽 버전 올리기 뒤에 반영된다.
        // 소분 주문은 낱개 수량이라 묶음 수량과 섞이지 않게 뺀다.
        if (order.getSplitRoomId() == null) {
            mapper.addPickedQuantityToProducts(orderId);
        }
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

    private ShopperOrderRowDto loadOrder(long orderId) {
        ShopperOrderRowDto order = mapper.selectOrder(orderId);
        if (order == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return order;
    }

    /**
     * 쇼퍼의 한 동작이 처리할 주문을 잠그고 읽는다. 일반 주문이면 그 주문 하나, 소분 주문이면 방의 취소되지 않은 주문 전부다.
     * 소분 주문이면 방을 먼저 잠근다. 주문의 방은 바뀌지 않으므로 잠그기 전에 읽어도 된다.
     * 연 주문만 품절로 취소됐고 방의 다른 주문이 남아 있으면, 남은 주문을 계속 처리하게 취소된 주문은 뺀다.
     */
    private List<ShopperOrderRowDto> lockOrders(long orderId) {
        return lockOrders(loadOrder(orderId));
    }

    /** opened 는 잠그지 않고 읽은 주문이다. 방 번호만 쓰고, 상태와 담당 쇼퍼는 잠근 뒤에 읽은 값으로 본다. */
    private List<ShopperOrderRowDto> lockOrders(ShopperOrderRowDto opened) {
        Long splitRoomId = opened.getSplitRoomId();
        if (splitRoomId != null) {
            splitRoomMapper.lockRoom(splitRoomId);
        }
        List<ShopperOrderRowDto> orders = mapper.lockOrders(opened.getId(), splitRoomId);
        List<ShopperOrderRowDto> remaining = orders.stream()
                .filter(order -> !(status(order) == OrderStatus.CANCELED && order.getShopperId() != null))
                .toList();
        return remaining.isEmpty() ? orders : remaining;
    }

    /**
     * 담당 쇼퍼인지 잠그지 않고 먼저 본 뒤에 잠근다. 담당이 아닌 쇼퍼가 요청을 되풀이해
     * 남의 주문과 소분 방을 잠가 두지 못한다. 방의 주문은 한 쇼퍼가 함께 맡으므로 연 주문만 보면 된다.
     * 잠근 뒤에도 다시 확인한다.
     */
    private List<ShopperOrderRowDto> lockOwnedOrders(AuthUser user, long orderId) {
        user.requireRole(Role.SHOPPER);
        ShopperOrderRowDto opened = loadOrder(orderId);
        requireOwner(user, opened);
        List<ShopperOrderRowDto> orders = lockOrders(opened);
        orders.forEach(order -> requireOwner(user, order));
        return orders;
    }

    /** 소분 주문이어도 연 주문 하나만 처리하는 동작이 쓴다. 잠그는 순서는 다른 동작과 같다. */
    private ShopperOrderRowDto lockOwnedOrder(AuthUser user, long orderId) {
        return lockOwnedOrders(user, orderId).stream()
                .filter(order -> order.getId() == orderId)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_STATUS));
    }

    /**
     * 이 주문의 담당 쇼퍼여야 한다.
     * 회원권 승인은 보지 않는다. 승인된 쇼퍼만 주문을 맡을 수 있고, 배송 중에 승인이 만료돼도 맡은 주문은 끝내야 한다.
     */
    private static void requireOwner(AuthUser user, ShopperOrderRowDto order) {
        if (order.getShopperId() == null || order.getShopperId() != user.id()) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }

    private static boolean isRecruiting(ShopperOrderRowDto order) {
        return order.getSplitRoomStatus() == SplitRoomStatus.OPEN;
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

    /** 장 볼 품목. 일반 주문이면 그 주문의 품목, 소분 주문이면 방 전체에서 살 묶음이다. */
    private List<ShopperOrderItemRowDto> itemsToShop(long orderId, Long splitRoomId) {
        return splitRoomId == null ? mapper.selectItems(orderId) : mapper.selectSplitRoomItems(splitRoomId);
    }

    private record ProcessedItem(ShopperOrderRowDto order, ShopperOrderItemRowDto item) {
    }

    /**
     * 장 볼 품목 하나를 담음·품절로 바꾸고, 바뀐 주문과 그 주문의 품목을 돌려준다.
     * 소분 주문이면 방에서 같은 상품을 고른 주문을 모두 바꾼다.
     */
    private List<ProcessedItem> processItem(List<ShopperOrderRowDto> orders, long orderItemId, OrderItemStatus next) {
        ShopperOrderRowDto first = orders.getFirst();
        ShopperOrderItemRowDto target = itemsToShop(first.getId(), first.getSplitRoomId()).stream()
                .filter(i -> i.getId() == orderItemId)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        List<ProcessedItem> processed = new ArrayList<>();
        for (ShopperOrderRowDto order : orders) {
            for (ShopperOrderItemRowDto item : mapper.selectItems(order.getId())) {
                boolean selected = order.getSplitRoomId() == null
                        ? item.getId() == orderItemId
                        : item.getProductId() == target.getProductId();
                if (!selected) {
                    continue;
                }
                transition(() -> OrderStateMachine.processItem(
                        status(order), OrderItemStatus.valueOf(item.getStatus()), next));
                if (mapper.updateItemStatus(order.getId(), item.getId(), next.name()) == 0) {
                    throw new BusinessException(ErrorCode.INVALID_STATUS);
                }
                processed.add(new ProcessedItem(order, item));
            }
        }
        if (processed.isEmpty()) {
            // 이 상품을 고른 주문이 모두 품절로 취소됐다. 이미 처리한 상품이다.
            throw new BusinessException(ErrorCode.INVALID_STATUS);
        }
        return processed;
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
     * 올라온 사진을 읽어 JPEG 로 다시 만든다. 공개 주소로 내려가므로 올라온 바이트를 그대로 저장하지 않는다
     * (요청의 Content-Type 은 믿지 않는다. 사진이 아니면 INVALID_INPUT, 촬영 위치 같은 EXIF 는 빠진다).
     * 트랜잭션 밖에서 부른다.
     */
    private static byte[] toUploadJpeg(MultipartFile file) {
        try {
            return ImageReencoder.toJpeg(file.getBytes(), UPLOAD_PHOTO_MAX_SIDE);
        } catch (IOException e) {
            throw new UncheckedIOException("올라온 사진을 읽지 못했습니다", e);
        }
    }

    /**
     * 업로드 폴더의 folder 아래에 {주문id}-{uuid}.jpg 로 저장하고, 내려줄 URL 경로(/uploads/folder/파일명)를 돌려준다.
     * jpeg 는 {@link #toUploadJpeg} 가 만든 바이트다. 트랜잭션이 롤백되면 방금 저장한 파일을 지운다.
     */
    private String saveUpload(String folder, long orderId, byte[] jpeg) {
        try {
            Path dir = uploadDir.resolve(folder);
            Files.createDirectories(dir);
            String fileName = orderId + "-" + UUID.randomUUID() + ImageReencoder.EXTENSION;
            Path saved = dir.resolve(fileName).toAbsolutePath();
            // 쓰다가 실패해 덜 써진 파일도 지워지도록 저장하기 전에 등록한다.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        deleteQuietly(saved);
                    }
                }
            });
            Files.write(saved, jpeg);
            return UPLOAD_URL_PREFIX + folder + "/" + fileName;
        } catch (IOException e) {
            throw new UncheckedIOException("업로드 파일을 저장하지 못했습니다: " + folder, e);
        }
    }

    /** 이미 끝난 요청을 실패로 만들지 않도록 삭제 예외는 경고 로그로 끝낸다. */
    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("업로드 파일을 지우지 못했습니다: {}, 원인={}", file.getFileName(), e.getClass().getSimpleName());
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

    /**
     * 전화번호·요청 사항(공동현관 비밀번호 등)·전체 주소는 쇼퍼가 맡아 일하는 동안에만 준다({@link #isCustomerInfoVisible}).
     * 수락 전과 배달 완료·취소 뒤에는 전화번호·요청 사항을 빼고 주소는 동이나 길 이름까지만 준다.
     */
    private ShopperOrderDetailDto detail(long orderId) {
        ShopperOrderRowDto o = mapper.selectOrder(orderId);
        List<ShopperOrderItemRowDto> itemRows = itemsToShop(orderId, o.getSplitRoomId());
        List<ShopperOrderItemDto> items = itemRows.stream()
                .map(i -> new ShopperOrderItemDto(i.getId(), i.getProductId(), i.getProductName(),
                        i.getQuantity(), i.getUnitPrice(), i.getZone(), i.getStatus(), i.getImage(),
                        i.getReceiptPrice()))
                .toList();
        boolean visible = isCustomerInfoVisible(o);
        // 장보기 중에도 final_amount 가 환불 반영으로 바뀌므로, 결제 금액은 결제 시각이 있을 때만 보여 준다.
        Integer paidAmount = o.getPaidAt() == null ? null : o.getFinalAmount();
        int itemsAmount = o.getItemAmount();
        int refundAmount = o.getRefundAmount();
        LocalDateTime paidAt = o.getPaidAt();
        if (o.getSplitRoomId() != null) {
            // 쇼퍼에게는 한 사람의 몫이 아니라 매장에서 살 묶음의 금액을 보여 준다.
            itemsAmount = itemRows.stream().mapToInt(ShopperOrderItemRowDto::getUnitPrice).sum();
            refundAmount = itemRows.stream()
                    .filter(i -> OrderItemStatus.valueOf(i.getStatus()) == OrderItemStatus.SOLD_OUT)
                    .mapToInt(ShopperOrderItemRowDto::getUnitPrice).sum();
            // 연 주문만 품절로 취소됐으면 결제 시각이 없다. 방의 주문은 함께 결제되므로 다른 주문의 시각을 쓴다.
            paidAt = mapper.selectSplitRoomOrders(List.of(o.getSplitRoomId())).stream()
                    .map(ShopperOrderRowDto::getPaidAt).filter(Objects::nonNull).findFirst().orElse(null);
            paidAmount = paidAt == null ? null : itemsAmount - refundAmount;
        }
        // 보관함이 없어져 lockerName·lockerAddress 는 null 로 준다. TODO: 앱에서 필드를 지우면 함께 제거
        return new ShopperOrderDetailDto(o.getId(), o.getStoreName(), o.getStatus(), RECEIVE_TYPE_DELIVERY,
                customerDisplayName(o), visible ? o.getCustomerPhone() : null,
                visibleAddress(o), null, null,
                visible ? o.getRequestNote() : null, o.getArrivedAt(), items, itemsAmount, refundAmount, paidAmount,
                paidAt, o.getCompletedAt(), o.getCreatedAt(),
                o.getReceiptMatchCount(), o.getReceiptTotal(),
                o.getStoreLat().doubleValue(), o.getStoreLng().doubleValue(),
                o.getDeliveryDate(), o.getDeliveryTime(), splitRooms(List.of(o)).get(o.getSplitRoomId()));
    }

    private List<ShopperOrderSummaryDto> toSummaries(List<ShopperOrderRowDto> orders) {
        Map<Long, ShopperSplitRoomDto> rooms = splitRooms(orders);
        return orders.stream().map(o -> toSummary(o, rooms.get(o.getSplitRoomId()))).toList();
    }

    private static ShopperOrderSummaryDto toSummary(ShopperOrderRowDto o, ShopperSplitRoomDto splitRoom) {
        return new ShopperOrderSummaryDto(o.getId(), o.getStoreName(), o.getStatus(), RECEIVE_TYPE_DELIVERY,
                customerDisplayName(o), o.getItemCount(), o.getCreatedAt(), neighborhood(o.getAddress()),
                o.getStoreLat().doubleValue(), o.getStoreLng().doubleValue(),
                o.getDeliveryDate(), o.getDeliveryTime(), splitRoom);
    }

    private Map<Long, ShopperSplitRoomDto> splitRooms(List<ShopperOrderRowDto> orders) {
        Set<Long> roomIds = orders.stream()
                .map(ShopperOrderRowDto::getSplitRoomId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (roomIds.isEmpty()) {
            return Collections.emptyMap(); // Map.of() 는 get(null) 에서 예외를 던진다
        }
        Map<Long, List<ShopperSplitRoomProductDto>> products = mapper.selectSplitRoomProducts(roomIds).stream()
                .collect(Collectors.groupingBy(ShopperSplitRoomProductRowDto::splitRoomId, Collectors.mapping(
                        p -> new ShopperSplitRoomProductDto(p.productId(), p.productName(), p.bundlePrice(), p.bundleCount()),
                        Collectors.toList())));
        Map<Long, List<ShopperSplitRoomItemDto>> items = mapper.selectSplitRoomOrderItems(roomIds).stream()
                .collect(Collectors.groupingBy(ShopperSplitRoomItemRowDto::orderId, Collectors.mapping(
                        i -> new ShopperSplitRoomItemDto(i.productId(), i.productName(), i.quantity()),
                        Collectors.toList())));
        return mapper.selectSplitRoomOrders(roomIds).stream()
                .collect(Collectors.groupingBy(ShopperOrderRowDto::getSplitRoomId)).entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey,
                        room -> toSplitRoom(room.getValue(),
                                products.getOrDefault(room.getKey(), List.of()), items)));
    }

    private static ShopperSplitRoomDto toSplitRoom(List<ShopperOrderRowDto> roomOrders,
                                                   List<ShopperSplitRoomProductDto> products,
                                                   Map<Long, List<ShopperSplitRoomItemDto>> items) {
        List<ShopperOrderRowDto> remaining = roomOrders.stream()
                .filter(o -> status(o) != OrderStatus.CANCELED).toList();
        List<ShopperOrderRowDto> orders = remaining.isEmpty() ? roomOrders : remaining;
        ShopperOrderRowDto room = orders.getFirst();
        // 출발한 뒤에는 주문마다 상태가 다르다. 가장 덜 진행된 주문이 방 전체의 상태다.
        OrderStatus status = orders.stream().map(ShopperOrderServiceImpl::status)
                .min(Comparator.naturalOrder()).orElseThrow();
        return new ShopperSplitRoomDto(room.getSplitRoomId(), room.getSplitRoomTitle(), status.name(), products,
                orders.stream()
                        .sorted(Comparator.comparingInt(ShopperOrderServiceImpl::distanceFromStoreM))
                        .map(o -> new ShopperSplitRoomOrderDto(o.getId(), customerDisplayName(o),
                                items.getOrDefault(o.getId(), List.of()), visibleAddress(o),
                                isCustomerInfoVisible(o) ? distanceFromStoreM(o) : null, o.getStatus()))
                        .toList());
    }

    private static int distanceFromStoreM(ShopperOrderRowDto o) {
        return DeliveryRangeChecker.distanceM(
                o.getStoreLat().doubleValue(), o.getStoreLng().doubleValue(),
                o.getAddressLat().doubleValue(), o.getAddressLng().doubleValue());
    }

    private static boolean isAssigned(ShopperOrderRowDto o) {
        return o.getShopperId() != null;
    }

    /**
     * 고객 전화번호·요청 사항·전체 주소·매장에서의 거리를 쇼퍼에게 줄지. 담당 쇼퍼가 있고 그 쇼퍼가 일하는 중
     * ({@link OrderStatus#isShopperWorking}, 배정부터 배송 중까지)일 때만 준다. 배달을 마쳤거나 취소된 주문은 다시 가린다.
     * 고객에게 쇼퍼 전화번호를 주는 기준과 같다. 소분 방은 주문마다 따로 본다.
     * 거리도 가리는 것은 길 이름과 매장에서의 거리를 함께 알면 배송지가 한두 곳으로 좁혀지기 때문이다.
     */
    private static boolean isCustomerInfoVisible(ShopperOrderRowDto o) {
        return isAssigned(o) && status(o).isShopperWorking();
    }

    private static String visibleAddress(ShopperOrderRowDto o) {
        return isCustomerInfoVisible(o) ? o.getAddress() : neighborhood(o.getAddress());
    }

    /**
     * 쇼퍼에게는 고객 실명을 보내지 않는다. 닉네임, 없으면 가린 실명("김○○")이다.
     * 배송에는 주소와 전화번호를 쓰고, 쇼퍼 앱도 이름을 표시에만 쓴다.
     */
    private static String customerDisplayName(ShopperOrderRowDto o) {
        return NameMasker.displayName(o.getCustomerNickname(), o.getCustomerName());
    }

    /**
     * 정확한 주소 대신 수락 전과 배달 완료·취소 뒤에 보여 줄 동네: 동(읍·면·리·가)까지, 도로명 주소는 길 이름까지.
     * 예: "대구 북구 침산동 12-3 2층" → "대구 북구 침산동", "대구광역시 북구 침산로 1 101동" → "대구광역시 북구 침산로".
     * 건물 번호·아파트 동·호수는 주지 않는다. 쇼퍼 앱의 SplitRooms.kt 도 같은 규칙으로 화면에 적는다.
     */
    static String neighborhood(String address) {
        if (address == null || address.isBlank()) {
            return null;
        }
        String[] words = address.trim().split("\\s+");
        int end = Math.min(2, words.length);
        while (end < words.length && words[end].matches("[^0-9]+[구군읍면동리가로길]")) {
            end++;
            if (!words[end - 1].matches(".+[구군읍면]")) {
                break;
            }
        }
        return String.join(" ", List.of(words).subList(0, end));
    }

}
