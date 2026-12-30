package com.bigcart.server.review.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.review.dto.GeneratedSummaryDto;
import com.bigcart.server.review.dto.ReviewInputDto;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class ChatCompletionsReviewSummaryClientTest {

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

        assertThat(ChatCompletionsReviewSummaryClient.parse(response(summary(" 쫄깃하고 든든해요 ", fiftyChars, "아침을 간단히 하고 싶은 분"))))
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

        assertThat(examples).isNotEmpty().allSatisfy(example -> ChatCompletionsReviewSummaryClient.parse(response(example)));
    }

    @Test
    void 키가_비어_있으면_요약을_만들_수_없는_상태로_알린다() {
        Duration timeout = Duration.ofSeconds(1);
        assertThat(new ChatCompletionsReviewSummaryClient("", "", "", timeout).isEnabled()).isFalse();
        assertThat(new ChatCompletionsReviewSummaryClient("  ", "", "", timeout).isEnabled()).isFalse();
        assertThat(new ChatCompletionsReviewSummaryClient("test-key", "", "", timeout).isEnabled()).isTrue();
    }

    @Test
    void 모델_이름이_비어_있으면_기본_모델을_쓴다() {
        ChatCompletionsReviewSummaryClient client = client(" ", "http://localhost");

        assertThat(client.modelName()).isEqualTo(ChatCompletionsReviewSummaryClient.DEFAULT_MODEL);
    }

    @Test
    void 주소가_비어_있으면_OpenAI_주소를_쓴다() {
        assertThat(client("gpt-5.4-nano", "").url()).isEqualTo("https://api.openai.com/v1/chat/completions");
        assertThat(client("gpt-5.4-nano", null).url()).isEqualTo(ChatCompletionsReviewSummaryClient.DEFAULT_URL);
    }

    @Test
    void 주소와_모델을_넣으면_그_값을_그대로_쓴다() {
        ChatCompletionsReviewSummaryClient client = client("other-model", "https://ai.example.com/v1/chat/completions");

        assertThat(client.modelName()).isEqualTo("other-model");
        assertThat(client.url()).isEqualTo("https://ai.example.com/v1/chat/completions");
    }

    @Test
    void 항목이_비었거나_JSON_이_깨지면_실패로_본다() {
        assertRejected(summary("좋아요", "", "아침을 드실 분"));
        assertThatThrownBy(() -> ChatCompletionsReviewSummaryClient.parse("{\"choices\":[]}"))
                .isInstanceOf(ReviewSummaryException.class);
        assertRejected("요약 JSON 이 아님");
    }

    @Test
    void 요청은_상품_이름과_후기를_보내고_세_항목을_순서대로_strict_모드로_요구한다() {
        JsonNode body = JsonMapper.builder().build().valueToTree(
                ChatCompletionsReviewSummaryClient.requestBody("gpt-5.4-nano", "통새우만두", List.of(new ReviewInputDto(5, "맛있어요"))));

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

    /** 운영에서 값이 들어오는 길(환경 변수 → application.properties → 생성자)을 DB 없이 확인한다. */
    @Test
    void 환경_변수로_넣은_주소와_모델이_클라이언트까지_전달된다() {
        configured("AI_API_URL=https://ai.example.com/v1/chat/completions", "AI_MODEL=other-model").run(context -> {
            ChatCompletionsReviewSummaryClient client = context.getBean(ChatCompletionsReviewSummaryClient.class);
            assertThat(client.url()).isEqualTo("https://ai.example.com/v1/chat/completions");
            assertThat(client.modelName()).isEqualTo("other-model");
        });
    }

    /** compose.prod.yaml 은 .env 에 없는 값을 빈 문자열로 넘긴다. */
    @Test
    void 환경_변수가_빈_값이면_기본_주소와_기본_모델을_쓴다() {
        configured("AI_API_URL=", "AI_MODEL=").run(context -> {
            ChatCompletionsReviewSummaryClient client = context.getBean(ChatCompletionsReviewSummaryClient.class);
            assertThat(client.url()).isEqualTo(ChatCompletionsReviewSummaryClient.DEFAULT_URL);
            assertThat(client.modelName()).isEqualTo(ChatCompletionsReviewSummaryClient.DEFAULT_MODEL);
        });
    }

    /** application.properties 를 읽고 이 클라이언트만 띄운다. 시스템 속성이 환경 변수 자리를 대신한다. */
    private static ApplicationContextRunner configured(String... environment) {
        return new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withInitializer(context -> context.getBeanFactory()
                        .setConversionService(ApplicationConversionService.getSharedInstance()))
                .withUserConfiguration(ChatCompletionsReviewSummaryClient.class)
                .withSystemProperties(environment);
    }

    private static ChatCompletionsReviewSummaryClient client(String model, String url) {
        return new ChatCompletionsReviewSummaryClient("key", model, url, java.time.Duration.ofSeconds(1));
    }

    private static void assertRejected(String summaryJson) {
        assertThatThrownBy(() -> ChatCompletionsReviewSummaryClient.parse(response(summaryJson)))
                .isInstanceOf(ReviewSummaryException.class);
    }
}
