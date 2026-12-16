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
    void 구조화_응답을_3줄_요약으로_파싱한다() {
        GeneratedSummaryDto summary = GmsReviewSummaryClient.parse(response(
                "{\"pros\":\" 쫄깃하고 든든해요 \",\"cons\":\"" + "가".repeat(49) + "요\",\"recommendedFor\":\"아침을 간단히 하고 싶은 분\"}"));

        assertThat(summary.pros()).isEqualTo("쫄깃하고 든든해요");
        assertThat(summary.cons()).hasSize(50);
        assertThat(summary.recommendedFor()).isEqualTo("아침을 간단히 하고 싶은 분");
    }

    @Test
    void 항목이_50자를_넘으면_자르지_않고_실패로_본다() {
        assertThatThrownBy(() -> GmsReviewSummaryClient.parse(response(
                "{\"pros\":\"좋아요\",\"cons\":\"" + "가".repeat(51) + "\",\"recommendedFor\":\"아침을 드실 분\"}")))
                .isInstanceOf(ReviewSummaryException.class);
    }

    @Test
    void 두_문장을_붙이거나_끝맺음이_어긋나면_실패로_본다() {
        String twoSentences = "{\"pros\":\"맛있어요 그리고 양이 많아요\",\"cons\":\"보관 자리가 필요해요\",\"recommendedFor\":\"아침을 챙기려는 분\"}";
        String recWithoutBun = "{\"pros\":\"요거트에 넣기 좋아요\",\"cons\":\"보관 자리가 필요해요\",\"recommendedFor\":\"아침용으로 추천해요\"}";
        String fine = "{\"pros\":\"요거트에 넣기 좋아요\",\"cons\":\"보관 자리가 필요해요\",\"recommendedFor\":\"아침을 챙기려는 분\"}";

        assertThatThrownBy(() -> GmsReviewSummaryClient.parse(response(twoSentences))).isInstanceOf(ReviewSummaryException.class);
        assertThatThrownBy(() -> GmsReviewSummaryClient.parse(response(recWithoutBun))).isInstanceOf(ReviewSummaryException.class);
        assertThat(GmsReviewSummaryClient.parse(response(fine)).pros()).isEqualTo("요거트에 넣기 좋아요");
    }

    @Test
    void 모델_이름이_비어_있으면_기본_모델을_쓴다() {
        GmsReviewSummaryClient client = new GmsReviewSummaryClient("key", " ", "http://localhost", java.time.Duration.ofSeconds(1));

        assertThat(client.modelName()).isEqualTo(GmsReviewSummaryClient.DEFAULT_MODEL);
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
