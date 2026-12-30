package com.bigcart.server.notification.fcm;

import static org.assertj.core.api.Assertions.assertThat;

import com.bigcart.server.notification.fcm.FcmSendException.Kind;
import org.junit.jupiter.api.Test;

/** 본문은 Firebase 문서 "FCM Error Codes"의 예시 모양을 그대로 썼다. 실제 FCM 응답으로 확인한 것은 아니다. */
class FcmErrorResponseTest {

    /** 문서의 Example 2: 잘못된 등록 토큰. */
    static final String INVALID_TOKEN = """
            {"error": {"code": 400, "message": "The registration token is not a valid FCM registration token",
              "status": "INVALID_ARGUMENT",
              "details": [{"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", "errorCode": "INVALID_ARGUMENT"}]}}""";

    /** 문서의 Example 1: 데이터 값이 잘못된 요청. */
    static final String INVALID_VALUE = """
            {"error": {"code": 400, "message": "Invalid value at 'message.data[0].value' (TYPE_STRING), 12",
              "status": "INVALID_ARGUMENT",
              "details": [{"@type": "type.googleapis.com/google.rpc.BadRequest",
                "fieldViolations": [{"field": "message.data[0].value",
                  "description": "Invalid value at 'message.data[0].value' (TYPE_STRING), 12"}]}]}}""";

    static String fcmError(int code, String status, String errorCode, String message) {
        return """
                {"error": {"code": %d, "message": "%s", "status": "%s",
                  "details": [{"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", "errorCode": "%s"}]}}"""
                .formatted(code, message, status, errorCode);
    }

    @Test
    void 등록이_풀린_토큰이라는_404_UNREGISTERED_면_토큰을_지울_실패다() {
        FcmSendException e = FcmErrorResponse.toException(404,
                fcmError(404, "NOT_FOUND", "UNREGISTERED", "Requested entity was not found."));

        assertThat(e.kind()).isEqualTo(Kind.TOKEN_GONE);
        assertThat(e).hasMessage("HTTP 404 UNREGISTERED");
    }

    @Test
    void 문서의_잘못된_토큰_예시와_같은_400_이면_토큰을_지울_실패다() {
        FcmSendException e = FcmErrorResponse.toException(400, INVALID_TOKEN);

        assertThat(e.kind()).isEqualTo(Kind.TOKEN_GONE);
        assertThat(e).hasMessage("HTTP 400 INVALID_ARGUMENT");
    }

    @Test
    void 보낸_값이_잘못됐다는_400_은_토큰을_지우지_않고_다시_보내지도_않는다() {
        FcmSendException e = FcmErrorResponse.toException(400, INVALID_VALUE);

        assertThat(e.kind()).isEqualTo(Kind.REJECTED);
        // FCM 이 돌려준 설명에는 보낸 값이 섞여 있어 메시지에 넣지 않는다
        assertThat(e).hasMessage("HTTP 400");
    }

    @Test
    void INVALID_ARGUMENT_여도_문구가_토큰_이야기가_아니면_토큰을_지우지_않는다() {
        String tooBig = fcmError(400, "INVALID_ARGUMENT", "INVALID_ARGUMENT", "Android message is too big");
        String tokenAndBadRequest = """
                {"error": {"code": 400, "message": "The registration token is not a valid FCM registration token",
                  "status": "INVALID_ARGUMENT",
                  "details": [{"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", "errorCode": "INVALID_ARGUMENT"},
                              {"@type": "type.googleapis.com/google.rpc.BadRequest", "fieldViolations": []}]}}""";

        assertThat(FcmErrorResponse.toException(400, tooBig).kind()).isEqualTo(Kind.REJECTED);
        assertThat(FcmErrorResponse.toException(400, tokenAndBadRequest).kind()).isEqualTo(Kind.REJECTED);
    }

    @Test
    void 오류_코드가_없는_404_는_토큰_탓으로_보지_않는다() {
        // 프로젝트 주소가 틀렸을 때처럼 FCM 오류 코드 없이 오는 404
        String notFound = """
                {"error": {"code": 404, "message": "Requested entity was not found.", "status": "NOT_FOUND"}}""";

        assertThat(FcmErrorResponse.toException(404, notFound).kind()).isEqualTo(Kind.REJECTED);
        assertThat(FcmErrorResponse.toException(404, "").kind()).isEqualTo(Kind.REJECTED);
    }

    @Test
    void 그_밖의_4xx_는_다시_보내지_않는다() {
        assertThat(FcmErrorResponse.toException(403, fcmError(403, "PERMISSION_DENIED", "SENDER_ID_MISMATCH", "x")).kind())
                .isEqualTo(Kind.REJECTED);
        assertThat(FcmErrorResponse.toException(429, fcmError(429, "RESOURCE_EXHAUSTED", "QUOTA_EXCEEDED", "x")).kind())
                .isEqualTo(Kind.REJECTED);
        assertThat(FcmErrorResponse.toException(401, null).kind()).isEqualTo(Kind.REJECTED);
    }

    @Test
    void 서버_오류_5xx_는_다시_보낼_실패다() {
        FcmSendException unavailable = FcmErrorResponse.toException(503,
                fcmError(503, "UNAVAILABLE", "UNAVAILABLE", "The service is currently unavailable."));

        assertThat(unavailable.kind()).isEqualTo(Kind.RETRYABLE);
        assertThat(unavailable).hasMessage("HTTP 503 UNAVAILABLE");
        assertThat(FcmErrorResponse.toException(500, fcmError(500, "INTERNAL", "INTERNAL", "x")).kind())
                .isEqualTo(Kind.RETRYABLE);
    }

    @Test
    void 본문이_JSON_이_아니어도_상태로_정한다() {
        assertThat(FcmErrorResponse.toException(502, "<html>Bad Gateway</html>").kind()).isEqualTo(Kind.RETRYABLE);
        assertThat(FcmErrorResponse.toException(400, "<html>Bad Request</html>").kind()).isEqualTo(Kind.REJECTED);
        assertThat(FcmErrorResponse.toException(404, "[1, 2]").kind()).isEqualTo(Kind.REJECTED);
    }
}
