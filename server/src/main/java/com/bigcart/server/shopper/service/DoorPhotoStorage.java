package com.bigcart.server.shopper.service;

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
 * 문 앞 배달 사진 파일. 업로드 폴더 아래 door 에 두고, 밖에는 orders.delivery_photo_url 값(/uploads/door/파일명)만 준다.
 * 이 폴더는 로그인 없이 열리므로 올라온 파일을 그대로 두지 않고, 사진으로 읽어 JPEG 로 다시 만든 것만 저장한다.
 * 사진을 다시 만드는 일({@link #toUploadJpeg})은 느리므로 트랜잭션을 열기 전에 부른다.
 * 파일이 DB 와 같이 끝나도록 저장({@link #saveUpload})은 트랜잭션 안에서만 부른다.
 */
@Component
public class DoorPhotoStorage {

    private static final Logger log = LoggerFactory.getLogger(DoorPhotoStorage.class);
    /** 업로드 파일을 내려주는 URL 접두어(시드의 /uploads/... 와 같은 형식). */
    private static final String UPLOAD_URL_PREFIX = "/uploads/";
    /** 문 앞 배달 사진을 저장할 폴더. */
    private static final String FOLDER = "door";
    /** 문 앞 배달 사진을 저장할 때의 긴 변 상한(px). 쇼퍼 앱이 올리기 전에 줄이는 크기(UPLOAD_MAX_SIDE)와 같다. */
    static final int UPLOAD_PHOTO_MAX_SIDE = 1600;

    /** 업로드 파일을 둘 폴더. 운영 컨테이너는 작업 폴더가 /app 이라 기본값이 /app/uploads 볼륨이 된다. */
    private final Path uploadDir;

    public DoorPhotoStorage(@Value("${bigcart.upload-dir:uploads}") String uploadDir) {
        this.uploadDir = Path.of(uploadDir);
    }

    /**
     * 올라온 사진을 읽어 JPEG 로 다시 만든다. 공개 주소로 내려가므로 올라온 바이트를 그대로 저장하지 않는다
     * (요청의 Content-Type 은 믿지 않는다. 사진이 아니면 INVALID_INPUT, 촬영 위치 같은 EXIF 는 빠진다).
     * 트랜잭션 밖에서 부른다.
     */
    public byte[] toUploadJpeg(MultipartFile file) {
        try {
            return ImageReencoder.toJpeg(file.getBytes(), UPLOAD_PHOTO_MAX_SIDE);
        } catch (IOException e) {
            throw new UncheckedIOException("올라온 사진을 읽지 못했습니다", e);
        }
    }

    /**
     * 업로드 폴더의 door 아래에 {주문id}-{uuid}.jpg 로 저장하고, 내려줄 URL 경로(/uploads/door/파일명)를 돌려준다.
     * jpeg 는 {@link #toUploadJpeg} 가 만든 바이트다. 트랜잭션이 롤백되면 방금 저장한 파일을 지운다.
     */
    public String saveUpload(long orderId, byte[] jpeg) {
        try {
            Path dir = uploadDir.resolve(FOLDER);
            Files.createDirectories(dir);
            String fileName = orderId + "-" + UUID.randomUUID() + ImageReencoder.EXTENSION;
            Path saved = dir.resolve(fileName).toAbsolutePath();
            // 쓰다가 실패해 덜 써진 파일도 지워지도록 저장하기 전에 등록한다.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        deleteQuietly(saved);
                    }
                }
            });
            Files.write(saved, jpeg);
            return UPLOAD_URL_PREFIX + FOLDER + "/" + fileName;
        } catch (IOException e) {
            throw new UncheckedIOException("업로드 파일을 저장하지 못했습니다: " + FOLDER, e);
        }
    }

    /** 이미 끝난 요청을 실패로 만들지 않도록 삭제 예외는 경고 로그로 끝낸다. */
    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            log.warn("업로드 파일을 지우지 못했습니다: {}, 원인={}", file.getFileName(), e.getClass().getSimpleName());
        }
    }
}
