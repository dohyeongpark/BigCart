package com.bigcart.server.order.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OrderStatusNoticeTest {

    @Test
    void 상태마다_고객_알림_문구가_정해져_있다() {
        assertThat(OrderStatusNotice.of(OrderStatus.PLACED))
                .isEqualTo(new OrderStatusNotice("주문이 접수됐어요", "쇼퍼를 찾고 있어요. 배정되면 알려 드릴게요."));
        assertThat(OrderStatusNotice.of(OrderStatus.ASSIGNED))
                .isEqualTo(new OrderStatusNotice("쇼퍼가 배정됐어요", "쇼퍼가 주문을 수락했어요. 곧 매장으로 가요."));
        assertThat(OrderStatusNotice.of(OrderStatus.SHOPPING))
                .isEqualTo(new OrderStatusNotice("장보기를 시작했어요", "쇼퍼가 매장에 도착해 장보기를 시작했어요."));
        assertThat(OrderStatusNotice.of(OrderStatus.PAID))
                .isEqualTo(new OrderStatusNotice("계산을 마쳤어요", "쇼퍼가 계산을 마쳤어요. 최종 결제 금액을 확인해 주세요."));
        assertThat(OrderStatusNotice.of(OrderStatus.DELIVERING))
                .isEqualTo(new OrderStatusNotice("배송을 시작했어요", "쇼퍼가 문 앞으로 출발했어요."));
        assertThat(OrderStatusNotice.of(OrderStatus.COMPLETED))
                .isEqualTo(new OrderStatusNotice("배달이 완료됐어요", "주문하신 상품이 문 앞에 도착했어요."));
        assertThat(OrderStatusNotice.of(OrderStatus.CANCELED))
                .isEqualTo(new OrderStatusNotice("주문이 취소됐어요", "요청하신 주문이 취소돼 전액 환불돼요."));
    }

    @Test
    void 모든_주문_상태에_문구가_있다() {
        for (OrderStatus status : OrderStatus.values()) {
            OrderStatusNotice notice = OrderStatusNotice.of(status);
            assertThat(notice.title()).isNotBlank();
            assertThat(notice.body()).isNotBlank();
        }
    }
}
