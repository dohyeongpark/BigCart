package com.ssafy.bigcart.server.membership.controller;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import com.ssafy.bigcart.server.membership.dto.MembershipStatusDto;
import com.ssafy.bigcart.server.membership.service.MembershipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Shopper Membership", description = "쇼퍼 회원권 사진 제출·심사 상태 (쇼퍼 전용)")
@RestController
@RequestMapping("/api/shoppers/membership")
public class MembershipController {

    private final MembershipService membershipService;

    public MembershipController(MembershipService membershipService) {
        this.membershipService = membershipService;
    }

    @Operation(summary = "회원권 사진 제출", description = "multipart 파트 이름 image. 이미 심사 중이거나 승인됐으면 INVALID_STATUS. 반려 뒤에는 다시 제출할 수 있다")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MembershipStatusDto submit(@LoginUser AuthUser user, @RequestPart("image") MultipartFile image) {
        return membershipService.submit(user, image);
    }

    @Operation(summary = "내 회원권 심사 상태", description = "제출한 적이 없으면 status 가 null")
    @GetMapping
    public MembershipStatusDto getMyStatus(@LoginUser AuthUser user) {
        return membershipService.getMyStatus(user);
    }
}
