package com.bigcart.server.member.controller;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginUser;
import com.bigcart.server.member.dto.FcmTokenRequestDto;
import com.bigcart.server.member.dto.MeResponseDto;
import com.bigcart.server.member.dto.MemberUpdateRequestDto;
import com.bigcart.server.member.dto.NicknameRequestDto;
import com.bigcart.server.member.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Member", description = "내 정보·이름과 휴대폰 번호 수정·닉네임·프로필 사진·FCM 토큰 (F07, F17)")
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

    @Operation(summary = "내 정보 수정(이름·휴대폰 번호)",
            description = "형식 규칙은 가입과 같다(이름 50자 이하, 휴대폰 번호 01 로 시작하는 10~11자리). 어기면 400 INVALID_INPUT. "
                    + "이메일과 비밀번호는 여기서 바꾸지 않는다. 바뀐 내 정보를 돌려준다.")
    @PutMapping
    public MeResponseDto updateMe(@LoginUser AuthUser user, @Valid @RequestBody MemberUpdateRequestDto request) {
        return memberService.updateMe(user, request);
    }

    @Operation(summary = "닉네임 변경",
            description = "비었거나 앞뒤 공백을 뺀 2~20자가 아니면 400 INVALID_INPUT, 보이지 않는 글자·제어 문자·줄바꿈·글자 방향을 바꾸는 문자가 있거나 "
                    + "보이는 글자가 없어도 400 INVALID_INPUT, 비속어가 있으면 400 NICKNAME_NOT_ALLOWED, "
                    + "다른 회원이 쓰는 닉네임이면 409 NICKNAME_DUPLICATED.")
    @PutMapping("/nickname")
    public ResponseEntity<Void> updateNickname(@LoginUser AuthUser user, @RequestBody NicknameRequestDto request) {
        memberService.updateNickname(user, request.nickname());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "프로필 사진 올리기·바꾸기",
            description = "multipart 파트 이름 image. JPG·PNG 만 받고(요청의 Content-Type 이 아니라 파일 내용으로 본다), "
                    + "비었거나 사진으로 읽히지 않거나 2MB 를 넘으면 400 INVALID_INPUT. 긴 변 720px 이하의 JPEG 로 다시 만들어 저장한다. "
                    + "profileImageUrl 은 /uploads/profile/파일명 이고 로그인 없이 열린다. 다시 올리면 주소가 바뀌고 옛 주소는 열리지 않는다.")
    @PutMapping(value = "/profile-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MeResponseDto updateProfileImage(@LoginUser AuthUser user, @RequestPart("image") MultipartFile image) {
        return memberService.updateProfileImage(user, image);
    }

    @Operation(summary = "프로필 사진 지우기", description = "사진이 없어도 204.")
    @DeleteMapping("/profile-image")
    public ResponseEntity<Void> deleteProfileImage(@LoginUser AuthUser user) {
        memberService.deleteProfileImage(user);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "FCM 토큰 등록", description = "로그인 직후와 토큰이 바뀔 때 앱이 부른다.")
    @PutMapping("/fcm-token")
    public ResponseEntity<Void> updateFcmToken(@LoginUser AuthUser user, @Valid @RequestBody FcmTokenRequestDto request) {
        memberService.updateFcmToken(user, request.token());
        return ResponseEntity.noContent().build();
    }
}
