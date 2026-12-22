package com.ssafy.bigcart.server.notification.fcm;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

/**
 * FCM HTTP v1 API 로 데이터 메시지를 보낸다.
 * 앱은 data 의 type·orderId·title·body 를 읽어 주문 상세를 다시 조회하고 알림을 띄운다.
 * 알림(notification) 블록 없이 데이터만 보내야 앱이 백그라운드에서도 직접 처리한다.
 */
public class HttpV1FcmSender implements FcmSender {

    private static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private final GoogleCredentials credentials;
    private final String sendUrl;
    private final RestClient restClient;

    public HttpV1FcmSender(Path serviceAccountJson) {
        try (InputStream in = Files.newInputStream(serviceAccountJson)) {
            ServiceAccountCredentials account = ServiceAccountCredentials.fromStream(in);
            this.credentials = account.createScoped(List.of(SCOPE));
            this.sendUrl = "https://fcm.googleapis.com/v1/projects/" + account.getProjectId() + "/messages:send";
        } catch (IOException e) {
            throw new UncheckedIOException("FCM 서비스 계정 키를 읽지 못했어요: " + serviceAccountJson, e);
        }
        this.restClient = RestClient.create();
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
        restClient.post()
                .uri(sendUrl)
                .header("Authorization", "Bearer " + accessToken())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity();
        // TODO: 404 UNREGISTERED 응답이면 users.fcm_token 을 지운다
    }

    /** 액세스 토큰은 만료 전까지 재사용하고, 만료되면 다시 발급받는다. */
    private synchronized String accessToken() {
        try {
            credentials.refreshIfExpired();
            return credentials.getAccessToken().getTokenValue();
        } catch (IOException e) {
            throw new UncheckedIOException("FCM 액세스 토큰을 받지 못했어요", e);
        }
    }
}
