package com.ssafy.bigcart.server.member.controller;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import com.ssafy.bigcart.server.member.dto.FcmTokenRequestDto;
import com.ssafy.bigcart.server.member.dto.MeResponseDto;
import com.ssafy.bigcart.server.member.dto.NicknameRequestDto;
import com.ssafy.bigcart.server.member.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Member", description = "내 정보·닉네임·FCM 토큰 (F07, F17)")
@RestController
@RequestMapping("/api/members/me")
public class MemberController {

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    @Operation(summary = "내 정보")
    @GetMapping
    public MeResponseDto getMe(@LoginUser AuthUser user) {
        return memberService.getMe(user);
    }

    @Operation(summary = "닉네임 변경",
            description = "비었거나 앞뒤 공백을 뺀 2~20자가 아니면 400 INVALID_INPUT, 비속어가 있으면 400 NICKNAME_NOT_ALLOWED, "
                    + "다른 회원이 쓰는 닉네임이면 409 NICKNAME_DUPLICATED.")
    @PutMapping("/nickname")
    public ResponseEntity<Void> updateNickname(@LoginUser AuthUser user, @RequestBody NicknameRequestDto request) {
        memberService.updateNickname(user, request.nickname());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "FCM 토큰 등록", description = "로그인 직후와 토큰이 바뀔 때 앱이 부른다.")
    @PutMapping("/fcm-token")
    public ResponseEntity<Void> updateFcmToken(@LoginUser AuthUser user, @Valid @RequestBody FcmTokenRequestDto request) {
        memberService.updateFcmToken(user, request.token());
        return ResponseEntity.noContent().build();
    }
}
