package com.ssafy.bigcart.server.address.controller;

import com.ssafy.bigcart.server.address.dto.AddressDto;
import com.ssafy.bigcart.server.address.dto.AddressRequestDto;
import com.ssafy.bigcart.server.address.service.AddressService;
import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Address", description = "배송지 목록 (고객 본인)")
@RestController
@RequestMapping("/api/addresses")
public class AddressController {

    private final AddressService addressService;

    public AddressController(AddressService addressService) {
        this.addressService = addressService;
    }

    @Operation(summary = "내 배송지 목록",
            description = "기본 배송지가 먼저, 나머지는 추가한 순서. 없으면 빈 배열. 고객만, 다른 역할은 403")
    @GetMapping
    public List<AddressDto> getMyAddresses(@LoginUser AuthUser user) {
        return addressService.getMyAddresses(user);
    }

    @Operation(summary = "배송지 추가",
            description = "회원당 최대 10개, 넘으면 409 ADDRESS_LIMIT_EXCEEDED. 첫 배송지는 기본 배송지가 된다. "
                    + "detail·recipientName·recipientPhone 은 선택. 고객만, 다른 역할은 403")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AddressDto add(@LoginUser AuthUser user, @Valid @RequestBody AddressRequestDto request) {
        return addressService.add(user, request);
    }

    @Operation(summary = "배송지 수정",
            description = "보낸 값으로 모두 바꾼다(빠진 선택 값은 지워진다). 기본 배송지 여부는 그대로. 없거나 남의 배송지면 404 NOT_FOUND")
    @PutMapping("/{addressId}")
    public AddressDto update(@LoginUser AuthUser user, @PathVariable long addressId,
                             @Valid @RequestBody AddressRequestDto request) {
        return addressService.update(user, addressId, request);
    }

    @Operation(summary = "배송지 삭제",
            description = "기본 배송지를 지우면 남은 것 중 가장 먼저 추가한 배송지가 기본이 된다. 없거나 남의 배송지면 404 NOT_FOUND")
    @DeleteMapping("/{addressId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@LoginUser AuthUser user, @PathVariable long addressId) {
        addressService.delete(user, addressId);
    }

    @Operation(summary = "기본 배송지로 지정",
            description = "전의 기본 배송지는 풀린다. 요청 본문 없음, 여러 번 불러도 결과가 같다. 없거나 남의 배송지면 404 NOT_FOUND")
    @PutMapping("/{addressId}/default")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setDefault(@LoginUser AuthUser user, @PathVariable long addressId) {
        addressService.setDefault(user, addressId);
    }
}
