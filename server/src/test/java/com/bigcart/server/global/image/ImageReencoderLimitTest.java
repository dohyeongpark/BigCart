package com.bigcart.server.global.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 사진 하나가 서버 메모리와 CPU 를 얼마나 쓸 수 있는지 묶는 상한들.
 * 재 본 값은 보고서(fix-common-image-3-report.md)에 있다.
 */
class ImageReencoderLimitTest {

    // ---- 앱이 보내는 사진은 그대로 통과한다 ----

    @Test
    void 앱이_보내는_크기의_사진은_기준선이든_점진식이든_그대로_받는다() {
        // 앱은 긴 변을 1600 이하로 줄인 JPEG 를 보낸다. 가장 큰 경우는 1600×1600 이다.
        for (boolean progressive : new boolean[] {false, true}) {
            BufferedImage image = read(ImageReencoder.toJpeg(jpeg(1600, 1600, progressive), 1600));
            assertThat(image.getWidth()).isEqualTo(1600);
            assertThat(image.getHeight()).isEqualTo(1600);
        }
        BufferedImage photo = read(ImageReencoder.toJpeg(jpeg(1600, 1200, false), 1600));
        assertThat(photo.getWidth()).isEqualTo(1600);
        assertThat(photo.getHeight()).isEqualTo(1200);
    }

    @Test
    void 사진_여러_장이_한꺼번에_와도_차례로_모두_처리한다() throws Exception {
        byte[] photo = jpeg(1600, 1200, false);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<byte[]>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                results.add(pool.submit(() -> ImageReencoder.toJpeg(photo, 1600)));
            }
            for (Future<byte[]> result : results) {
                assertThat(read(result.get(30, TimeUnit.SECONDS)).getWidth()).isEqualTo(1600);
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(ImageReencoder.SLOTS.availablePermits()).isEqualTo(ImageReencoder.MAX_CONCURRENT_DECODES);
    }

    // ---- 한 변의 길이 ----

    @Test
    void 한_변이_상한까지인_길쭉한_그림은_받는다() {
        BufferedImage wide = read(ImageReencoder.toJpeg(zeroPng(ImageReencoder.MAX_SOURCE_SIDE, 2, 8, 2), 1600));
        assertThat(wide.getWidth()).isEqualTo(1600);
        assertThat(wide.getHeight()).isEqualTo(1);
        BufferedImage tall = read(ImageReencoder.toJpeg(zeroPng(2, ImageReencoder.MAX_SOURCE_SIDE, 8, 2), 1600));
        assertThat(tall.getWidth()).isEqualTo(1);
        assertThat(tall.getHeight()).isEqualTo(1600);
    }

    @ParameterizedTest
    @CsvSource({
            "8001, 1, 8, 2",        // 화소 수는 8001 뿐이지만 한 변이 상한을 넘는다
            "1, 8001, 8, 2",
            "8001, 1, 16, 6",
            "12000000, 1, 16, 6",   // 줄 하나가 96MB 인 PNG. 파일은 100KB 쯤이다
            "1, 12000000, 8, 2",
    })
    void 한_변이_상한을_넘으면_화소_수가_적어도_거절한다(int width, int height, int bitDepth, int colorType) {
        assertTooLarge(zeroPng(width, height, bitDepth, colorType));
    }

    // ---- 여러 번에 나눠 담은 JPEG ----

    @Test
    void 점진식_JPEG는_더_낮은_화소_상한까지만_받는다() {
        // 2000 × 2000 = 400만 화소 = 상한
        assertThat((long) 2000 * 2000).isEqualTo(ImageReencoder.MAX_MULTI_SCAN_PIXELS);
        BufferedImage atLimit = read(ImageReencoder.toJpeg(jpeg(2000, 2000, true), 1600));
        assertThat(atLimit.getWidth()).isEqualTo(1600);

        assertTooLarge(jpeg(2001, 2000, true));
        assertTooLarge(jpeg(4000, 3000, true));
        // 같은 크기의 기준선 JPEG 는 받는다.
        assertThat(read(ImageReencoder.toJpeg(jpeg(4000, 3000, false), 1600)).getWidth()).isEqualTo(1600);
    }

