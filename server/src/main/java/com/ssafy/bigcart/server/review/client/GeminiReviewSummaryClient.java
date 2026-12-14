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
 * Gemini API generateContent 를 REST 로 직접 부른다(새 의존성 없이 Spring RestClient).
 * API 키는 서버 설정에만 둔다. 키가 비어 있으면 호출하지 않고 실패로 본다.
 */
@Component
public class GeminiReviewSummaryClient implements ReviewSummaryClient {

    static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String apiKey;
    private final String model;
    private final RestClient restClient;

    public GeminiReviewSummaryClient(
            @Value("${bigcart.gemini.api-key:}") String apiKey,
            // TODO: 실제 키로 호출해 이 모델이 generateContent 로 동작하는지 확인한다.
            //  모델 목록(aistudio.google.com/docs/models, 2026-12-14 확인)에서 Stable 로 표시된 경량 모델이다.
            @Value("${bigcart.gemini.model:gemini-3.5-flash-lite}") String model,
            @Value("${bigcart.gemini.timeout:PT10S}") Duration timeout) {
        this.apiKey = apiKey;
        this.model = model;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().baseUrl(BASE_URL).requestFactory(factory).build();
    }

    @Override
    public GeneratedSummaryDto summarize(List<ReviewInputDto> reviews) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new ReviewSummaryException("Gemini API 키(bigcart.gemini.api-key)가 없습니다");
        }
        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", ReviewSummaryPrompt.SYSTEM_INSTRUCTION))),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", ReviewSummaryPrompt.userMessage(reviews))))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "responseJsonSchema", ReviewSummaryPrompt.RESPONSE_SCHEMA));
        try {
            String response = restClient.post()
                    .uri("/models/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(String.class);
            return parse(response);
        } catch (RestClientException e) {
            // 키가 로그에 남지 않도록 메시지에 요청 내용을 넣지 않는다.
            throw new ReviewSummaryException("Gemini 호출 실패: " + e.getClass().getSimpleName(), e);
        }
    }

    @Override
    public String modelName() {
        return model;
    }

    /**
     * generateContent 응답에서 candidates[0].content.parts[0].text 의 JSON 을 꺼내 3줄 요약으로 바꾼다.
     * 빈 값이 있으면 실패, 40자를 넘으면 40자에서 자른다.
     */
    static GeneratedSummaryDto parse(String responseBody) {
        try {
            JsonNode text = JSON.readTree(responseBody == null ? "" : responseBody)
                    .path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (!text.isString()) {
                throw new ReviewSummaryException("Gemini 응답에 요약 텍스트가 없습니다");
            }
            JsonNode summary = JSON.readTree(text.asString());
            return new GeneratedSummaryDto(
                    line(summary, "pros"), line(summary, "cons"), line(summary, "recommendedFor"));
        } catch (JacksonException e) {
            throw new ReviewSummaryException("Gemini 응답 JSON 파싱 실패", e);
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
