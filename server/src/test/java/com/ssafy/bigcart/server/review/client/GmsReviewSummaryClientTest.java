package com.ssafy.bigcart.server.review.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.bigcart.server.review.dto.GeneratedSummaryDto;
import com.ssafy.bigcart.server.review.dto.ReviewInputDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class GmsReviewSummaryClientTest {

    /** Chat Completions 응답 모양: choices[0].message.content 에 구조화 JSON 이 문자열로 들어 있다. */
    static String response(String summaryJson) {
        String escaped = summaryJson.replace("\\", "\\\\").replace("\"", "\\\"");
        return "{\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"" + escaped + "\"}}]}";
    }

    @Test
    void 구조화_응답을_3줄_요약으로_파싱하고_40자를_넘으면_자른다() {
        String longCons = "가".repeat(45);
        GeneratedSummaryDto summary = GmsReviewSummaryClient.parse(response(
                "{\"pros\":\" 쫄깃하고 든든해요 \",\"cons\":\"" + longCons + "\",\"recommendedFor\":\"아침을 간단히 하고 싶은 분\"}"));

        assertThat(summary.pros()).isEqualTo("쫄깃하고 든든해요");
        assertThat(summary.cons()).hasSize(40);
        assertThat(summary.recommendedFor()).isEqualTo("아침을 간단히 하고 싶은 분");
    }

    @Test
    void 항목이_비었거나_JSON_이_깨지면_실패로_본다() {
        assertThatThrownBy(() -> GmsReviewSummaryClient.parse(response("{\"pros\":\"좋아요\",\"cons\":\"\"}")))
                .isInstanceOf(ReviewSummaryException.class);
        assertThatThrownBy(() -> GmsReviewSummaryClient.parse("{\"choices\":[]}"))
                .isInstanceOf(ReviewSummaryException.class);
        assertThatThrownBy(() -> GmsReviewSummaryClient.parse(response("요약 JSON 이 아님")))
                .isInstanceOf(ReviewSummaryException.class);
    }

    @Test
    void 요청은_3개_항목_JSON_스키마를_strict_모드로_요구한다() {
        JsonNode body = JsonMapper.builder().build().valueToTree(
                GmsReviewSummaryClient.requestBody("gpt-5.4-nano", List.of(new ReviewInputDto(5, "맛있어요"))));

        JsonNode jsonSchema = body.path("response_format").path("json_schema");
        assertThat(body.path("response_format").path("type").asString()).isEqualTo("json_schema");
        assertThat(jsonSchema.path("strict").asBoolean()).isTrue();
        assertThat(jsonSchema.path("schema").path("additionalProperties").asBoolean(true)).isFalse();
        assertThat(jsonSchema.path("schema").path("required"))
                .extracting(JsonNode::asString)
                .containsExactlyInAnyOrder("pros", "cons", "recommendedFor");
        assertThat(body.path("messages").path(1).path("content").asString()).contains("[5점] 맛있어요");
    }
}