    @Test
    void JPEG_머리에서_한_번에_담긴_기준선인지_가려낸다() {
        assertThat(ImageReencoder.isSingleScanJpeg(jpeg(64, 48, false))).isTrue();
        assertThat(ImageReencoder.isSingleScanJpeg(jpeg(64, 48, true))).isFalse();
        // 흑백(성분 하나)
        assertThat(ImageReencoder.isSingleScanJpeg(jpegHeader(0xC0, 1, 1))).isTrue();
        assertThat(ImageReencoder.isSingleScanJpeg(jpegHeader(0xC0, 3, 3))).isTrue();
        assertThat(ImageReencoder.isSingleScanJpeg(jpegHeader(0xC1, 3, 3))).isTrue();
        // 기준선이지만 성분을 따로 담았다: 디코더가 점진식처럼 그림 전체를 메모리에 올린다
        assertThat(ImageReencoder.isSingleScanJpeg(jpegHeader(0xC0, 3, 1))).isFalse();
        // 점진식, 그 밖의 방식
        assertThat(ImageReencoder.isSingleScanJpeg(jpegHeader(0xC2, 3, 3))).isFalse();
        assertThat(ImageReencoder.isSingleScanJpeg(jpegHeader(0xC9, 3, 3))).isFalse();
    }

    @Test
    void JPEG_머리를_끝까지_따라가지_못하면_한_번에_담긴_것으로_보지_않는다() {
        byte[] soi = {(byte) 0xFF, (byte) 0xD8};
        assertThat(ImageReencoder.isSingleScanJpeg(soi)).isFalse();
        // 조각 사이에 표식이 아닌 바이트가 끼어 있다(디코더는 건너뛰고 계속 읽는다)
        byte[] header = jpegHeader(0xC0, 3, 3);
        byte[] withGarbage = new byte[header.length + 1];
        withGarbage[0] = header[0];
        withGarbage[1] = header[1];
        withGarbage[2] = 0x00;
        System.arraycopy(header, 2, withGarbage, 3, header.length - 2);
        assertThat(ImageReencoder.isSingleScanJpeg(withGarbage)).isFalse();
        // 길이가 파일 밖을 가리킨다
        byte[] cut = java.util.Arrays.copyOf(header, 8);
        assertThat(ImageReencoder.isSingleScanJpeg(cut)).isFalse();
        // 그림 정보가 두 번 나온다
        byte[] twoFrames = new byte[header.length + 19];
        System.arraycopy(header, 0, twoFrames, 0, 21);
        System.arraycopy(header, 2, twoFrames, 21, header.length - 2);
        assertThat(ImageReencoder.isSingleScanJpeg(twoFrames)).isFalse();
    }

    // ---- 디코드한 그림의 크기 ----

    @ParameterizedTest
    @CsvSource({
            // 가로, 세로, 화소당 바이트, 긴 변 상한, 기대하는 건너뛰기
            "1600, 1200, 3, 1600, 1",   // 앱이 보내는 사진
            "3199, 3199, 3, 1600, 1",   // 건너뛰지 않는 가장 큰 그림: 8비트 RGB 31MB
            "3199, 3199, 4, 1600, 1",   // 8비트 RGBA 41MB
            "3199, 3199, 8, 1600, 2",   // 16비트 RGBA 는 82MB 라 한 칸 더 건너뛴다
            "3199, 3199, 6, 1600, 2",   // 16비트 RGB 61MB
            "4096, 3072, 3, 1600, 2",
            "4096, 3072, 8, 1600, 2",   // 2048×1536×8 = 25MB
            "4096, 3072, 8, 4096, 2",   // 긴 변 상한이 커도 메모리 상한이 먼저다
            "4096, 3072, 3, 4096, 1",
            "8000, 1572, 8, 1600, 5",
            "100, 100, 8, 1600, 1",
    })
    void 디코드한_그림이_메모리_상한을_넘지_않게_화소를_건너뛴다(int width, int height, int bytesPerPixel, int maxLongSide, int expected) {
        int step = ImageReencoder.subsamplingStep(width, height, bytesPerPixel, maxLongSide);

        assertThat(step).isEqualTo(expected);
        long decoded = (long) Math.ceil((double) width / step) * (long) Math.ceil((double) height / step) * bytesPerPixel;
        assertThat(decoded).isLessThanOrEqualTo(ImageReencoder.MAX_DECODED_BYTES);
    }

