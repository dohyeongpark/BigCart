package com.bigcart.server.global.web;

import java.io.IOException;

/** 길이를 알리지 않고 온 요청 본문을 읽다가 상한을 넘었을 때 {@link RequestBodyLimitFilter} 가 던진다. */
public class RequestBodyTooLargeException extends IOException {

    public RequestBodyTooLargeException(long maxBytes) {
        super("요청 본문이 " + maxBytes + "바이트를 넘었습니다");
    }
}
