package com.bigcart.server.shopper.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.TestImages;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

class DoorPhotoStorageTest {

    @TempDir
    Path uploadDir;

    DoorPhotoStorage storage;

    @BeforeEach
    void setUp() {
        storage = new DoorPhotoStorage(uploadDir.toString());
    }

    @AfterEach
    void clearTransaction() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void PNG_도_JPEG_로_다시_만들고_긴_변을_1600_으로_줄인다() {
        MockMultipartFile photo = new MockMultipartFile("photo", "door.webp", "image/webp", TestImages.png(2000, 1000));

        byte[] jpeg = storage.toUploadJpeg(photo);

        assertThat(jpeg[0] & 0xFF).isEqualTo(0xFF);
        assertThat(jpeg[1] & 0xFF).isEqualTo(0xD8);
        BufferedImage image = TestImages.read(jpeg);
        assertThat(image.getWidth()).isEqualTo(1600);
        assertThat(image.getHeight()).isEqualTo(800);
    }

    @Test
    void 사진이_아닌_파일은_INVALID_INPUT_이다() {
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile photo = new MockMultipartFile("photo", "door.jpg", "image/jpeg", html);

        assertThatThrownBy(() -> storage.toUploadJpeg(photo))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void 사진을_읽지_못하면_UncheckedIOException_이다() {
        MultipartFile photo = new MockMultipartFile("photo", "door.jpg", "image/jpeg", TestImages.jpeg()) {
            @Override
            public byte[] getBytes() throws IOException {
                throw new IOException("disk");
            }
        };

        assertThatThrownBy(() -> storage.toUploadJpeg(photo))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessage("올라온 사진을 읽지 못했습니다");
    }

    @Test
    void 저장하면_주문번호와_uuid_로_door_폴더에_두고_공개_경로를_돌려준다() throws Exception {
        byte[] jpeg = storage.toUploadJpeg(new MockMultipartFile("photo", "door.jpg", "image/jpeg", TestImages.jpeg()));
        beginTransaction();

        String url = storage.saveUpload(42, jpeg);

        assertThat(url).startsWith("/uploads/door/42-").endsWith(".jpg");
        Path saved = uploadDir.resolve(url.substring("/uploads/".length()));
        assertThat(saved).exists();
        assertThat(Files.readAllBytes(saved)).isEqualTo(jpeg);
        complete(TransactionSynchronization.STATUS_COMMITTED);
        assertThat(saved).exists();
    }

    @Test
    void 트랜잭션이_롤백되면_방금_저장한_파일을_지운다() throws Exception {
        byte[] jpeg = storage.toUploadJpeg(new MockMultipartFile("photo", "door.jpg", "image/jpeg", TestImages.jpeg()));
        beginTransaction();
        String url = storage.saveUpload(7, jpeg);
        Path saved = uploadDir.resolve(url.substring("/uploads/".length()));
        assertThat(saved).exists();

        complete(TransactionSynchronization.STATUS_ROLLED_BACK);

        assertThat(saved).doesNotExist();
    }

    @Test
    void 저장_폴더를_만들지_못하면_UncheckedIOException_이다() throws Exception {
        Files.writeString(uploadDir.resolve("door"), "not a directory");
        beginTransaction();

        assertThatThrownBy(() -> storage.saveUpload(1, TestImages.jpeg()))
                .isInstanceOf(UncheckedIOException.class)
                .hasMessage("업로드 파일을 저장하지 못했습니다: door");
    }

    private static void beginTransaction() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
    }

    private static void complete(int status) {
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        for (TransactionSynchronization synchronization : synchronizations) {
            synchronization.afterCompletion(status);
        }
        TransactionSynchronizationManager.clearSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }
}
