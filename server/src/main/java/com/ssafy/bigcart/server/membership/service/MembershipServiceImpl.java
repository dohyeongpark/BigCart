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
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class MembershipServiceImpl implements MembershipService {

    private static final Logger log = LoggerFactory.getLogger(MembershipServiceImpl.class);

    static final String PENDING = "PENDING";
    static final String APPROVED = "APPROVED";

    /** card_image_url 에 저장하는 경로 접두어(시드의 /uploads/membership/... 와 같은 형식). 이 주소로 사진을 내려주지는 않는다. */
    private static final String PHOTO_URL_PREFIX = "/uploads/membership/";
    /** 반려 알림 본문은 사유 앞뒤에 22자를 붙이고 notification.body 는 255자라, 사유는 200자까지만 받는다. */
    static final int MAX_REASON_LENGTH = 200;

    private final MembershipMapper mapper;
    private final NotificationService notificationService;
    /** 회원권 사진 폴더. 업로드 폴더 아래 membership 이다. */
    private final Path photoDir;

    public MembershipServiceImpl(MembershipMapper mapper, NotificationService notificationService,
                                 @Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.mapper = mapper;
        this.notificationService = notificationService;
        this.photoDir = Path.of(uploadDir, "membership").toAbsolutePath().normalize();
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
        // 처음이거나 반려·만료됐으면 새 행을 만든다 (이전 심사 기록은 남긴다).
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
    public boolean isApproved(long userId) {
        MembershipRowDto latest = mapper.selectLatestByUser(userId);
        return latest != null && APPROVED.equals(latest.getStatus());
    }

    @Override
    @Transactional(readOnly = true)
    public List<MembershipRowDto> getPending() {
        return mapper.selectPending();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Path> findPhoto(long membershipId) {
        MembershipRowDto row = mapper.selectById(membershipId);
        Path photo = row == null ? null : photoPath(row);
        // 심사가 끝나 지워졌거나 시드 행처럼 파일이 원래 없을 수 있다.
        return photo != null && Files.isRegularFile(photo) ? Optional.of(photo) : Optional.empty();
    }

    @Override
    public boolean approve(long membershipId, long adminId) {
        MembershipRowDto row = mapper.selectById(membershipId);
        if (row == null || mapper.approve(membershipId, adminId) == 0) {
            return false;
        }
        deletePhotoAfterCommit(row);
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
        deletePhotoAfterCommit(row);
        notificationService.notify(row.getUserId(), NotificationType.MEMBERSHIP_RESULT,
                "회원권 인증이 반려됐어요", "사유: " + trimmed + " · 사진을 다시 제출해 주세요.", null);
        return true;
    }

    /**
     * 심사가 커밋된 뒤에 사진 파일을 지운다(롤백되면 사진이 남아 다시 심사할 수 있다).
     * card_image_url 은 NOT NULL 이라 값은 그대로 두지만, 심사가 끝난 행의 파일은 없다.
     */
    private void deletePhotoAfterCommit(MembershipRowDto row) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deletePhoto(row);
            }
        });
    }

    /** 회원권 사진 폴더 바로 아래 파일만 지운다. 이미 커밋된 심사를 실패로 만들지 않도록 예외는 경고 로그로 끝낸다. */
    private void deletePhoto(MembershipRowDto row) {
        try {
            Path photo = photoPath(row);
            if (photo == null) {
                log.warn("회원권 사진 폴더 밖의 주소라 지우지 않았습니다: membershipId={}", row.getId());
                return;
            }
            // 시드 행처럼 파일이 원래 없어도 된다.
            Files.deleteIfExists(photo);
        } catch (IOException | RuntimeException e) {
            // 예외 메시지에는 쇼퍼 id 가 든 파일 이름이 있어 종류만 남긴다.
            log.warn("회원권 사진을 지우지 못했습니다: membershipId={}, 원인={}", row.getId(), e.getClass().getSimpleName());
        }
    }

    /** 저장 경로(/uploads/membership/파일명)를 회원권 사진 폴더 바로 아래 파일로 바꾼다. 폴더 밖을 가리키면 null. */
    private Path photoPath(MembershipRowDto row) {
        String path = row.getCardImageUrl();
        if (!path.startsWith(PHOTO_URL_PREFIX)) {
            return null;
        }
        Path photo = photoDir.resolve(path.substring(PHOTO_URL_PREFIX.length())).normalize();
        return photoDir.equals(photo.getParent()) ? photo : null;
    }

    /** 사진을 회원권 사진 폴더에 저장하고 card_image_url 에 넣을 저장 경로(/uploads/membership/파일명)를 돌려준다. */
    private String saveImage(long userId, MultipartFile image) {
        try {
            Files.createDirectories(photoDir);
            String fileName = userId + "-" + UUID.randomUUID() + extension(image.getContentType());
            image.transferTo(photoDir.resolve(fileName));
            return PHOTO_URL_PREFIX + fileName;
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
