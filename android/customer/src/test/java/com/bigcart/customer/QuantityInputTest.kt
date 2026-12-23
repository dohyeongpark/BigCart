package com.bigcart.customer

import com.bigcart.customer.ui.groupbuy.typedQuantity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 소분 수량 칸에 숫자를 직접 적을 때의 규칙. */
class QuantityInputTest {
    @Test fun `범위 안의 숫자는 그대로다`() = assertEquals(7, typedQuantity("7", 1, 12))

    @Test fun `남은 수량보다 많이 적으면 최대 수량이 된다`() = assertEquals(12, typedQuantity("99", 1, 12))

    @Test fun `최소 수량보다 적게 적으면 최소 수량이 된다`() = assertEquals(1, typedQuantity("0", 1, 12))

    @Test fun `0개를 둘 수 있는 칸은 0 을 받는다`() = assertEquals(0, typedQuantity("0", 0, 12))

    @Test fun `숫자가 아닌 글자는 버린다`() = assertEquals(3, typedQuantity(" 3개-", 0, 12))

    @Test fun `칸을 비우면 수량을 바꾸지 않는다`() {
        assertNull(typedQuantity("", 0, 12))
        assertNull(typedQuantity("개", 0, 12))
    }

    @Test fun `긴 숫자는 앞 세 자리만 본다`() = assertEquals(123, typedQuantity("12345", 0, 999))
}
