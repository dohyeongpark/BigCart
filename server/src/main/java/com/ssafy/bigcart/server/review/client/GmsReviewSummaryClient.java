package com.ssafy.bigcart.server.review.client;

import com.ssafy.bigcart.server.review.dto.GeneratedSummaryDto;
import com.ssafy.bigcart.server.review.dto.ReviewInputDto;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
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
 * SSAFY GMS(OpenAI 호환 Chat Completions 게이트웨이)를 REST 로 직접 부른다(새 의존성 없이 Spring RestClient).
 * API 키는 서버 설정에만 둔다. 키가 비어 있으면 호출하지 않고 실패로 본다.
 */
@Component
public class GmsReviewSummaryClient implements ReviewSummaryClient {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String apiKey;
    private final String model;
    private final String url;
    private final RestClient restClient;

    public GmsReviewSummaryClient(
            @Value("${bigcart.gms.api-key:}") String apiKey,
            @Value("${bigcart.gms.model:gpt-5.4-nano}") String model,
            @Value("${bigcart.gms.url:https://gms.ssafy.io/gmsapi/api.openai.com/v1/chat/completions}") String url,
            @Value("${bigcart.gms.timeout:PT10S}") Duration timeout) {
        this.apiKey = apiKey;
        this.model = model;
        this.url = url;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public GeneratedSummaryDto summarize(List<ReviewInputDto> reviews) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ReviewSummaryException("GMS API 키(bigcart.gms.api-key)가 없습니다");
        }
        try {
            String response = restClient.post()
                    .uri(url)
                    .header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody(model, reviews))
                    .retrieve()
                    .body(String.class);
            return parse(response);
        } catch (RestClientException e) {
            // 키가 로그에 남지 않도록 메시지에 요청 내용을 넣지 않는다.
            throw new ReviewSummaryException("GMS 호출 실패: " + e.getClass().getSimpleName(), e);
        }
    }

    @Override
    public String modelName() {
        return model;
    }

    /**
     * Chat Completions 요청 본문. 구조화 응답은 response_format 의 json_schema(strict)로 강제한다.
     * temperature·max_tokens 는 gpt-5 계열이 기본값 외에는 거부해서 넣지 않는다.
     */
    static Map<String, Object> requestBody(String model, List<ReviewInputDto> reviews) {
        return Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", ReviewSummaryPrompt.SYSTEM_INSTRUCTION),
                        Map.of("role", "user", "content", ReviewSummaryPrompt.userMessage(reviews))),
                "response_format", Map.of(
                        "type", "json_schema",
                        "json_schema", Map.of(
                                "name", "review_summary",
                                "strict", true,
                                "schema", ReviewSummaryPrompt.RESPONSE_SCHEMA)));
    }

    /**
     * Chat Completions 응답에서 choices[0].message.content 의 JSON 을 꺼내 3줄 요약으로 바꾼다.
     * 빈 값이 있으면 실패, 40자를 넘으면 40자에서 자른다.
     */
    static GeneratedSummaryDto parse(String responseBody) {
        try {
            JsonNode content = JSON.readTree(responseBody == null ? "" : responseBody)
                    .path("choices").path(0).path("message").path("content");
            if (!content.isString()) {
                throw new ReviewSummaryException("GMS 응답에 요약 텍스트가 없습니다");
            }
            JsonNode summary = JSON.readTree(content.asString());
            return new GeneratedSummaryDto(
                    line(summary, "pros"), line(summary, "cons"), line(summary, "recommendedFor"));
        } catch (JacksonException e) {
            throw new ReviewSummaryException("GMS 응답 JSON 파싱 실패", e);
        }
    }

    private static String line(JsonNode summary, String field) {
        JsonNode node = summary.path(field);
        String value = node.isString() ? node.asString().trim() : "";
        if (value.isEmpty()) {
            throw new ReviewSummaryException("요약 항목이 비어 있습니다: " + field);
        }
        int max = ReviewSummaryPrompt.MAX_LINE_LENGTH;
        return value.codePointCount(0, value.length()) <= max
                ? value
                : value.substring(0, value.offsetByCodePoints(0, max));
    }
}
