package com.bigcart.server.member.domain;

/**
 * 탈퇴한 회원의 users 행에 남기는 값. 주문·후기·이력이 회원을 참조해 행은 지우지 않고, 개인정보를 이 값으로 바꾼다.
 */
public final class WithdrawnMember {

    /** 남에게 보이는 이름. {@link NameMasker} 가 가리지 않고 그대로 보여 준다. 가입·수정에서는 이 이름을 받지 않는다({@link MemberName}). */
    public static final String NAME = "탈퇴한 회원";

    /** users.password_hash 에 넣는 값. BCrypt 해시 모양이 아니라 어떤 비밀번호와도 맞지 않는다. */
    public static final String PASSWORD_HASH = "WITHDRAWN";

    /** users.phone 은 NOT NULL 이라 빈 문자열로 비운다. 가입한 번호는 01 로 시작하는 10~11자리라 겹치지 않는다. */
    public static final String PHONE = "";

    private WithdrawnMember() {
    }

    /**
     * users.email 에 넣는 값. 쓰던 이메일을 비워 같은 이메일로 다시 가입할 수 있게 한다.
     * '@' 가 없어 가입의 이메일 형식 검사를 통과할 수 없으므로, 누가 이 값으로 먼저 가입해 탈퇴를 막을 수 없다.
     */
    public static String emailOf(long userId) {
        return "withdrawn-" + userId;
    }
}
