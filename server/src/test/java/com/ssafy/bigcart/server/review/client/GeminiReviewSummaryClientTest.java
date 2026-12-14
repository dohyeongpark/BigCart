package com.ssafy.bigcart.server.review.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.bigcart.server.review.dto.GeneratedSummaryDto;
import org.junit.jupiter.api.Test;

class GeminiReviewSummaryClientTest {

    /** generateContent 응답 모양: candidates[0].content.parts[0].text 에 구조화 JSON 이 문자열로 들어 있다. */
    static String response(String summaryJson) {
        String escaped = summaryJson.replace("\\", "\\\\").replace("\"", "\\\"");
        return "{\"candidates\":[{\"content\":{\"role\":\"model\",\"parts\":[{\"text\":\"" + escaped + "\"}]}}]}";
    }

    @Test
    void 구조화_응답을_3줄_요약으로_파싱하고_40자를_넘으면_자른다() {
        String longCons = "가".repeat(45);
        GeneratedSummaryDto summary = GeminiReviewSummaryClient.parse(response(
                "{\"pros\":\" 쫄깃하고 든든해요 \",\"cons\":\"" + longCons + "\",\"recommendedFor\":\"아침을 간단히 하고 싶은 분\"}"));

        assertThat(summary.pros()).isEqualTo("쫄깃하고 든든해요");
        assertThat(summary.cons()).hasSize(40);
        assertThat(summary.recommendedFor()).isEqualTo("아침을 간단히 하고 싶은 분");
    }

    @Test
    void 항목이_비었거나_JSON_이_깨지면_실패로_본다() {
        assertThatThrownBy(() -> GeminiReviewSummaryClient.parse(response("{\"pros\":\"좋아요\",\"cons\":\"\"}")))
                .isInstanceOf(ReviewSummaryException.class);
        assertThatThrownBy(() -> GeminiReviewSummaryClient.parse("{\"candidates\":[]}"))
                .isInstanceOf(ReviewSummaryException.class);
        assertThatThrownBy(() -> GeminiReviewSummaryClient.parse(response("요약 JSON 이 아님")))
                .isInstanceOf(ReviewSummaryException.class);
    }
}
