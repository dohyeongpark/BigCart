package com.bigcart.server.global.error;

import com.bigcart.server.global.web.RequestBodyLimitFilter;
import com.bigcart.server.global.web.RequestBodyTooLargeException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 모든 API 오류를 {code, message} 본문으로 바꾼다.
 * 본문은 요청의 Accept 헤더와 상관없이 JSON 으로 내보낸다(아래 json 메서드).
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponseDto> handleBusiness(BusinessException e) {
        ErrorCode code = e.getErrorCode();
        return json(code.getStatus(), ErrorResponseDto.of(code, e.getMessage()));
    }

    /** @Valid 검증 실패. 첫 번째 필드 오류를 문구로 보여준다. */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<ErrorResponseDto> handleValidation(BindException e) {
        return invalidInput(describe(e.getBindingResult().getFieldError()));
    }

    /**
     * 컨트롤러 파라미터에 바로 붙인 제약(@RequestParam @Email String email 등)을 어긴 경우.
     * @Valid 실패와 같은 모양(이름: 문구)으로 첫 번째 오류를 보여준다.
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponseDto> handleMethodValidation(HandlerMethodValidationException e) {
        if (e.isForReturnValue()) {
            // 응답 값이 제약을 어긴 것은 요청이 아니라 서버 잘못이다.
            return handleUnexpected(e);
        }
        List<ParameterValidationResult> results = e.getParameterValidationResults();
        return invalidInput(results.isEmpty() ? ErrorCode.INVALID_INPUT.getMessage() : describe(results.get(0)));
    }

    /** 본문 JSON 이 깨졌거나, Content-Type 이 맞지 않거나, 필수 파라미터·헤더·파트가 없거나, 타입이 맞지 않는 경우. */
    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            HttpMediaTypeNotSupportedException.class,
            MissingServletRequestParameterException.class,
            MissingRequestHeaderException.class,
            MissingServletRequestPartException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ErrorResponseDto> handleBadRequest(Exception e) {
        // 길이를 알리지 않고 온 본문이 상한(RequestBodyLimitFilter)을 넘어 읽다가 끊긴 경우
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof RequestBodyTooLargeException) {
                return invalidInput(RequestBodyLimitFilter.tooLargeMessage());
            }
        }
        return invalidInput(ErrorCode.INVALID_INPUT.getMessage());
    }

    /**
     * multipart 본문을 읽지 못한 경우(본문이 깨졌거나 중간에 끊김, multipart 가 아닌 요청으로 사진 API 를 부름).
     * 대부분 요청 쪽 문제라 400 으로 답한다. 임시 폴더 문제처럼 서버 쪽 원인일 수도 있어서 원인은 로그에 남긴다.
     */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ErrorResponseDto> handleMultipart(MultipartException e) {
        log.warn("multipart 요청을 읽지 못했어요: {}", e.getMostSpecificCause().toString());
        return invalidInput(ErrorCode.INVALID_INPUT.getMessage());
    }

    /** 업로드 크기 제한(spring.servlet.multipart.max-file-size)을 넘은 사진. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponseDto> handleMaxUploadSize(MaxUploadSizeExceededException e) {
        return invalidInput("사진은 10MB 이하로 올려 주세요.");
    }

    /** 성공 응답을 요청의 Accept 형식(예: application/xml)으로 만들 수 없는 경우. 서버는 JSON 으로만 답한다. */
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<ErrorResponseDto> handleNotAcceptable(HttpMediaTypeNotAcceptableException e) {
        return json(e.getStatusCode(),
                ErrorResponseDto.of(ErrorCode.INVALID_INPUT, "JSON 으로만 답할 수 있어요. Accept 헤더를 확인해 주세요."));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponseDto> handleNoResource(NoResourceFoundException e) {
        return json(ErrorCode.NOT_FOUND.getStatus(), ErrorResponseDto.of(ErrorCode.NOT_FOUND));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponseDto> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        return json(e.getStatusCode(), ErrorResponseDto.of(ErrorCode.NOT_FOUND, "지원하지 않는 요청이에요."));
    }

    /** 예상하지 못한 오류. 내부 내용은 로그에만 남기고 응답에는 일반 문구만 준다. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseDto> handleUnexpected(Exception e) {
        log.error("처리하지 못한 오류", e);
        return json(ErrorCode.INTERNAL_ERROR.getStatus(), ErrorResponseDto.of(ErrorCode.INTERNAL_ERROR));
    }

    private static ResponseEntity<ErrorResponseDto> invalidInput(String message) {
        return json(ErrorCode.INVALID_INPUT.getStatus(), ErrorResponseDto.of(ErrorCode.INVALID_INPUT, message));
    }

    /**
     * 오류 본문의 Content-Type 을 JSON 으로 정해 둔다. 정해 두지 않으면 Spring 이 요청의 Accept 에 맞는 형식을 찾는데,
     * Accept 가 JSON 을 받지 않으면(application/xml, text/html 만 등) 오류 응답을 쓰는 것부터 실패해서
     * 원래 오류(409 등) 대신 본문 없는 응답이나 500 이 나간다.
     */
    private static ResponseEntity<ErrorResponseDto> json(HttpStatusCode status, ErrorResponseDto body) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private static String describe(FieldError fieldError) {
        return fieldError == null
                ? ErrorCode.INVALID_INPUT.getMessage()
                : fieldError.getField() + ": " + fieldError.getDefaultMessage();
    }

    /** 파라미터 하나의 첫 번째 제약 위반을 "이름: 문구"로 만든다. */
    private static String describe(ParameterValidationResult result) {
        if (result instanceof ParameterErrors errors) {
            // @Valid 를 붙인 객체 파라미터의 필드 오류
            return describe(errors.getFieldError());
        }
        List<MessageSourceResolvable> errors = result.getResolvableErrors();
        String name = result.getMethodParameter().getParameterName();
        if (errors.isEmpty() || name == null) {
            return ErrorCode.INVALID_INPUT.getMessage();
        }
        return name + ": " + errors.get(0).getDefaultMessage();
    }
}
