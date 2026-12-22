package com.ssafy.bigcart.server.member.service;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

/**
 * 프로필 사진 파일. 업로드 폴더 아래 profile 에 두고, 밖에는 users.profile_image_url 값(/uploads/profile/파일명)만 준다.
 * 파일이 DB 와 같이 끝나도록 저장과 삭제 모두 트랜잭션 안에서만 부른다.
 */
@Component
public class ProfileImageStorage {

    private static final Logger log = LoggerFactory.getLogger(ProfileImageStorage.class);

    private static final String URL_PREFIX = "/uploads/profile/";
    /** 받는 형식과 저장할 확장자. 이 폴더는 인증 없이 열리므로 스크립트를 담을 수 있는 svg 같은 형식은 받지 않는다. */
    private static final Map<String, String> EXTENSIONS =
            Map.of("image/jpeg", ".jpg", "image/png", ".png", "image/webp", ".webp");

    private final Path dir;

    public ProfileImageStorage(@Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.dir = Path.of(uploadDir, "profile").toAbsolutePath().normalize();
    }

    /** 사진을 저장하고 profile_image_url 에 넣을 값을 돌려준다. 트랜잭션이 롤백되면 저장한 파일을 지운다. */
    public String save(long userId, MultipartFile image) {
        if (image.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "프로필 사진이 필요해요.");
        }
        String contentType = image.getContentType();
        String extension = contentType == null ? null : EXTENSIONS.get(contentType);
        if (extension == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "JPG, PNG, WebP 사진만 올릴 수 있어요.");
        }
        String fileName = userId + "-" + UUID.randomUUID() + extension;
        Path file = dir.resolve(fileName);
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
            Files.createDirectories(dir);
            image.transferTo(file);
        } catch (IOException e) {
            throw new UncheckedIOException("프로필 사진을 저장하지 못했습니다", e);
        }
        return URL_PREFIX + fileName;
    }

    /** 커밋된 뒤에 이 주소의 파일을 지운다. 사진이 없던 회원(null)이면 아무 일도 하지 않는다. */
    public void deleteAfterCommit(String imageUrl) {
        if (imageUrl == null) {
            return;
        }
        Path file = toFile(imageUrl);
        if (file == null) {
            log.warn("프로필 사진 폴더 밖의 주소라 지우지 않습니다");
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteQuietly(file);
            }
        });
    }

    /** 주소를 프로필 사진 폴더 바로 아래 파일로 바꾼다. 폴더 밖을 가리키면 null. */
    private Path toFile(String imageUrl) {
        if (!imageUrl.startsWith(URL_PREFIX)) {
            return null;
        }
        Path file = dir.resolve(imageUrl.substring(URL_PREFIX.length())).normalize();
        return dir.equals(file.getParent()) ? file : null;
    }

    /** 이미 끝난 요청을 실패로 만들지 않도록 삭제 예외는 경고 로그로 끝낸다. */
    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("프로필 사진을 지우지 못했습니다: {}, 원인={}", file.getFileName(), e.getClass().getSimpleName());
        }
    }
}