    @Test
    void 화소당_바이트가_큰_16비트_PNG도_같은_크기로_돌려준다() {
        // 16비트 RGBA 2500×2000 = 40MB(상한 안), 3000×2500 = 60MB(상한 밖이라 건너뛰며 읽는다)
        BufferedImage within = read(ImageReencoder.toJpeg(zeroPng(2500, 2000, 16, 6), 1600));
        assertThat(within.getWidth()).isEqualTo(1600);
        assertThat(within.getHeight()).isEqualTo(1280);
        BufferedImage over = read(ImageReencoder.toJpeg(zeroPng(3000, 2500, 16, 6), 1600));
        assertThat(over.getWidth()).isEqualTo(1600);
        assertThat(over.getHeight()).isEqualTo(1333);
    }

    // ---- 동시에 여는 수 ----

    @Test
    void 자리가_없으면_기다리다_SERVER_BUSY_로_끝난다() {
        Semaphore none = new Semaphore(0);
        long started = System.nanoTime();

        assertThatThrownBy(() -> ImageReencoder.toJpeg(jpeg(64, 48, false), 1600, none, 200))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVER_BUSY);
                    assertThat(e.getErrorCode().getStatus().value()).isEqualTo(503);
                    assertThat(e.getMessage()).isEqualTo("지금 요청이 많아요. 잠시 후 다시 시도해 주세요.");
                });

        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)).isGreaterThanOrEqualTo(190);
        assertThat(none.availablePermits()).isZero();
    }

    @Test
    void 기다리는_동안_자리가_나면_처리한다() throws Exception {
        Semaphore one = new Semaphore(0);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Callable<byte[]> upload = () -> ImageReencoder.toJpeg(jpeg(64, 48, false), 1600, one, 10_000);
            Future<byte[]> result = pool.submit(upload);
            while (!one.hasQueuedThreads()) {
                Thread.sleep(5);
            }
            one.release();

            assertThat(read(result.get(10, TimeUnit.SECONDS)).getWidth()).isEqualTo(64);
        } finally {
            pool.shutdownNow();
        }
        assertThat(one.availablePermits()).isEqualTo(1);
    }

    @Test
    void 자리는_성공하든_실패하든_돌려준다() {
        Semaphore one = new Semaphore(1);

        ImageReencoder.toJpeg(jpeg(64, 48, false), 1600, one, 0);
        assertThat(one.availablePermits()).isEqualTo(1);

        // 머리는 멀쩡하고 화소가 끊긴 PNG: 자리를 잡은 뒤 디코드하다 실패한다.
        byte[] png = zeroPng(64, 48, 8, 2);
        byte[] broken = java.util.Arrays.copyOf(png, 33 + 12);
        assertInvalid(() -> ImageReencoder.toJpeg(broken, 1600, one, 0));
        // 자리가 없었다면 SERVER_BUSY 였을 것이다: 디코드까지 갔다는 뜻이다.
        assertThatThrownBy(() -> ImageReencoder.toJpeg(broken, 1600, new Semaphore(0), 0))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SERVER_BUSY));
        assertThat(one.availablePermits()).isEqualTo(1);
    }

    @Test
    void 거절할_사진은_자리를_기다리지_않고_바로_거절한다() {
        Semaphore none = new Semaphore(0);
        long started = System.nanoTime();

        assertInvalid(() -> ImageReencoder.toJpeg("사진이 아니다".getBytes(StandardCharsets.UTF_8), 1600, none, 60_000));
        assertInvalid(() -> ImageReencoder.toJpeg(new byte[0], 1600, none, 60_000));
        assertInvalid(() -> ImageReencoder.toJpeg(zeroPng(8001, 1, 8, 2), 1600, none, 60_000));
        assertInvalid(() -> ImageReencoder.toJpeg(jpeg(2001, 2000, true), 1600, none, 60_000));

        assertThat(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started)).isLessThan(30);
    }

    // ---- 도우미 ----

    static void assertTooLarge(byte[] source) {
        assertThatThrownBy(() -> ImageReencoder.toJpeg(source, 1600))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
                    assertThat(e.getMessage()).contains("너무 커요");
                });
    }

    static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    static BufferedImage read(byte[] bytes) {
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 검은 JPEG. progressive 가 true 면 점진식으로 쓴다. */
    static byte[] jpeg(int width, int height, boolean progressive) {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setProgressiveMode(progressive ? ImageWriteParam.MODE_DEFAULT : ImageWriteParam.MODE_DISABLED);
            writer.setOutput(out);
            writer.write(null, new IIOImage(new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR), null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    /**
     * JPEG 의 머리만 만든다: 시작 표식, 그림 정보(frameMarker, 성분 frameComponents 개), 첫 화소 묶음(성분 scanComponents 개).
     * 화소가 없어 디코드할 수는 없다.
     */
    static byte[] jpegHeader(int frameMarker, int frameComponents, int scanComponents) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeShort(0xFFD8);
            out.writeShort(0xFF00 | frameMarker);
            out.writeShort(8 + 3 * frameComponents);
            out.writeByte(8);
            out.writeShort(48);
            out.writeShort(64);
            out.writeByte(frameComponents);
            for (int i = 1; i <= frameComponents; i++) {
                out.writeByte(i);
                out.writeByte(0x11);
                out.writeByte(0);
            }
            out.writeShort(0xFFDA);
            out.writeShort(6 + 2 * scanComponents);
            out.writeByte(scanComponents);
            for (int i = 1; i <= scanComponents; i++) {
                out.writeByte(i);
                out.writeByte(0);
            }
            out.writeByte(0);
            out.writeByte(63);
            out.writeByte(0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    /**
     * 화소가 모두 0 인 PNG 를 큰 그림을 만들지 않고 바로 쓴다. 잘 압축돼서 3천만 화소도 수백 KB 다.
     * colorType 2 는 RGB, 6 은 RGBA.
     */
    static byte[] zeroPng(int width, int height, int bitDepth, int colorType) {
        int channels = colorType == 6 ? 4 : 3;
        long rowBytes = 1 + (long) width * channels * (bitDepth / 8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            try (DeflaterOutputStream deflate = new DeflaterOutputStream(data, new Deflater(Deflater.BEST_SPEED))) {
                byte[] zeros = new byte[1 << 16];
                for (long left = rowBytes * height; left > 0; ) {
                    int n = (int) Math.min(left, zeros.length);
                    deflate.write(zeros, 0, n);
                    left -= n;
                }
            }
            bytes.write(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
            ByteArrayOutputStream header = new ByteArrayOutputStream();
            DataOutputStream h = new DataOutputStream(header);
            h.writeInt(width);
            h.writeInt(height);
            h.write(new byte[] {(byte) bitDepth, (byte) colorType, 0, 0, 0});
            chunk(bytes, "IHDR", header.toByteArray());
            chunk(bytes, "IDAT", data.toByteArray());
            chunk(bytes, "IEND", new byte[0]);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private static void chunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        DataOutputStream d = new DataOutputStream(out);
        byte[] name = type.getBytes(StandardCharsets.ISO_8859_1);
        d.writeInt(data.length);
        d.write(name);
        d.write(data);
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        d.writeInt((int) crc.getValue());
    }
}
