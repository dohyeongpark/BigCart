package com.bigcart.server.notification.fcm;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

/**
 * FCM HTTP v1 오류 응답을 읽어 실패 종류를 정한다.
 *
 * 응답 모양은 Firebase 문서 "FCM Error Codes"(2026-12-30 확인)를 따랐다:
 * <pre>
 * {"error": {"code": 404, "message": "...", "status": "NOT_FOUND",
 *            "details": [{"@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", "errorCode": "UNREGISTERED"}]}}
 * </pre>
 * details 에는 FCM 오류({@code FcmError}, errorCode)나 요청 값 오류({@code google.rpc.BadRequest}, fieldViolations)가 온다.
 * 실제 FCM 응답으로 확인하지는 못했다.
 */
final class FcmErrorResponse {

    static final String FCM_ERROR_TYPE = "type.googleapis.com/google.firebase.fcm.v1.FcmError";
    static final String BAD_REQUEST_TYPE = "type.googleapis.com/google.rpc.BadRequest";
    /** 문서의 "invalid registration token" 예시에 적힌 문구. */
    static final String INVALID_TOKEN_MESSAGE = "The registration token is not a valid FCM registration token";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private FcmErrorResponse() {
    }

    /** HTTP 상태와 응답 본문으로 예외를 만든다. 본문이 비었거나 JSON 이 아니어도 상태만으로 정한다. */
    static FcmSendException toException(int httpStatus, String body) {
        JsonNode error = errorOf(body);
        String fcmCode = fcmErrorCode(error);
        String summary = "HTTP " + httpStatus + (fcmCode == null ? "" : " " + fcmCode);
        return new FcmSendException(kindOf(httpStatus, error, fcmCode), summary);
    }

    private static FcmSendException.Kind kindOf(int httpStatus, JsonNode error, String fcmCode) {
        if (httpStatus >= 500) {
            return FcmSendException.Kind.RETRYABLE;
        }
        if (httpStatus == 404 && "UNREGISTERED".equals(fcmCode)) {
            return FcmSendException.Kind.TOKEN_GONE;
        }
        // INVALID_ARGUMENT 는 보낸 내용이 잘못됐을 때도 온다. 문서가 "토큰이 잘못됐다"는 예로 든 응답과 같을 때만 토큰 탓으로 본다:
        // FCM 오류(FcmError)이고, 요청 값 오류(BadRequest)가 없고, 문구가 문서의 것과 같다. 하나라도 다르면 토큰을 지우지 않는다.
        if (httpStatus == 400 && "INVALID_ARGUMENT".equals(fcmCode) && !hasDetail(error, BAD_REQUEST_TYPE)
                && INVALID_TOKEN_MESSAGE.equals(error.path("message").asString(""))) {
            return FcmSendException.Kind.TOKEN_GONE;
        }
        return FcmSendException.Kind.REJECTED;
    }

    /** 본문의 error 객체. 없거나 읽지 못하면 빈 노드. */
    private static JsonNode errorOf(String body) {
        if (body == null || body.isBlank()) {
            return MissingNode.getInstance();
        }
        try {
            return JSON.readTree(body).path("error");
        } catch (JacksonException e) {
            return MissingNode.getInstance();
        }
    }

    /** details 의 FcmError 가 가진 errorCode. 없으면 null. */
    private static String fcmErrorCode(JsonNode error) {
        for (JsonNode detail : error.path("details")) {
            if (FCM_ERROR_TYPE.equals(detail.path("@type").asString(""))) {
                String code = detail.path("errorCode").asString("");
                return code.isEmpty() ? null : code;
            }
        }
        return null;
    }

    private static boolean hasDetail(JsonNode error, String type) {
        for (JsonNode detail : error.path("details")) {
            if (type.equals(detail.path("@type").asString(""))) {
                return true;
            }
        }
        return false;
    }
}
