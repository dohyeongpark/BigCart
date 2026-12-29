package com.bigcart.server.membership.controller;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.LoginUser;
import com.bigcart.server.membership.dto.MembershipStatusDto;
import com.bigcart.server.membership.service.MembershipService;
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

    @Operation(summary = "회원권 사진 제출",
            description = "multipart 파트 이름 image(JPEG·PNG. 서버가 긴 변 1600px JPEG 로 다시 만들어 저장한다). "
                    + "앱이 기기에서 카드를 먼저 확인한 뒤 사진을 보내고, 관리자가 승인하면 1년 동안 유효하다. "
                    + "반려·만료·승인 취소 뒤에는 다시 제출할 수 있다. 승인이 유효한 동안에는 만료 30일 전부터(갱신) 또는 승인 취소가 "
                    + "예정됐을 때만 낼 수 있고, 그동안 기존 승인은 그대로 유효하다(응답 status 는 APPROVED, renewal.status 가 PENDING). "
                    + "이미 심사 중이거나 아직 갱신할 수 없으면 INVALID_STATUS, 전체 심사 대기가 상한에 닿았으면 MEMBERSHIP_REVIEW_BUSY(503). "
                    + "사진은 승인·반려가 끝나면 서버에서 지운다")
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MembershipStatusDto submit(@LoginUser AuthUser user, @RequestPart("image") MultipartFile image) {
        return membershipService.submit(user, image);
    }

    @Operation(summary = "내 회원권 상태",
            description = "status: PENDING·APPROVED·REJECTED·EXPIRED(유효 기간이 지남)·REVOKED(승인 취소의 효력이 생김). "
                    + "제출한 적이 없으면 null. 유효한 승인이 있으면 갱신 심사 중이어도 APPROVED. "
                    + "validUntil: 승인이 유효한 마지막 날(yyyy-MM-dd). APPROVED·EXPIRED·REVOKED 가 아니면 null. "
                    + "canSubmit: 지금 새 사진을 낼 수 있는지. renewableFrom: 갱신 사진을 낼 수 있게 되는 날. "
                    + "renewal: 승인이 유효한 동안 낸 갱신 제출(PENDING·REJECTED). "
                    + "revocation: 승인 취소(reason, effectiveOn 부터 새 주문을 받을 수 없음). 예정이면 status 는 APPROVED")
    @GetMapping
    public MembershipStatusDto getMyStatus(@LoginUser AuthUser user) {
        return membershipService.getMyStatus(user);
    }
}
