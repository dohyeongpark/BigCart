package com.bigcart.server.shopper.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ShopperOrderServiceImplTest {

    /** 문 앞 사진의 JPEG 변환·저장·롤백 삭제는 {@link DoorPhotoStorageTest} 가 본다. */

    /** 쇼퍼 앱 SplitDeliveryTest 와 같은 예시다. */
    @Test
    void 배송지는_수락_전에_동이나_길_이름까지만_준다() {
        assertThat(ShopperOrderServiceImpl.neighborhood("대구 북구 침산동 12-3 2층")).isEqualTo("대구 북구 침산동");
        assertThat(ShopperOrderServiceImpl.neighborhood("대구 수성구 범어동 ○○아파트 101동")).isEqualTo("대구 수성구 범어동");
        assertThat(ShopperOrderServiceImpl.neighborhood("대구광역시 북구 침산로 1 101동")).isEqualTo("대구광역시 북구 침산로");
        assertThat(ShopperOrderServiceImpl.neighborhood(" 대구 수성구  달구벌대로 12, 101동 1001호"))
                .isEqualTo("대구 수성구 달구벌대로");
        assertThat(ShopperOrderServiceImpl.neighborhood("경기 성남시 분당구 정자동 5")).isEqualTo("경기 성남시 분당구 정자동");
        assertThat(ShopperOrderServiceImpl.neighborhood("경북 경산시 하양읍 대학로 13")).isEqualTo("경북 경산시 하양읍 대학로");
        assertThat(ShopperOrderServiceImpl.neighborhood("대구 북구 123-4")).isEqualTo("대구 북구");
        assertThat(ShopperOrderServiceImpl.neighborhood("대구광역시 북구")).isEqualTo("대구광역시 북구");
        assertThat(ShopperOrderServiceImpl.neighborhood(" ")).isNull();
        assertThat(ShopperOrderServiceImpl.neighborhood(null)).isNull();
    }
}
