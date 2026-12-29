package com.bigcart.server.member.domain;

/**
 * 남에게 보여 줄 회원 이름. 닉네임이 있으면 닉네임, 없으면 실명을 첫 글자만 남기고 ○ 로 가린다.
 * 후기 작성자, 쇼퍼에게 보내는 고객 이름, 고객에게 보내는 담당 쇼퍼 이름이 같은 규칙을 쓴다. 실명을 그대로 내보내지 않는다.
 * 탈퇴한 회원은 실명이 아니라 "탈퇴한 회원"이 저장돼 있어 가리지 않고 그대로 보여 준다.
 */
public final class NameMasker {

    private NameMasker() {
    }

    /** "장보기왕"(닉네임) → "장보기왕", 닉네임 없음 + "정하늘" → "정○○", 탈퇴한 회원 → "탈퇴한 회원" */
    public static String displayName(String nickname, String name) {
        if (nickname != null) {
            return nickname;
        }
        return WithdrawnMember.NAME.equals(name) ? name : mask(name);
    }

    /**
     * 앱 NameMasker 와 같은 규칙이라 앱이 한 번 더 가려도 그대로다.
     * "정하늘" → "정○○", "홍길" → "홍○", "A" → "○", null·빈 값 → ""
     */
    private static String mask(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) {
            return "";
        }
        if (n.length() == 1) {
            return "○";
        }
        return n.charAt(0) + "○".repeat(n.length() - 1);
    }
}
