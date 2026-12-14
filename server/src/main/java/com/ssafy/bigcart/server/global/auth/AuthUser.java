package com.ssafy.bigcart.server.global.auth;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;

/** 요청을 보낸 로그인 사용자. 컨트롤러에서 @LoginUser AuthUser user 로 받는다. */
public record AuthUser(long id, Role role) {

    /** 역할이 다르면 FORBIDDEN 을 던진다. 쇼퍼·관리자 API 첫 줄에서 부른다. */
    public void requireRole(Role required) {
        if (role != required) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }
}
