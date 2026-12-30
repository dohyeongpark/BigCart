package com.bigcart.server.notification.fcm;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * FCM HTTP v1 API 로 데이터 메시지를 보낸다.
 * 앱은 data 의 type·orderId·title·body 를 읽어 주문 상세를 다시 조회하고 알림을 띄운다.
 * 알림(notification) 블록 없이 데이터만 보내야 앱이 백그라운드에서도 직접 처리한다.
 *
 * 연결과 응답에 타임아웃을 건다. 없으면 FCM 이나 네트워크가 응답하지 않을 때 발송 스레드가 끝없이 기다린다.
 * 실패는 {@link FcmSendException} 으로 던지고, 종류는 {@link FcmErrorResponse} 가 정한다.
 */
public class HttpV1FcmSender implements FcmSender {

    private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private final Supplier<String> accessToken;
    private final String sendUrl;
    private final RestClient restClient;

    public HttpV1FcmSender(Path serviceAccountJson, Duration connectTimeout, Duration readTimeout) {
        this(credentialsOf(serviceAccountJson), connectTimeout, readTimeout);
    }

    private HttpV1FcmSender(ServiceAccountCredentials account, Duration connectTimeout, Duration readTimeout) {
        this(accessTokenOf(account.createScoped(List.of(SCOPE))),
                "https://fcm.googleapis.com/v1/projects/" + account.getProjectId() + "/messages:send",
                connectTimeout, readTimeout);
    }

    /** 테스트가 가짜 FCM 서버 주소로 만든다. */
    HttpV1FcmSender(Supplier<String> accessToken, String sendUrl, Duration connectTimeout, Duration readTimeout) {
        this.accessToken = accessToken;
        this.sendUrl = sendUrl;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(connectTimeout).build());
        factory.setReadTimeout(readTimeout);
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public void send(String deviceToken, Map<String, String> data) {
        post(deviceToken, data, "high");
    }

    @Override
    public void sendSilent(String deviceToken, Map<String, String> data) {
        post(deviceToken, data, "normal");
    }

    private void post(String deviceToken, Map<String, String> data, String priority) {
        Map<String, Object> body = Map.of("message", Map.of(
                "token", deviceToken,
                "data", data,
                "android", Map.of("priority", priority)));
        String bearer;
        try {
            bearer = accessToken.get();
        } catch (RuntimeException e) {
            throw new FcmSendException(FcmSendException.Kind.RETRYABLE, "액세스 토큰을 받지 못함", e);
        }
        try {
            restClient.post()
                    .uri(sendUrl)
                    .header("Authorization", "Bearer " + bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw FcmErrorResponse.toException(e.getStatusCode().value(), e.getResponseBodyAsString());
        } catch (RestClientException e) {
            // 연결 실패와 타임아웃. 원인 메시지에는 주소만 있지만 로그 요약에는 종류만 남긴다.
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new FcmSendException(FcmSendException.Kind.RETRYABLE,
                    "연결 오류(" + cause.getClass().getSimpleName() + ")", e);
        }
    }

    private static ServiceAccountCredentials credentialsOf(Path serviceAccountJson) {
        try (InputStream in = Files.newInputStream(serviceAccountJson)) {
            return ServiceAccountCredentials.fromStream(in);
        } catch (IOException e) {
            throw new UncheckedIOException("FCM 서비스 계정 키를 읽지 못했어요: " + serviceAccountJson, e);
        }
    }

    /** 액세스 토큰은 만료 전까지 재사용하고, 만료되면 다시 발급받는다. */
    private static Supplier<String> accessTokenOf(GoogleCredentials credentials) {
        return () -> {
            synchronized (credentials) {
                try {
                    credentials.refreshIfExpired();
                    return credentials.getAccessToken().getTokenValue();
                } catch (IOException e) {
                    throw new UncheckedIOException("FCM 액세스 토큰을 받지 못했어요", e);
                }
            }
        };
    }
}
