package com.bigcart.server.global.image;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ImageReencoderTest {

    static final Color RED = new Color(220, 30, 30);
    static final Color GREEN = new Color(30, 200, 30);
    static final Color BLUE = new Color(30, 30, 220);
    static final Color YELLOW = new Color(230, 230, 30);

    // ---- 정상 사진 ----

    @Test
    void 상한보다_작은_JPEG는_크기를_그대로_두고_JPEG로_돌려준다() {
        // 앱 세 곳(프로필·회원권·문 앞 배달)이 보내는 것과 같은 모양: 이미 세워진 JPEG, EXIF 없음.
        byte[] result = ImageReencoder.toJpeg(jpeg(quadrants(160, 80)), 1600);

        assertThat(isJpeg(result)).isTrue();
        BufferedImage image = read(result);
        assertThat(image.getWidth()).isEqualTo(160);
        assertThat(image.getHeight()).isEqualTo(80);
        assertCorners(image, RED, GREEN, BLUE, YELLOW);
    }

    @Test
    void 긴_변이_상한을_넘으면_비율을_지켜_줄인다() {
        BufferedImage wide = read(ImageReencoder.toJpeg(jpeg(quadrants(3000, 1500)), 720));
        assertThat(wide.getWidth()).isEqualTo(720);
        assertThat(wide.getHeight()).isEqualTo(360);
        assertCorners(wide, RED, GREEN, BLUE, YELLOW);

        // 2배가 안 되게 넘는 사진(읽을 때 화소를 건너뛰지 않는 길)과 세로로 긴 사진
        BufferedImage tall = read(ImageReencoder.toJpeg(jpeg(quadrants(500, 1000)), 720));
        assertThat(tall.getWidth()).isEqualTo(360);
        assertThat(tall.getHeight()).isEqualTo(720);
        assertCorners(tall, RED, GREEN, BLUE, YELLOW);
    }

    @Test
    void 아주_길쭉한_사진을_줄여도_짧은_변이_0이_되지_않는다() {
        BufferedImage image = read(ImageReencoder.toJpeg(png(solid(4000, 2, BufferedImage.TYPE_INT_RGB, RED)), 100));
        assertThat(image.getWidth()).isEqualTo(100);
        assertThat(image.getHeight()).isEqualTo(1);
    }

    @Test
    void PNG는_JPEG로_바뀌고_투명한_곳은_흰색이_된다() {
        BufferedImage source = new BufferedImage(100, 60, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = source.createGraphics();
        g.setColor(BLUE);
        g.fillRect(0, 0, 50, 60); // 왼쪽 반만 칠하고 오른쪽 반은 투명하게 둔다
        g.dispose();

        byte[] result = ImageReencoder.toJpeg(png(source), 1600);

        assertThat(isJpeg(result)).isTrue();
        BufferedImage image = read(result);
        assertThat(image.getWidth()).isEqualTo(100);
        assertThat(image.getHeight()).isEqualTo(60);
        assertNear(image, 25, 30, BLUE);
        assertNear(image, 75, 30, Color.WHITE);
    }

    @Test
    void 흑백_JPEG와_색상표_PNG도_읽는다() {
        BufferedImage gray = new BufferedImage(40, 20, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = gray.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 40, 20);
        g.dispose();
        assertNear(read(ImageReencoder.toJpeg(jpeg(gray), 1600)), 20, 10, Color.WHITE);

        byte[] reds = {(byte) 220, 30};
        byte[] greens = {30, (byte) 200};
        byte[] blues = {30, 30};
        BufferedImage indexed = new BufferedImage(40, 20, BufferedImage.TYPE_BYTE_INDEXED,
                new IndexColorModel(1, 2, reds, greens, blues));
        assertNear(read(ImageReencoder.toJpeg(png(indexed), 1600)), 20, 10, RED);
    }

    // ---- EXIF ----

    /** 저장된 그림은 왼쪽 위 빨강, 오른쪽 위 초록, 왼쪽 아래 파랑, 오른쪽 아래 노랑. 기대값은 EXIF 규격의 방향 뜻에서 따로 구했다. */
    @ParameterizedTest(name = "방향값 {0}")
    @CsvSource({
            // 방향값, 가로세로가 바뀌나, 세운 뒤의 왼쪽 위, 오른쪽 위, 왼쪽 아래, 오른쪽 아래
            "1, false, R, G, B, Y",
            "2, false, G, R, Y, B",
            "3, false, Y, B, G, R",
            "4, false, B, Y, R, G",
            "5, true,  R, B, G, Y",
            "6, true,  B, R, Y, G",
            "7, true,  Y, G, B, R",
            "8, true,  G, Y, R, B",
    })
    void EXIF_방향값대로_세워서_돌려준다(int orientation, boolean sideways, char tl, char tr, char bl, char br) {
        for (ByteOrder order : new ByteOrder[] {ByteOrder.BIG_ENDIAN, ByteOrder.LITTLE_ENDIAN}) {
            byte[] source = withExif(jpeg(quadrants(160, 80)), exif(order, orientation));

            BufferedImage image = read(ImageReencoder.toJpeg(source, 1600));

            assertThat(image.getWidth()).as("가로 (%s)", order).isEqualTo(sideways ? 80 : 160);
            assertThat(image.getHeight()).as("세로 (%s)", order).isEqualTo(sideways ? 160 : 80);
            assertCorners(image, color(tl), color(tr), color(bl), color(br));
        }
    }

    @Test
    void 줄이면서_방향도_반영한다() {
        // 카메라 원본을 그대로 올리는 경우: 누운 채 저장되고 방향값 6(시계 방향 90도)이 붙는다.
        byte[] source = withExif(jpeg(quadrants(2000, 1000)), exif(ByteOrder.LITTLE_ENDIAN, 6));

        BufferedImage image = read(ImageReencoder.toJpeg(source, 500));

        assertThat(image.getWidth()).isEqualTo(250);
        assertThat(image.getHeight()).isEqualTo(500);
        assertCorners(image, BLUE, RED, YELLOW, GREEN);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 9, 65535})
    void 범위_밖의_방향값은_무시한다(int orientation) {
        BufferedImage image = read(ImageReencoder.toJpeg(
                withExif(jpeg(quadrants(160, 80)), exif(ByteOrder.BIG_ENDIAN, orientation)), 1600));
        assertThat(image.getWidth()).isEqualTo(160);
        assertCorners(image, RED, GREEN, BLUE, YELLOW);
    }

    @Test
    void 어긋난_EXIF는_무시하고_사진은_그대로_읽는다() {
        byte[] plain = jpeg(quadrants(160, 80));
        byte[] good = exif(ByteOrder.BIG_ENDIAN, 6);
        byte[][] broken = {
                Arrays.copyOf(good, 10),                      // 목록 앞에서 끊김
                Arrays.copyOf(good, 20),                      // 항목 중간에서 끊김
                replace(good, 6, "XX".getBytes(StandardCharsets.US_ASCII)), // 바이트 순서 표시가 아님
                replace(good, 10, new byte[] {(byte) 0x7F, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF}), // 목록 위치가 조각 밖
        };
        for (byte[] payload : broken) {
            BufferedImage image = read(ImageReencoder.toJpeg(withExif(plain, payload), 1600));
            assertThat(image.getWidth()).isEqualTo(160);
            assertCorners(image, RED, GREEN, BLUE, YELLOW);
        }
    }

    @Test
    void 다시_만든_사진에는_EXIF와_뒤에_덧붙인_내용이_남지_않는다() {
        byte[] exif = concat(exif(ByteOrder.BIG_ENDIAN, 1), ascii("GPS-35.8714-128.6014"));
        byte[] source = concat(withExif(jpeg(quadrants(160, 80)), exif), ascii("<script>alert(1)</script>"));
        assertThat(contains(source, "GPS-35.8714")).isTrue();

        byte[] result = ImageReencoder.toJpeg(source, 1600);

        assertThat(contains(result, "Exif")).isFalse();
        assertThat(contains(result, "GPS-35.8714")).isFalse();
        assertThat(contains(result, "<script>")).isFalse();
        assertThat(read(result).getWidth()).isEqualTo(160);
    }

    // ---- 거절 ----

    @Test
    void 빈_값은_거절한다() {
        assertInvalid(null);
        assertInvalid(new byte[0]);
    }

    @Test
    void 사진이_아닌_바이트는_거절한다() {
        assertInvalid(ascii("그냥 글자"));
        assertInvalid(ascii("<html><script>alert(1)</script></html>"));
        assertInvalid(ascii("<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>"));
        assertInvalid(ascii("GIF89a\u0001\u0000\u0001\u0000"));
        assertInvalid(ascii("RIFF\u0010\u0000\u0000\u0000WEBPVP8 "));
        assertInvalid(ascii("BM\u0000\u0000\u0000\u0000"));
        assertInvalid(new byte[] {(byte) 0xFF, (byte) 0xD8});
    }

    @Test
    void JDK가_읽을_수_있어도_JPEG와_PNG가_아니면_거절한다() throws IOException {
        for (String format : new String[] {"gif", "bmp"}) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertThat(ImageIO.write(solid(10, 10, BufferedImage.TYPE_INT_RGB, RED), format, out)).isTrue();
            assertInvalid(out.toByteArray());
        }
    }

    @Test
    void 머리만_사진이고_내용이_깨진_파일은_거절한다() {
        byte[] garbage = ascii("이것은 사진이 아니다. ".repeat(20));
        assertInvalid(concat(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}, garbage));
        assertInvalid(concat(Arrays.copyOf(png(quadrants(40, 20)), 8), garbage));
        // 크기 정보까지만 있고 화소가 없는 PNG
        assertInvalid(Arrays.copyOf(png(quadrants(40, 20)), 33));
        // 화소가 시작되기 전에 끊긴 JPEG
        assertInvalid(Arrays.copyOf(jpeg(quadrants(40, 20)), 30));
    }

    @Test
    void 화소_수가_상한을_넘으면_거절하고_상한까지는_받는다() {
        // 1화소 1비트 그림이라 테스트가 쓰는 메모리는 작다. 상한 = 4096 × 3072.
        byte[] atLimit = png(new BufferedImage(4096, 3072, BufferedImage.TYPE_BYTE_BINARY));
        byte[] overLimit = png(new BufferedImage(4096, 3073, BufferedImage.TYPE_BYTE_BINARY));
        assertThat((long) 4096 * 3072).isEqualTo(ImageReencoder.MAX_SOURCE_PIXELS);

        BufferedImage image = read(ImageReencoder.toJpeg(atLimit, 1600));
        assertThat(image.getWidth()).isEqualTo(1600);
        assertThat(image.getHeight()).isEqualTo(1200);

        assertInvalid(overLimit);
    }

    @Test
    void 가로세로만_크게_적은_작은_파일은_디코드하지_않고_바로_거절한다() {
        // 압축 폭탄: 파일은 수십 바이트인데 크기 정보에는 60000 × 60000(36억 화소)이라고 적혀 있다.
        byte[] bomb = pngHeaderOnly(60_000, 60_000);
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertInvalid(bomb));
        // 가로×세로가 int 범위를 넘는 값
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> assertInvalid(pngHeaderOnly(Integer.MAX_VALUE, Integer.MAX_VALUE)));
    }

    @Test
    void 긴_변_상한이_1보다_작으면_호출이_잘못된_것이다() {
        assertThatThrownBy(() -> ImageReencoder.toJpeg(jpeg(quadrants(10, 10)), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- 도우미 ----

    static void assertInvalid(byte[] source) {
        assertThatThrownBy(() -> ImageReencoder.toJpeg(source, 1600))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }

    /** 네 칸을 빨강(왼쪽 위)·초록(오른쪽 위)·파랑(왼쪽 아래)·노랑(오른쪽 아래)으로 칠한 그림. */
    static BufferedImage quadrants(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(RED);
        g.fillRect(0, 0, width / 2, height / 2);
        g.setColor(GREEN);
        g.fillRect(width / 2, 0, width - width / 2, height / 2);
        g.setColor(BLUE);
        g.fillRect(0, height / 2, width / 2, height - height / 2);
        g.setColor(YELLOW);
        g.fillRect(width / 2, height / 2, width - width / 2, height - height / 2);
        g.dispose();
        return image;
    }

    static BufferedImage solid(int width, int height, int type, Color color) {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    static Color color(char name) {
        return switch (name) {
            case 'R' -> RED;
            case 'G' -> GREEN;
            case 'B' -> BLUE;
            default -> YELLOW;
        };
    }

    /** 네 칸의 가운데 색을 본다. */
    static void assertCorners(BufferedImage image, Color topLeft, Color topRight, Color bottomLeft, Color bottomRight) {
        int w = image.getWidth();
        int h = image.getHeight();
        assertNear(image, w / 4, h / 4, topLeft);
        assertNear(image, w * 3 / 4, h / 4, topRight);
        assertNear(image, w / 4, h * 3 / 4, bottomLeft);
        assertNear(image, w * 3 / 4, h * 3 / 4, bottomRight);
    }

    /** JPEG 는 색이 조금 달라지므로 채널마다 40 안쪽이면 같은 색으로 본다. */
    static void assertNear(BufferedImage image, int x, int y, Color expected) {
        Color actual = new Color(image.getRGB(x, y));
        assertThat(Math.abs(actual.getRed() - expected.getRed())
                + Math.abs(actual.getGreen() - expected.getGreen())
                + Math.abs(actual.getBlue() - expected.getBlue()))
                .as("(%d,%d) 의 색 %s, 기대 %s", x, y, actual, expected)
                .isLessThan(120);
        assertThat(Math.abs(actual.getRed() - expected.getRed())).isLessThan(40);
        assertThat(Math.abs(actual.getGreen() - expected.getGreen())).isLessThan(40);
        assertThat(Math.abs(actual.getBlue() - expected.getBlue())).isLessThan(40);
    }

    static byte[] jpeg(BufferedImage image) {
        return write(image, "jpeg");
    }

    static byte[] png(BufferedImage image) {
        return write(image, "png");
    }

    static byte[] write(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertThat(ImageIO.write(image, format, out)).isTrue();
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static BufferedImage read(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            assertThat(image).as("결과를 다시 읽을 수 있어야 한다").isNotNull();
            return image;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static boolean isJpeg(byte[] b) {
        return b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    /** "Exif\0\0" 뒤에 방향값 항목 하나만 든 TIFF 를 붙인 APP1 내용. */
    static byte[] exif(ByteOrder order, int orientation) {
        ByteBuffer tiff = ByteBuffer.allocate(26).order(order);
        tiff.put(order == ByteOrder.BIG_ENDIAN ? ascii("MM") : ascii("II"));
        tiff.putShort((short) 42);
        tiff.putInt(8);              // 첫 목록 위치
        tiff.putShort((short) 1);    // 항목 수
        tiff.putShort((short) 0x0112); // 방향
        tiff.putShort((short) 3);    // SHORT
        tiff.putInt(1);              // 값 1개
        tiff.putShort((short) orientation);
        tiff.putShort((short) 0);
        tiff.putInt(0);              // 다음 목록 없음
        return concat(new byte[] {'E', 'x', 'i', 'f', 0, 0}, tiff.array());
    }

    /** JPEG 시작 표시 바로 뒤에 APP1 조각을 끼워 넣는다(카메라가 저장하는 자리). */
    static byte[] withExif(byte[] jpeg, byte[] payload) {
        int length = payload.length + 2;
        byte[] segment = concat(new byte[] {(byte) 0xFF, (byte) 0xE1, (byte) (length >> 8), (byte) length}, payload);
        return concat(Arrays.copyOf(jpeg, 2), segment, Arrays.copyOfRange(jpeg, 2, jpeg.length));
    }

    /** 서명과 크기 정보(IHDR)만 있는 PNG. */
    static byte[] pngHeaderOnly(int width, int height) {
        ByteBuffer ihdr = ByteBuffer.allocate(17);
        ihdr.put(ascii("IHDR")).putInt(width).putInt(height);
        ihdr.put(new byte[] {8, 2, 0, 0, 0}); // 8비트 RGB
        CRC32 crc = new CRC32();
        crc.update(ihdr.array());
        ByteBuffer out = ByteBuffer.allocate(8 + 4 + 17 + 4);
        out.put(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'});
        out.putInt(13).put(ihdr.array()).putInt((int) crc.getValue());
        return out.array();
    }

    static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    static byte[] replace(byte[] source, int at, byte[] with) {
        byte[] copy = source.clone();
        System.arraycopy(with, 0, copy, at, with.length);
        return copy;
    }

    static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    static boolean contains(byte[] bytes, String text) {
        return new String(bytes, StandardCharsets.ISO_8859_1).contains(text);
    }
}
