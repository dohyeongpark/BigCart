package com.bigcart.server.order.domain;

import static com.bigcart.server.order.domain.OrderItemStatus.*;
import static com.bigcart.server.order.domain.OrderStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;

class OrderStateMachineTest {

    @Test
    void 접수부터_수령까지_정상_흐름을_따라간다() {
        OrderStatus s = OrderStateMachine.accept(PLACED);
        s = OrderStateMachine.startShopping(s);
        OrderItemStatus a = OrderStateMachine.processItem(s, PENDING, PICKED);
        OrderItemStatus b = OrderStateMachine.processItem(s, PENDING, SOLD_OUT);
        s = OrderStateMachine.pay(s, List.of(a, b));
        s = OrderStateMachine.depart(s);
        s = OrderStateMachine.complete(s);
        assertThat(s).isEqualTo(COMPLETED);
    }

    @Test
    void 접수_상태에서만_고객이_취소할_수_있다() {
        assertThat(OrderStateMachine.cancelByCustomer(PLACED)).isEqualTo(CANCELED);
        assertThatThrownBy(() -> OrderStateMachine.cancelByCustomer(ASSIGNED))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 장보기_중_모든_품목이_품절이면_자동_취소된다() {
        assertThat(OrderStateMachine.autoCancelAllSoldOut(SHOPPING, List.of(SOLD_OUT, SOLD_OUT)))
                .isEqualTo(CANCELED);
    }

    @Test
    void 대기_품목이_남아_있으면_결제를_거부한다() {
        assertThatThrownBy(() -> OrderStateMachine.pay(SHOPPING, List.of(PICKED, PENDING)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 모든_품목이_품절이면_결제를_거부한다() {
        assertThatThrownBy(() -> OrderStateMachine.pay(SHOPPING, List.of(SOLD_OUT, SOLD_OUT)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 장보기_중이_아니면_품목을_처리할_수_없다() {
        assertThatThrownBy(() -> OrderStateMachine.processItem(ASSIGNED, PENDING, PICKED))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 한_번_처리한_품목은_되돌릴_수_없다() {
        assertThatThrownBy(() -> OrderStateMachine.processItem(SHOPPING, PICKED, SOLD_OUT))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> OrderStateMachine.processItem(SHOPPING, SOLD_OUT, PENDING))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 수령_완료나_취소_상태에서는_더_이상_전이할_수_없다() {
        assertThat(COMPLETED.allowedNext()).isEmpty();
        assertThat(CANCELED.allowedNext()).isEmpty();
        assertThatThrownBy(() -> OrderStateMachine.complete(COMPLETED)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> OrderStateMachine.accept(CANCELED)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 쇼퍼가_맡아_일하는_상태는_배정부터_배송_중까지다() {
        assertThat(java.util.Arrays.stream(OrderStatus.values()).filter(OrderStatus::isShopperWorking))
                .containsExactly(ASSIGNED, SHOPPING, PAID, DELIVERING);
    }
}
