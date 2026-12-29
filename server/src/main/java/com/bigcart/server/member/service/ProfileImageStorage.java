package com.bigcart.server.member.service;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.global.image.ImageReencoder;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * 파일이 DB 와 같이 끝나도록 저장({@link #save})과 삭제({@link #deleteAfterCommit}) 모두 트랜잭션 안에서만 부른다.
 * 이 폴더는 로그인 없이 열리므로 올라온 파일을 그대로 두지 않고, 사진으로 읽어 JPEG 로 다시 만든 것만 저장한다.
 * 사진을 다시 만드는 일({@link #reencode})은 느리므로 트랜잭션을 열기 전에 부른다.
 */
@Component
public class ProfileImageStorage {

    private static final Logger log = LoggerFactory.getLogger(ProfileImageStorage.class);

    private static final String URL_PREFIX = "/uploads/profile/";
    /** 저장하는 사진의 긴 변 상한(px). 앱이 올리기 전에 줄이는 크기(core/util/ProfileImage.kt)와 같다. */
    static final int MAX_LONG_SIDE = 720;
    /** 이 API 가 받는 파일 크기 상한(2MB). 앱이 줄여 보내는 사진은 수백 KB 다. */
    static final long MAX_BYTES = 2L * 1024 * 1024;

    private final Path dir;

    public ProfileImageStorage(@Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.dir = Path.of(uploadDir, "profile").toAbsolutePath().normalize();
    }

    /**
     * 올라온 파일을 사진으로 읽어 긴 변 {@link #MAX_LONG_SIDE}px 이하의 JPEG 바이트로 다시 만든다. 파일은 쓰지 않는다.
     * 비었거나, {@link #MAX_BYTES} 를 넘거나, JPG·PNG 로 읽히지 않으면 INVALID_INPUT. 요청이 적어 보낸 형식(Content-Type)과 파일 이름은 보지 않는다.
     * DB 연결과 행 잠금을 쥔 채로 부르지 않는다(트랜잭션 밖에서 부른다).
     */
    public byte[] reencode(MultipartFile image) {
        if (image.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "프로필 사진이 필요해요.");
        }
        if (image.getSize() > MAX_BYTES) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "프로필 사진은 2MB 이하로 올려 주세요.");
        }
        try {
            return ImageReencoder.toJpeg(image.getBytes(), MAX_LONG_SIDE);
        } catch (IOException e) {
            throw new UncheckedIOException("올라온 프로필 사진을 읽지 못했습니다", e);
        }
    }

    /**
     * {@link #reencode} 가 만든 JPEG 를 저장하고 profile_image_url 에 넣을 값을 돌려준다. 트랜잭션이 롤백되면 저장한 파일을 지운다.
     * 파일 이름은 임의 값뿐이다. 이 주소는 후기 목록처럼 로그인 없이 보이는 곳에 나가므로 회원 번호를 넣지 않는다.
     */
    public String save(byte[] jpeg) {
        String fileName = UUID.randomUUID() + ImageReencoder.EXTENSION;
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
            Files.write(file, jpeg);
        } catch (IOException e) {
            throw new UncheckedIOException("프로필 사진을 저장하지 못했습니다", e);
        }
        return URL_PREFIX + fileName;
    }

    /**
     * 커밋된 뒤에 이 주소의 파일을 지운다. 사진이 없던 회원(null)이면 아무 일도 하지 않는다.
     * 파일 이름 모양은 보지 않으므로 전에 "회원번호-임의값.확장자" 로 저장한 사진도 지운다.
     */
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
