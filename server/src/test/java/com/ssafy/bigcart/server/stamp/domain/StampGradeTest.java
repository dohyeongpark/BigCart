package com.ssafy.bigcart.server.stamp.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StampGradeTest {

    @ParameterizedTest(name = "Stamp {0}개 → {1}, 할인 {2}%, 다음 등급까지 {3}")
    @CsvSource(nullValues = "null", value = {
            "0, WELCOME, 0, 3",
            "2, WELCOME, 0, 1",
            "3, SILVER, 10, 7",
            "9, SILVER, 10, 1",
            "10, GOLD, 20, 10",
            "19, GOLD, 20, 1",
            "20, VIP, 30, null",
            "57, VIP, 30, null",
    })
    void 누적_Stamp_구간_경계에서_등급과_할인율이_바뀐다(int stamps, StampGrade grade, int percent, Integer toNext) {
        StampGrade actual = StampGrade.of(stamps);
        assertThat(actual).isEqualTo(grade);
        assertThat(actual.discountPercent()).isEqualTo(percent);
        assertThat(actual.stampsToNext(stamps)).isEqualTo(toNext);
    }
}
