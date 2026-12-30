package com.bigcart.server.review.client;

import com.bigcart.server.review.dto.GeneratedSummaryDto;
import com.bigcart.server.review.dto.ReviewInputDto;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * OpenAI 호환 Chat Completions API 를 REST 로 직접 부른다(새 의존성 없이 Spring RestClient).
 * 주소·키·모델은 서버 설정(AI_API_URL, AI_API_KEY, AI_MODEL)으로 정하므로, 같은 형식을 받는 서비스면 코드를 고치지 않고 바꿔 쓴다.
 * API 키는 서버 설정에만 둔다. 키가 비어 있으면 호출하지 않고 실패로 본다.
 */
@Component
public class ChatCompletionsReviewSummaryClient implements ReviewSummaryClient {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** AI_MODEL 이 없거나 빈 값이면 쓰는 모델. */
    static final String DEFAULT_MODEL = "gpt-5.4-nano";
    /** AI_API_URL 이 없거나 빈 값이면 쓰는 주소(OpenAI). */
    static final String DEFAULT_URL = "https://api.openai.com/v1/chat/completions";
    /**
     * 문장 중간에 "~요"로 끝난 문장이 또 있는지(두 문장을 붙였는지). "필요", "중요"처럼 낱말 안의 "요"는 빼고,
     * 세미콜론·줄바꿈도 함께 잡는다. 시드 후기 요약 200여 개로 확인한 규칙이다.
     */
    private static final Pattern SECOND_SENTENCE = Pattern.compile("(?<![필중주수소강개동])요[\\s,;.]+\\S|;|\\n");

    private final String apiKey;
    private final String model;
    private final String url;
    private final RestClient restClient;

    public ChatCompletionsReviewSummaryClient(
            @Value("${bigcart.ai.api-key:}") String apiKey,
            @Value("${bigcart.ai.model:}") String model,
            @Value("${bigcart.ai.url:}") String url,
            @Value("${bigcart.ai.timeout:PT10S}") Duration timeout) {
        this.apiKey = apiKey;
        // AI_MODEL= 이나 AI_API_URL= 처럼 빈 값으로 들어와도 기본값을 쓴다(compose 는 안 넣은 값을 빈 문자열로 넘긴다).
        this.model = model == null || model.isBlank() ? DEFAULT_MODEL : model;
        this.url = url == null || url.isBlank() ? DEFAULT_URL : url;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public GeneratedSummaryDto summarize(String productName, List<ReviewInputDto> reviews) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ReviewSummaryException("AI API 키(bigcart.ai.api-key)가 없습니다");
        }
        try {
            String response = restClient.post()
                    .uri(url)
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody(model, productName, reviews))
                    .retrieve()
                    .body(String.class);
            return parse(response);
        } catch (RestClientException e) {
            // 키가 로그에 남지 않도록 메시지에 요청 내용을 넣지 않는다.
            throw new ReviewSummaryException("AI API 호출 실패: " + e.getClass().getSimpleName(), e);
        }
    }

    @Override
    public boolean isEnabled() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String modelName() {
        return model;
    }

    String url() {
        return url;
    }

    /**
     * Chat Completions 요청 본문. 구조화 응답은 response_format 의 json_schema(strict)로 강제한다.
     * temperature·max_tokens 는 gpt-5 계열이 기본값 외에는 거부해서 넣지 않는다.
     */
    static Map<String, Object> requestBody(String model, String productName, List<ReviewInputDto> reviews) {
        return Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", ReviewSummaryPrompt.SYSTEM_INSTRUCTION),
                        Map.of("role", "user", "content", ReviewSummaryPrompt.userMessage(productName, reviews))),
                "response_format", Map.of(
                        "type", "json_schema",
                        "json_schema", Map.of(
                                "name", "review_summary",
                                "strict", true,
                                "schema", ReviewSummaryPrompt.RESPONSE_SCHEMA)));
    }

    /**
     * Chat Completions 응답에서 choices[0].message.content 의 JSON 을 꺼내 요약으로 바꾼다.
     * 모델이 따로 쓴 두 문장(feature, goodToKnow)은 여기서 제품 특징 하나로 잇는다.
     * 한 항목에 두 문장을 쓰게 하면 모델이 문장 수를 자주 어긴다.
     * 빈 값이 있거나 MAX_LINE_LENGTH 를 넘거나 문장 모양이 어긋나면 실패로 본다(어색한 문장을 보여 주지 않고 다시 만든다).
     */
    static GeneratedSummaryDto parse(String responseBody) {
        try {
            JsonNode content = JSON.readTree(responseBody == null ? "" : responseBody)
                    .path("choices").path(0).path("message").path("content");
            if (!content.isString()) {
                throw new ReviewSummaryException("AI 응답에 요약 텍스트가 없습니다");
            }
            JsonNode summary = JSON.readTree(content.asString());
            return new GeneratedSummaryDto(
                    line(summary, "feature") + "\n" + line(summary, "goodToKnow"), line(summary, "recommendedFor"));
        } catch (JacksonException e) {
            throw new ReviewSummaryException("AI 응답 JSON 파싱 실패", e);
        }
    }

    private static String line(JsonNode summary, String field) {
        JsonNode node = summary.path(field);
        String value = node.isString() ? node.asString().trim() : "";
        if (value.isEmpty()) {
            throw new ReviewSummaryException("요약 항목이 비어 있습니다: " + field);
        }
        if (value.codePointCount(0, value.length()) > ReviewSummaryPrompt.MAX_LINE_LENGTH) {
            throw new ReviewSummaryException("요약 항목이 " + ReviewSummaryPrompt.MAX_LINE_LENGTH + "자를 넘습니다: " + field);
        }
        boolean wellFormed = "recommendedFor".equals(field)
                ? value.endsWith("분")
                : value.endsWith("요") && !SECOND_SENTENCE.matcher(value).find();
        if (!wellFormed) {
            throw new ReviewSummaryException("요약 문장 모양이 어긋납니다: " + field);
        }
        return value;
    }
}
