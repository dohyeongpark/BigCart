package com.bigcart.server.membership.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.global.image.ImageReencoder;
import com.bigcart.server.membership.domain.MembershipState;
import com.bigcart.server.membership.dto.MembershipPageDto;
import com.bigcart.server.membership.dto.MembershipRowDto;
import com.bigcart.server.membership.dto.MembershipStatusDto;
import com.bigcart.server.membership.mapper.MembershipMapper;
import com.bigcart.server.notification.domain.NotificationType;
import com.bigcart.server.notification.service.NotificationService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
@Transactional
public class MembershipServiceImpl implements MembershipService {

    private static final Logger log = LoggerFactory.getLogger(MembershipServiceImpl.class);

    /** card_image_url 에 저장하는 경로 접두어(시드의 /uploads/membership/... 와 같은 형식). 이 주소로 사진을 내려주지는 않는다. */
    private static final String PHOTO_URL_PREFIX = "/uploads/membership/";
    /**
     * 반려·승인 취소 사유의 최대 길이. notification.body 는 255자이고 알림 본문은 사유 앞뒤에 글자를 붙인다
     * (반려 22자, 승인 취소는 날짜까지 53자).
     */
    static final int MAX_REASON_LENGTH = 200;
    /** 관리자 웹 목록의 한 쪽 건수. */
    static final int PAGE_SIZE = 20;
    /** 관리자 웹 목록에서 받는 가장 큰 쪽 번호. 터무니없는 번호로 큰 OFFSET 을 만들지 않는다. */
    private static final int MAX_PAGE = 10_000;
    /** 저장하는 회원권 사진의 긴 변(px). 쇼퍼 앱이 찍어 보내는 크기와 같아서 카드 글자를 관리자가 읽을 수 있다. */
    static final int PHOTO_MAX_LONG_SIDE = 1600;
    /** 정리 작업은 이만큼 지난 파일만 지운다. 방금 저장했지만 아직 커밋되지 않은 제출의 사진을 지우지 않으려는 것이다. */
    static final Duration CLEANUP_MIN_AGE = Duration.ofHours(1);
    /** 탈퇴로 닫은 심사 행에 남기는 사유. */
    static final String WITHDRAWAL_REASON = "회원 탈퇴";

    private static final DateTimeFormatter FULL_DATE = DateTimeFormatter.ofPattern("yyyy년 M월 d일");
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("M월 d일");

    private final MembershipMapper mapper;
    private final NotificationService notificationService;
    /** 제출은 사진을 열기 전과 다 연 뒤에 트랜잭션을 따로 열어야 해서 직접 연다(같은 클래스 안의 호출에는 @Transactional 이 걸리지 않는다). */
    private final TransactionTemplate transaction;
    /** 회원권 사진 폴더. 업로드 폴더 아래 membership 이다. */
    private final Path photoDir;
    private final int maxPending;
    private final int renewalWindowDays;
    private final int revokeGraceDays;

    public MembershipServiceImpl(MembershipMapper mapper, NotificationService notificationService,
                                 PlatformTransactionManager transactionManager,
                                 @Value("${bigcart.upload-dir:uploads}") String uploadDir,
                                 @Value("${bigcart.membership.max-pending:500}") int maxPending,
                                 @Value("${bigcart.membership.renewal-window-days:30}") int renewalWindowDays,
                                 @Value("${bigcart.membership.revoke-grace-days:7}") int revokeGraceDays) {
        if (maxPending < 1 || renewalWindowDays < 0 || revokeGraceDays < 0) {
            throw new IllegalArgumentException("bigcart.membership 설정값을 확인하세요: max-pending 은 1 이상, "
                    + "renewal-window-days 와 revoke-grace-days 는 0 이상이어야 합니다");
        }
        this.mapper = mapper;
        this.notificationService = notificationService;
        this.transaction = new TransactionTemplate(transactionManager);
        this.photoDir = Path.of(uploadDir, "membership").toAbsolutePath().normalize();
        this.maxPending = maxPending;
        this.renewalWindowDays = renewalWindowDays;
        this.revokeGraceDays = revokeGraceDays;
    }

