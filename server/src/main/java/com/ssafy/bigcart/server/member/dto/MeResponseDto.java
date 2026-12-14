package com.ssafy.bigcart.server.member.dto;

/**
 * 내 정보 응답. 앱 MemberDto(id, email, name, phone, role) 와 같은 모양이고,
 * 명세 F14 의 Stamp 수를 더 준다(앱은 모르는 필드를 무시한다).
 */
public record MeResponseDto(long id, String email, String name, String phone, String role, int stampCount) {

    public static MeResponseDto from(MemberDto member) {
        return new MeResponseDto(member.getId(), member.getEmail(), member.getName(), member.getPhone(),
                member.getRole(), member.getStampCount());
    }
}
