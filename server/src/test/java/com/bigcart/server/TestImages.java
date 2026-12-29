package com.bigcart.server;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/**
 * 사진을 올리는 테스트가 쓰는 진짜 사진 바이트.
 * 서버가 올라온 사진을 실제로 디코드하므로({@code ImageReencoder}) 아무 바이트나 넣으면 400 이 된다.
 */
public final class TestImages {

    private TestImages() {
    }

    /** 가로 64, 세로 48 인 JPEG. */
    public static byte[] jpeg() {
        return jpeg(64, 48);
    }

    public static byte[] jpeg(int width, int height) {
        return write(width, height, "jpeg");
    }

    /** 가로 64, 세로 48 인 PNG. */
    public static byte[] png() {
        return png(64, 48);
    }

    public static byte[] png(int width, int height) {
        return write(width, height, "png");
    }

    /** 저장된 파일 바이트를 그림으로 읽는다. 사진이 아니면 null. */
    public static BufferedImage read(byte[] bytes) {
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] write(int width, int height, String format) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(40, 120, 200));
        g.fillRect(0, 0, width, height);
        g.dispose();
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(image, format, out)) {
                throw new IllegalStateException(format + " 로 쓸 수 없습니다");
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