    /**
     * 사진을 여는 일은 이 서버에서 가장 느리고 무겁다. DB 연결과 회원 행 잠금을 쥔 채로 하지 않도록
     * 이 메서드에는 트랜잭션을 걸지 않고, JPEG 바이트를 다 만든 뒤에 트랜잭션을 연다.
     * 이 메서드에서 매퍼를 직접 부르지 않는다: 트랜잭션이 없어도 MyBatis 가 연결을 이 메서드가 끝날 때까지 쥔다.
     * DB 를 읽고 쓰는 일은 모두 transaction 안에서 하고, 그 트랜잭션이 끝나면 연결이 풀로 돌아간다.
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public MembershipStatusDto submit(AuthUser user, MultipartFile image) {
        user.requireRole(Role.SHOPPER);
        if (image == null || image.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "회원권 사진이 필요해요.");
        }
        // 잠그지 않고 먼저 본다: 지금 낼 수 없는 쇼퍼의 사진은 열지도 않는다. 잠근 뒤에 다시 확인한다.
        transaction.executeWithoutResult(status -> requireSubmittable(user.id()));
        byte[] jpeg = reencode(image);
        return transaction.execute(status -> {
            mapper.lockUser(user.id());
            requireSubmittable(user.id());
            // 처음이거나 반려·만료·취소됐으면, 또는 갱신이면 새 행을 만든다 (이전 심사 기록은 남긴다).
            mapper.insert(user.id(), saveImage(user.id(), jpeg));
            return MembershipStatusDto.from(stateOf(user.id()));
        });
    }

    /** 지금 새 사진을 낼 수 있는 쇼퍼인지, 심사 대기에 자리가 있는지. */
    private void requireSubmittable(long userId) {
        MembershipState state = stateOf(userId);
        if (!state.canSubmit()) {
            throw new BusinessException(ErrorCode.INVALID_STATUS, cannotSubmitMessage(state));
        }
        // 쇼퍼마다 심사 중인 건은 하나뿐이지만 계정 수에는 제한이 없어서 전체 건수로 사진이 쌓이는 양을 막는다.
        // 쇼퍼끼리는 잠그지 않으므로 동시에 낸 수만큼은 상한을 넘을 수 있다.
        if (mapper.countPending() >= maxPending) {
            throw new BusinessException(ErrorCode.MEMBERSHIP_REVIEW_BUSY);
        }
    }

    private static String cannotSubmitMessage(MembershipState state) {
        boolean pending = MembershipState.PENDING.equals(state.status())
                || (state.renewal() != null && MembershipState.PENDING.equals(state.renewal().status()));
        if (pending) {
            return "이미 심사 중이에요.";
        }
        return state.renewableFrom() == null
                ? "이미 승인됐어요."
                : "이미 승인됐어요. " + state.renewableFrom().format(FULL_DATE) + "부터 갱신할 수 있어요.";
    }

