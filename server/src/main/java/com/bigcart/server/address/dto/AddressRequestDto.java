package com.bigcart.server.address.dto;

import com.bigcart.server.global.validation.PlainText;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 배송지 추가·수정. 앞뒤 공백은 지우고, 비어 있는 선택 값은 없는 것으로 본다.
 * 도로명 150자 + 공백 + 상세 100자라서 이어 붙여도 주문 주소(orders.address, 255자)에 들어간다.
 * 글자 칸은 쇼퍼 화면까지 그대로 가므로 줄바꿈·보이지 않는 글자를 받지 않는다({@link PlainText}).
 *
 * @param label  배송지 이름. 예: 집, 직장
 * @param detail 상세 주소 (선택)
 */
public record AddressRequestDto(
        @NotBlank @Size(max = 20) @PlainText String label,
        @NotNull @Pattern(regexp = "[0-9]{5}", message = "우편번호는 숫자 5자리예요.") String zonecode,
        @NotBlank @Size(max = 150) @PlainText String roadAddress,
        @Size(max = 100) @PlainText String detail) {

    public AddressRequestDto {
        label = strip(label);
        zonecode = strip(zonecode);
        roadAddress = strip(roadAddress);
        detail = detail == null ? "" : detail.strip();
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }
}
