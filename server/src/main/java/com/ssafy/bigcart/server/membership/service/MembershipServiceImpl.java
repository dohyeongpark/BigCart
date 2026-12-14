package com.ssafy.bigcart.server.membership.service;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.Role;
import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.membership.dto.MembershipRowDto;
import com.ssafy.bigcart.server.membership.dto.MembershipStatusDto;
import com.ssafy.bigcart.server.membership.mapper.MembershipMapper;
import com.ssafy.bigcart.server.notification.domain.NotificationType;
import com.ssafy.bigcart.server.notification.service.NotificationService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class MembershipServiceImpl implements MembershipService {

    static final String PENDING = "PENDING";
    static final String APPROVED = "APPROVED";

    /** 업로드 파일을 내려주는 URL 접두어(시드의 /uploads/membership/... 와 같은 형식). */
    private static final String UPLOAD_URL_PREFIX = "/uploads/";
    static final int MAX_REASON_LENGTH = 255;

    private final MembershipMapper mapper;
    private final NotificationService notificationService;
    /** 업로드 파일을 둘 폴더. 회원권 사진은 그 아래 membership 폴더에 둔다. */
    private final Path uploadDir;

    public MembershipServiceImpl(MembershipMapper mapper, NotificationService notificationService,
                                 @Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.mapper = mapper;
        this.notificationService = notificationService;
        this.uploadDir = Path.of(uploadDir);
    }

    @Override
    public MembershipStatusDto submit(AuthUser user, MultipartFile image) {
        user.requireRole(Role.SHOPPER);
        if (image == null || image.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "회원권 사진이 필요해요.");
        }
        if (image.getContentType() == null || !image.getContentType().startsWith("image/")) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진 파일만 올릴 수 있어요.");
        }
        mapper.lockUser(user.id());
        MembershipRowDto latest = mapper.selectLatestByUser(user.id());
        if (latest != null && (PENDING.equals(latest.getStatus()) || APPROVED.equals(latest.getStatus()))) {
            throw new BusinessException(ErrorCode.INVALID_STATUS,
                    PENDING.equals(latest.getStatus()) ? "이미 심사 중이에요." : "이미 승인됐어요.");
        }
        // 반려됐거나 처음이면 새 행을 만든다 (이전 심사 기록은 남긴다).
        mapper.insert(user.id(), saveImage(user.id(), image));
        return MembershipStatusDto.from(mapper.selectLatestByUser(user.id()));
    }

    @Override
    @Transactional(readOnly = true)
    public MembershipStatusDto getMyStatus(AuthUser user) {
        user.requireRole(Role.SHOPPER);
        MembershipRowDto latest = mapper.selectLatestByUser(user.id());
        return latest == null ? MembershipStatusDto.NOT_SUBMITTED : MembershipStatusDto.from(latest);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MembershipRowDto> getPending() {
        return mapper.selectPending();
    }

    @Override
    public boolean approve(long membershipId, long adminId) {
        MembershipRowDto row = mapper.selectById(membershipId);
        if (row == null || mapper.approve(membershipId, adminId) == 0) {
            return false;
        }
        notificationService.notify(row.getUserId(), NotificationType.MEMBERSHIP_RESULT,
                "회원권 인증이 승인됐어요", "이제 주문을 수락할 수 있어요.", null);
        return true;
    }

    @Override
    public boolean reject(long membershipId, long adminId, String reason) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_REASON_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "반려 사유를 1~" + MAX_REASON_LENGTH + "자로 적어 주세요.");
        }
        MembershipRowDto row = mapper.selectById(membershipId);
        if (row == null || mapper.reject(membershipId, adminId, trimmed) == 0) {
            return false;
        }
        notificationService.notify(row.getUserId(), NotificationType.MEMBERSHIP_RESULT,
                "회원권 인증이 반려됐어요", "사유: " + trimmed + " · 사진을 다시 제출해 주세요.", null);
        return true;
    }

    /** 사진을 업로드 폴더의 membership 아래에 저장하고 URL 경로(/uploads/membership/파일명)를 돌려준다. */
    private String saveImage(long userId, MultipartFile image) {
        try {
            Path dir = uploadDir.resolve("membership");
            Files.createDirectories(dir);
            String fileName = userId + "-" + UUID.randomUUID() + extension(image.getContentType());
            image.transferTo(dir.resolve(fileName).toAbsolutePath());
            return UPLOAD_URL_PREFIX + "membership/" + fileName;
        } catch (IOException e) {
            throw new UncheckedIOException("회원권 사진을 저장하지 못했습니다", e);
        }
    }

    private static String extension(String contentType) {
        return switch (contentType) {
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            default -> ".jpg";
        };
    }
}
