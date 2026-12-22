package com.ssafy.bigcart.server.member.dto;

import com.ssafy.bigcart.server.stamp.domain.StampGrade;

/**
 * 내 정보 응답. 앱 MemberDto(id, email, name, phone, role) 와 같은 모양이고,
 * 닉네임·프로필 사진과 명세 F14 의 Stamp·등급을 더 준다(앱은 모르는 필드를 무시한다).
 *
 * @param nickname           닉네임. 정하지 않았으면 null
 * @param profileImageUrl    프로필 사진 주소(/uploads/profile/파일명, 앱이 서버 주소를 앞에 붙인다). 없으면 null
 * @param stampCount         누적 Stamp 수(받은 주문 수)
 * @param grade              Stamp 등급(WELCOME·SILVER·GOLD·VIP)
 * @param feeDiscountPercent 이 등급의 대행 수수료 할인율(%)
 * @param stampsToNextGrade  다음 등급까지 남은 Stamp 수. 가장 높은 등급(VIP)이면 null
 */
public record MeResponseDto(long id, String email, String name, String nickname, String profileImageUrl,
                            String phone, String role, int stampCount, String grade, int feeDiscountPercent,
                            Integer stampsToNextGrade) {

    public static MeResponseDto from(MemberDto member) {
        StampGrade grade = StampGrade.of(member.getStampCount());
        return new MeResponseDto(member.getId(), member.getEmail(), member.getName(), member.getNickname(),
                member.getProfileImageUrl(), member.getPhone(), member.getRole(), member.getStampCount(),
                grade.name(), grade.discountPercent(), grade.stampsToNext(member.getStampCount()));
    }
}
