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

    static String summary(String feature, String goodToKnow, String recommendedFor) {
        return "{\"feature\":\"" + feature + "\",\"goodToKnow\":\"" + goodToKnow
                + "\",\"recommendedFor\":\"" + recommendedFor + "\"}";
    }

    @Test
    void 두_문장을_줄바꿈으로_이어_제품_특징으로_만든다() {
        String fiftyChars = "가".repeat(49) + "요";

        assertThat(GmsReviewSummaryClient.parse(response(summary(" 쫄깃하고 든든해요 ", fiftyChars, "아침을 간단히 하고 싶은 분"))))
                .isEqualTo(new GeneratedSummaryDto("쫄깃하고 든든해요\n" + fiftyChars, "아침을 간단히 하고 싶은 분"));
    }

    @Test
    void 항목이_50자를_넘으면_자르지_않고_실패로_본다() {
        assertRejected(summary("좋아요", "가".repeat(50) + "요", "아침을 드실 분"));
    }

    @Test
    void 한_항목에_두_문장을_쓰거나_끝맺음이_어긋나면_실패로_본다() {
        assertRejected(summary("맛있어요 그리고 양이 많아요", "보관 자리가 필요해요", "아침을 챙기려는 분"));
        assertRejected(summary("요거트에 넣기 좋아요", "보관 자리가 필요해요", "아침용으로 추천해요"));
    }

    @Test
    void 프롬프트에_적은_예시는_모두_서버_검사를_통과한다() {
        List<String> examples = ReviewSummaryPrompt.SYSTEM_INSTRUCTION.lines().filter(l -> l.startsWith("{")).toList();

        assertThat(examples).isNotEmpty().allSatisfy(example -> GmsReviewSummaryClient.parse(response(example)));
    }

    @Test
    void 모델_이름이_비어_있으면_기본_모델을_쓴다() {
        GmsReviewSummaryClient client = new GmsReviewSummaryClient("key", " ", "http://localhost", java.time.Duration.ofSeconds(1));

        assertThat(client.modelName()).isEqualTo(GmsReviewSummaryClient.DEFAULT_MODEL);
    }

    @Test
    void 항목이_비었거나_JSON_이_깨지면_실패로_본다() {
        assertRejected(summary("좋아요", "", "아침을 드실 분"));
        assertThatThrownBy(() -> GmsReviewSummaryClient.parse("{\"choices\":[]}"))
                .isInstanceOf(ReviewSummaryException.class);
        assertRejected("요약 JSON 이 아님");
    }

    @Test
    void 요청은_상품_이름과_후기를_보내고_세_항목을_순서대로_strict_모드로_요구한다() {
        JsonNode body = JsonMapper.builder().build().valueToTree(
                GmsReviewSummaryClient.requestBody("gpt-5.4-nano", "통새우만두", List.of(new ReviewInputDto(5, "맛있어요"))));

        JsonNode jsonSchema = body.path("response_format").path("json_schema");
        assertThat(body.path("response_format").path("type").asString()).isEqualTo("json_schema");
        assertThat(jsonSchema.path("strict").asBoolean()).isTrue();
        assertThat(jsonSchema.path("schema").path("additionalProperties").asBoolean(true)).isFalse();
        assertThat(jsonSchema.path("schema").path("required"))
                .extracting(JsonNode::asString)
                .containsExactlyInAnyOrder("feature", "goodToKnow", "recommendedFor");
        assertThat(jsonSchema.path("schema").path("properties").propertyNames())
                .containsExactly("feature", "goodToKnow", "recommendedFor");
        assertThat(body.path("messages").path(1).path("content").asString()).isEqualTo("""
                다음은 '통새우만두'의 구매 후기 1개예요 (평점 1~5).
                - [5점] 맛있어요

                위 후기를 feature, goodToKnow, recommendedFor 세 항목의 JSON 으로 정리해 주세요.""");
    }

    private static void assertRejected(String summaryJson) {
        assertThatThrownBy(() -> GmsReviewSummaryClient.parse(response(summaryJson)))
                .isInstanceOf(ReviewSummaryException.class);
    }
}
