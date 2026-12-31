package com.bigcart.server.order.domain;

/**
 * 주문 상태가 바뀌었을 때 고객에게 보낼 알림 문구. 알림 패키지는 이 문구만 받아 저장·발송하고,
 * 주문 상태 이름은 보지 않는다.
 */
public record OrderStatusNotice(String title, String body) {

    /** 상태마다 정해 둔 고객 알림 제목과 본문. */
    public static OrderStatusNotice of(OrderStatus status) {
        return switch (status) {
            case PLACED -> new OrderStatusNotice("주문이 접수됐어요", "쇼퍼를 찾고 있어요. 배정되면 알려 드릴게요.");
            case ASSIGNED -> new OrderStatusNotice("쇼퍼가 배정됐어요", "쇼퍼가 주문을 수락했어요. 곧 매장으로 가요.");
            case SHOPPING -> new OrderStatusNotice("장보기를 시작했어요", "쇼퍼가 매장에 도착해 장보기를 시작했어요.");
            case PAID -> new OrderStatusNotice("계산을 마쳤어요", "쇼퍼가 계산을 마쳤어요. 최종 결제 금액을 확인해 주세요.");
            case DELIVERING -> new OrderStatusNotice("배송을 시작했어요", "쇼퍼가 문 앞으로 출발했어요.");
            case COMPLETED -> new OrderStatusNotice("배달이 완료됐어요", "주문하신 상품이 문 앞에 도착했어요.");
            case CANCELED -> new OrderStatusNotice("주문이 취소됐어요", "요청하신 주문이 취소돼 전액 환불돼요.");
        };
    }
}