    @Override
    @Transactional(readOnly = true)
    public MembershipStatusDto getMyStatus(AuthUser user) {
        user.requireRole(Role.SHOPPER);
        return MembershipStatusDto.from(stateOf(user.id()));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isApproved(long userId) {
        return isValid(mapper.selectCurrentApprovalByUser(userId));
    }

    /** 가장 최근 승인 행과 가장 최근 제출 행으로 지금 상태를 정한다. */
    private MembershipState stateOf(long userId) {
        MembershipRowDto latest = mapper.selectLatestByUser(userId);
        if (latest == null) {
            return MembershipState.NOT_SUBMITTED;
        }
        MembershipRowDto approval = mapper.selectCurrentApprovalByUser(userId);
        return MembershipState.of(toStateRow(approval), toStateRow(latest), latest.getToday(), renewalWindowDays);
    }

    private static MembershipState.Row toStateRow(MembershipRowDto row) {
        return row == null ? null : new MembershipState.Row(row.getId(), row.getStatus(), row.getRejectReason(),
                row.getSubmittedAt(), row.getReviewedAt(), row.getValidUntil(), row.getRevokeReason(),
                row.getRevokedAt(), row.getRevokeEffectiveOn());
    }

    /** 승인 행이 만료 전이고 승인 취소의 효력도 생기지 않았는지. */
    private static boolean isValid(MembershipRowDto approval) {
        return approval != null && MembershipState.APPROVED.equals(approval.getStatus());
    }

    @Override
    @Transactional(readOnly = true)
    public MembershipPageDto getPending(int page) {
        int number = pageNumber(page);
        return toPage(mapper.selectPending(offset(number), PAGE_SIZE + 1), number);
    }

    @Override
    @Transactional(readOnly = true)
    public int countPending() {
        return mapper.countPending();
    }

    @Override
    @Transactional(readOnly = true)
    public MembershipPageDto getApproved(int page) {
        int number = pageNumber(page);
        return toPage(mapper.selectValidApprovals(offset(number), PAGE_SIZE + 1), number);
    }

    private static int pageNumber(int page) {
        return Math.min(Math.max(page, 1), MAX_PAGE);
    }

    private static int offset(int page) {
        return (page - 1) * PAGE_SIZE;
    }

    /** 한 건 더 읽어 온 목록으로 다음 쪽이 있는지 정한다. */
    private static MembershipPageDto toPage(List<MembershipRowDto> rows, int page) {
        boolean hasNext = rows.size() > PAGE_SIZE;
        return new MembershipPageDto(hasNext ? List.copyOf(rows.subList(0, PAGE_SIZE)) : rows, page, hasNext);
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
        if (row == null) {
            return false;
        }
        mapper.lockUser(row.getUserId());
        MembershipRowDto current = mapper.selectCurrentApprovalByUser(row.getUserId());
        // 유효한 승인이 있는 쇼퍼의 갱신이면 남은 기간을 잃지 않게 기존 만료일에서 이어 간다.
        // 승인 취소가 예정된 회원권은 이어받지 않는다. 다시 낸 사진이 승인되면 그날부터 1년인 새 회원권이다.
        boolean renewal = isValid(current);
        LocalDate carryUntil = renewal && current.getRevokeEffectiveOn() == null ? current.getValidUntil() : null;
        if (mapper.approve(membershipId, adminId, carryUntil) == 0) {
            return false;
        }
        deletePhotoAfterCommit(row);
        if (renewal) {
            LocalDate validUntil = mapper.selectById(membershipId).getValidUntil();
            notificationService.notify(row.getUserId(), NotificationType.MEMBERSHIP_RESULT,
                    "회원권 갱신이 승인됐어요", "새 유효 기간은 " + validUntil.format(FULL_DATE) + "까지예요.", null);
        } else {
            notificationService.notify(row.getUserId(), NotificationType.MEMBERSHIP_RESULT,
                    "회원권 인증이 승인됐어요", "이제 주문을 수락할 수 있어요.", null);
        }
        return true;
    }

    @Override
    public boolean reject(long membershipId, long adminId, String reason) {
        String trimmed = requireReason(reason, "반려");
        MembershipRowDto row = mapper.selectById(membershipId);
        if (row == null) {
            return false;
        }
        mapper.lockUser(row.getUserId());
        boolean renewal = isValid(mapper.selectCurrentApprovalByUser(row.getUserId()));
        if (mapper.reject(membershipId, adminId, trimmed) == 0) {
            return false;
        }
        deletePhotoAfterCommit(row);
        // 갱신이 반려돼도 기존 승인은 만료일(또는 취소 효력일)까지 그대로다.
        notificationService.notify(row.getUserId(), NotificationType.MEMBERSHIP_RESULT,
                renewal ? "회원권 갱신이 반려됐어요" : "회원권 인증이 반려됐어요",
                "사유: " + trimmed + " · 사진을 다시 제출해 주세요.", null);
        return true;
    }

    @Override
    public boolean revoke(long membershipId, long adminId, String reason) {
        String trimmed = requireReason(reason, "승인 취소");
        MembershipRowDto row = mapper.selectById(membershipId);
        if (row == null) {
            return false;
        }
        mapper.lockUser(row.getUserId());
        // 쇼퍼의 지금 회원권(가장 최근 승인 행)이고 아직 유효할 때만 취소한다.
        MembershipRowDto current = mapper.selectCurrentApprovalByUser(row.getUserId());
        if (!isValid(current) || current.getId() != membershipId
                || mapper.revoke(membershipId, adminId, trimmed, revokeGraceDays) == 0) {
            return false;
        }
        LocalDate effectiveOn = mapper.selectById(membershipId).getRevokeEffectiveOn();
        log.info("회원권 승인을 취소했습니다: membershipId={}, adminId={}, 효력일={}", membershipId, adminId, effectiveOn);
        notificationService.notify(row.getUserId(), NotificationType.MEMBERSHIP_RESULT,
                "회원권 승인이 취소될 예정이에요", revokeNotice(trimmed, effectiveOn), null);
        return true;
    }

    /** 승인 취소 알림 본문. 사유가 가장 길어도 notification.body(255자) 안에 들어간다. */
    static String revokeNotice(String reason, LocalDate effectiveOn) {
        return "사유: " + reason + " · " + effectiveOn.format(SHORT_DATE)
                + "부터 새 주문을 받을 수 없어요. 그 전에 사진을 다시 낼 수 있어요.";
    }

    @Override
    public boolean undoRevoke(long membershipId, long adminId) {
        MembershipRowDto row = mapper.selectById(membershipId);
        if (row == null) {
            return false;
        }
        mapper.lockUser(row.getUserId());
        // 취소 예정인 동안 다시 낸 사진이 승인됐으면 옛 회원권의 취소를 되돌릴 일이 없다.
        MembershipRowDto current = mapper.selectCurrentApprovalByUser(row.getUserId());
        if (!isValid(current) || current.getId() != membershipId || mapper.undoRevoke(membershipId) == 0) {
            return false;
        }
        log.info("회원권 승인 취소를 되돌렸습니다: membershipId={}, adminId={}", membershipId, adminId);
        notificationService.notify(row.getUserId(), NotificationType.MEMBERSHIP_RESULT,
                "회원권 승인 취소가 철회됐어요", "계속 주문을 받을 수 있어요.", null);
        return true;
    }

    private static String requireReason(String reason, String action) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty() || trimmed.length() > MAX_REASON_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    action + " 사유를 1~" + MAX_REASON_LENGTH + "자로 적어 주세요.");
        }
        return trimmed;
    }

    @Override
    public int closePendingForWithdrawal(long userId) {
        mapper.lockUser(userId);
        // 심사 중인 건은 쇼퍼마다 하나뿐이고 언제나 가장 최근 행이다.
        MembershipRowDto latest = mapper.selectLatestByUser(userId);
        int closed = mapper.closePendingByUser(userId, WITHDRAWAL_REASON);
        if (closed > 0 && latest != null && MembershipState.PENDING.equals(latest.getStatus())) {
            deletePhotoAfterCommit(latest);
        }
        return closed;
    }

    @Override
    @Transactional(readOnly = true)
    public int cleanUpPhotos() {
        if (!Files.isDirectory(photoDir)) {
            return 0;
        }
        Set<String> pending = new HashSet<>(mapper.selectPendingPhotoUrls());
        // 파일 시각과 비교하므로 테스트가 바꿔 끼우는 Clock 이 아니라 파일 시스템과 같은 시계를 쓴다.
        Instant cutoff = Instant.now().minus(CLEANUP_MIN_AGE);
        int deleted = 0;
        try (Stream<Path> files = Files.list(photoDir)) {
            for (Path file : files.toList()) {
                if (!Files.isRegularFile(file) || pending.contains(PHOTO_URL_PREFIX + file.getFileName())) {
                    continue;
                }
                try {
                    if (Files.getLastModifiedTime(file).toInstant().isBefore(cutoff) && Files.deleteIfExists(file)) {
                        deleted++;
                    }
                } catch (IOException e) {
                    // 파일 이름에는 쇼퍼 id 가 들어 있어 종류만 남긴다.
                    log.warn("남은 회원권 사진을 지우지 못했습니다: 원인={}", e.getClass().getSimpleName());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException("회원권 사진 폴더를 읽지 못했습니다", e);
        }
        return deleted;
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
            // 예외 메시지에는 쇼퍼 id 가 든 파일 이름이 있어 종류만 남긴다. 남은 파일은 정리 작업이 지운다.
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

    /**
     * 다시 만든 JPEG 를 회원권 사진 폴더에 저장하고 card_image_url 에 넣을 저장 경로(/uploads/membership/파일명)를 돌려준다.
     * 트랜잭션이 롤백되면 저장한 파일을 지운다.
     */
    private String saveImage(long userId, byte[] jpeg) {
        String fileName = userId + "-" + UUID.randomUUID() + ImageReencoder.EXTENSION;
        Path file = photoDir.resolve(fileName);
        // 쓰다가 실패해 덜 써진 파일도 지워지도록 저장하기 전에 등록한다.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    deleteQuietly(file);
                }
            }
        });
        try {
            Files.createDirectories(photoDir);
            Files.write(file, jpeg);
            return PHOTO_URL_PREFIX + fileName;
        } catch (IOException e) {
            throw new UncheckedIOException("회원권 사진을 저장하지 못했습니다", e);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("저장하다 만 회원권 사진을 지우지 못했습니다: 원인={}", e.getClass().getSimpleName());
        }
    }

    /** 올라온 바이트를 실제 사진으로 읽어 긴 변 상한에 맞춘 JPEG 로 다시 만든다. JPEG·PNG 가 아니거나 읽을 수 없으면 INVALID_INPUT. */
    private static byte[] reencode(MultipartFile image) {
        try {
            return ImageReencoder.toJpeg(image.getBytes(), PHOTO_MAX_LONG_SIDE);
        } catch (IOException e) {
            throw new UncheckedIOException("회원권 사진을 읽지 못했습니다", e);
        }
    }
}
