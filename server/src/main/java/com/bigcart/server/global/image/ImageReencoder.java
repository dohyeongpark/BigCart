package com.bigcart.server.global.image;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.DataBuffer;
import java.awt.image.SampleModel;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Iterator;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * 올라온 사진을 실제로 디코드해 JPEG 로 다시 만든다. 프로필·회원권·문 앞 배달 사진이 같이 쓴다.
 * 요청의 Content-Type 과 파일 이름은 보지 않고 바이트만 본다. 다시 만든 바이트에는 화소만 남아
 * EXIF(촬영 위치 등)와 사진 뒤에 덧붙인 다른 내용이 빠진다.
 *
 * <ul>
 *   <li>받는 형식은 JPEG·PNG 뿐이다(앱 세 곳이 모두 기기에서 JPEG 로 만들어 보낸다). WebP 는 JDK 가 읽지 못해 받지 않는다.</li>
 *   <li>JPEG 의 EXIF 방향값은 반영해 돌려서 돌려준다.</li>
 *   <li>가로×세로가 {@link #MAX_SOURCE_PIXELS} 를 넘거나 한 변이 {@link #MAX_SOURCE_SIDE} 를 넘으면 디코드하기 전에 거절한다.
 *       여러 번에 나눠 담은 JPEG(점진식 등)는 {@link #MAX_MULTI_SCAN_PIXELS} 까지만 받는다.</li>
 *   <li>읽을 수 없으면 {@code BusinessException(INVALID_INPUT)}.</li>
 *   <li>동시에 {@link #MAX_CONCURRENT_DECODES} 장까지만 연다. 자리가 나지 않으면 {@code BusinessException(SERVER_BUSY)}(503).</li>
 * </ul>
 *
 * <p>사진을 여는 일은 이 서버에서 가장 무겁고, 자리를 기다리느라 {@link #SLOT_WAIT_MILLIS} 까지 설 수 있다.
 * DB 트랜잭션이나 행 잠금을 잡기 전에 부른다.
 *
 * <p>상한은 운영과 같은 조건(메모리 1GB 컨테이너, 힙 75%)에서 재서 정했다. 줄이기 전에는 수백 KB 짜리 파일 하나가
 * 힙을 500MB 넘게 쓰거나(가로 3천만 화소 PNG), 3천만 화소 점진식 JPEG 8장이 겹쳐 프로세스가 죽었다.
 */
public final class ImageReencoder {

    /**
     * 디코드하기 전에 거절하는 원본 화소 수(가로×세로) 상한. 1200만 화소급 카메라의 원본(4096×3072)까지다.
     * 앱은 긴 변 1600 이하(256만 화소 이하)로 줄여 보낸다.
     */
    public static final long MAX_SOURCE_PIXELS = 4096L * 3072;
    /**
     * 원본 한 변의 상한(px). PNG 디코더는 한 줄을 통째로 메모리에 올리므로(화소를 건너뛰며 읽어도 같다)
     * 화소 수가 적어도 한 변이 아주 긴 그림은 받지 않는다.
     */
    public static final int MAX_SOURCE_SIDE = 8000;
    /**
     * 여러 번에 나눠 담은 JPEG(점진식, 성분을 따로 담은 것)의 화소 수 상한. 이런 파일은 디코더가 그림 전체의 계수를
     * JVM 힙 밖 메모리에 올려(화소당 6바이트쯤) -Xmx 로 막히지 않는다. 앱이 보내는 가장 큰 사진(1600×1600)은 통과한다.
     */
    public static final long MAX_MULTI_SCAN_PIXELS = 4_000_000L;
    /**
     * 디코드한 그림이 차지해도 되는 바이트 상한. 넘으면 읽을 때 화소를 더 건너뛴다(16비트 PNG 처럼 화소당 바이트가 큰 그림).
     * 8비트 RGBA 3199×3199(긴 변 1600 으로 줄일 때 건너뛰지 않고 읽는 가장 큰 그림, 41MB)는 그대로 읽는다.
     */
    public static final long MAX_DECODED_BYTES = 48L * 1024 * 1024;
    /** 동시에 여는 사진 수. 한 장이 힙을 수십 MB 쓰고 CPU 를 0.1~0.5초 쓴다. */
    public static final int MAX_CONCURRENT_DECODES = 2;
    /** 자리가 날 때까지 기다리는 시간(ms). 지나면 SERVER_BUSY. */
    public static final long SLOT_WAIT_MILLIS = 3_000;
    /** 다시 만드는 JPEG 의 품질(0~1). 앱이 올릴 때 쓰는 85 와 같다. */
    public static final float JPEG_QUALITY = 0.85f;
    /** 돌려주는 바이트의 형식. 저장할 파일 확장자와 응답 Content-Type 에 쓴다. */
    public static final String EXTENSION = ".jpg";
    public static final String CONTENT_TYPE = "image/jpeg";

    private static final String JPEG = "jpeg";
    private static final String PNG = "png";
    /** 화소 형식을 알 수 없을 때 잡는 화소당 바이트(16비트 RGBA). */
    private static final int UNKNOWN_BYTES_PER_PIXEL = 8;

    /** 사진을 여는 자리. 먼저 온 요청부터 준다. */
    static final Semaphore SLOTS = new Semaphore(MAX_CONCURRENT_DECODES, true);

    private ImageReencoder() {
    }

    /**
     * 사진 바이트를 긴 변이 maxLongSide 이하인 JPEG 바이트로 바꾼다. 작은 사진은 키우지 않는다.
     *
     * @throws BusinessException INVALID_INPUT — 비었거나, JPEG·PNG 가 아니거나, 읽을 수 없거나, 크기가 상한을 넘을 때.
     *                           SERVER_BUSY — 다른 사진을 여는 중이라 {@link #SLOT_WAIT_MILLIS} 안에 자리가 나지 않을 때
     */
    public static byte[] toJpeg(byte[] source, int maxLongSide) {
        return toJpeg(source, maxLongSide, SLOTS, SLOT_WAIT_MILLIS);
    }

    /** 자리와 기다리는 시간을 받는다(테스트가 쓴다). 거절할 사진은 자리를 잡기 전에 거절한다. */
    static byte[] toJpeg(byte[] source, int maxLongSide, Semaphore slots, long waitMillis) {
        if (maxLongSide < 1) {
            throw new IllegalArgumentException("maxLongSide 는 1 이상이어야 합니다: " + maxLongSide);
        }
        if (source == null || source.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진이 필요해요.");
        }
        String format = sniffFormat(source);
        if (format == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "JPG, PNG 사진만 올릴 수 있어요.");
        }
        boolean jpeg = JPEG.equals(format);
        Header header = readHeader(source, format);
        long pixelLimit = jpeg && !isSingleScanJpeg(source) ? MAX_MULTI_SCAN_PIXELS : MAX_SOURCE_PIXELS;
        if (header.width() > MAX_SOURCE_SIDE || header.height() > MAX_SOURCE_SIDE
                || (long) header.width() * header.height() > pixelLimit) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진이 너무 커요. 더 작은 사진으로 올려 주세요.");
        }
        int step = subsamplingStep(header.width(), header.height(), header.bytesPerPixel(), maxLongSide);
        int orientation = jpeg ? readExifOrientation(source) : 1;
        acquire(slots, waitMillis);
        try {
            Decoded decoded = decode(source, format, step);
            return encode(uprightWithin(decoded, orientation, maxLongSide));
        } finally {
            slots.release();
        }
    }

    private static void acquire(Semaphore slots, long waitMillis) {
        try {
            if (slots.tryAcquire(waitMillis, TimeUnit.MILLISECONDS)) {
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        throw new BusinessException(ErrorCode.SERVER_BUSY);
    }

    /** 앞머리 바이트로 형식을 정한다. JPEG·PNG 가 아니면 null. */
    private static String sniffFormat(byte[] b) {
        if (b.length >= 3 && u(b[0]) == 0xFF && u(b[1]) == 0xD8 && u(b[2]) == 0xFF) {
            return JPEG;
        }
        if (b.length >= 8 && u(b[0]) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == '\r' && b[5] == '\n' && u(b[6]) == 0x1A && b[7] == '\n') {
            return PNG;
        }
        return null;
    }

    /** 그림을 풀지 않고 크기와 화소 형식만 읽는다. */
    private static Header readHeader(byte[] source, String format) {
        ImageReader reader = reader(format);
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(source))) {
            // 세 번째 값 true: 글자 덩어리 같은 부가 정보는 풀지 않는다.
            reader.setInput(in, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width < 1 || height < 1) {
                throw unreadable();
            }
            // read 가 기본으로 만드는 그림의 형식은 목록의 첫 번째다.
            Iterator<ImageTypeSpecifier> types = reader.getImageTypes(0);
            int bytesPerPixel = types != null && types.hasNext() ? bytesPerPixel(types.next()) : UNKNOWN_BYTES_PER_PIXEL;
            return new Header(width, height, bytesPerPixel);
        } catch (BusinessException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw unreadable();
        } finally {
            reader.dispose();
        }
    }

    private record Header(int width, int height, int bytesPerPixel) {
    }

    private static int bytesPerPixel(ImageTypeSpecifier type) {
        SampleModel model = type.getSampleModel();
        return Math.max(1, model.getNumDataElements() * DataBuffer.getDataTypeSize(model.getDataType()) / 8);
    }

    /**
     * 읽을 때 몇 화소마다 하나씩 읽을지. 긴 변이 maxLongSide 의 2배 이상이면 건너뛰어 읽고,
     * 그래도 디코드한 그림이 {@link #MAX_DECODED_BYTES} 를 넘으면 더 건너뛴다.
     */
    static int subsamplingStep(int width, int height, int bytesPerPixel, int maxLongSide) {
        int step = Math.max(1, Math.max(width, height) / maxLongSide);
        while (decodedBytes(width, height, bytesPerPixel, step) > MAX_DECODED_BYTES) {
            step++;
        }
        return step;
    }

    private static long decodedBytes(int width, int height, int bytesPerPixel, int step) {
        long w = (width + step - 1L) / step;
        long h = (height + step - 1L) / step;
        return w * h * bytesPerPixel;
    }

    /**
     * 화소 데이터가 한 번에(모든 성분이 한 묶음으로) 담긴 기준선 JPEG 인지 머리의 조각만 보고 판단한다.
     * 점진식이거나 성분을 따로 담은 파일은 디코더가 그림 전체의 계수를 힙 밖 메모리에 올린다.
     * 조각을 끝까지 따라가지 못하면 아니라고 본다(더 낮은 상한을 적용한다).
     */
    static boolean isSingleScanJpeg(byte[] b) {
        int pos = 2;
        int frameComponents = 0;
        while (pos + 4 <= b.length) {
            if (u(b[pos]) != 0xFF) {
                return false;
            }
            int marker = u(b[pos + 1]);
            if (marker == 0xFF) { // 채움 바이트
                pos++;
                continue;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) { // 길이가 없는 조각
                pos += 2;
                continue;
            }
            if (marker == 0xD8 || marker == 0xD9) { // 시작 표식이 또 나오거나 화소 없이 끝남
                return false;
            }
            int length = u16(b, pos + 2, true);
            if (length < 2 || pos + 2 + length > b.length) {
                return false;
            }
            if (marker == 0xC0 || marker == 0xC1) { // 기준선·순차 방식의 그림 정보
                if (frameComponents != 0 || length < 8) {
                    return false;
                }
                frameComponents = u(b[pos + 9]);
            } else if (marker >= 0xC2 && marker <= 0xCF && marker != 0xC4) { // 점진식 등 다른 방식(0xC4 는 표)
                return false;
            } else if (marker == 0xDA) { // 첫 화소 묶음: 성분이 모두 들어 있어야 한 번에 담긴 것이다
                return frameComponents > 0 && length >= 3 && u(b[pos + 4]) == frameComponents;
            }
            pos += 2 + length;
        }
        return false;
    }

    /** step 화소마다 하나씩 읽는다. 크기 상한은 부르기 전에 확인한다. */
    private static Decoded decode(byte[] source, String format, int step) {
        ImageReader reader = reader(format);
        try (ImageInputStream in = new MemoryCacheImageInputStream(new ByteArrayInputStream(source))) {
            reader.setInput(in, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            ImageReadParam param = reader.getDefaultReadParam();
            if (step > 1) {
                param.setSourceSubsampling(step, step, 0, 0);
            }
            BufferedImage image = reader.read(0, param);
            if (image == null) {
                throw unreadable();
            }
            return new Decoded(image, width, height);
        } catch (BusinessException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            // 깨진 파일은 디코더가 IOException 말고도 여러 런타임 예외로 알린다. 모두 읽을 수 없는 사진으로 본다.
            throw unreadable();
        } finally {
            reader.dispose();
        }
    }

    private static ImageReader reader(String format) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format);
        if (!readers.hasNext()) {
            throw new IllegalStateException("이 JVM 에 " + format + " 디코더가 없습니다");
        }
        return readers.next();
    }

    /** 디코드한 그림과 원본의 가로세로. 화소를 건너뛰며 읽었으면 그림이 원본보다 작다. */
    private record Decoded(BufferedImage image, int sourceWidth, int sourceHeight) {
    }

    private static BusinessException unreadable() {
        return new BusinessException(ErrorCode.INVALID_INPUT, "사진을 읽을 수 없어요. 다른 사진으로 다시 올려 주세요.");
    }

    /** EXIF 방향대로 세우고 긴 변을 maxLongSide 이하로 줄여, 투명한 곳은 흰색인 RGB 그림으로 만든다. */
    private static BufferedImage uprightWithin(Decoded decoded, int orientation, int maxLongSide) {
        BufferedImage src = decoded.image();
        int w = src.getWidth();
        int h = src.getHeight();
        // 결과 크기는 원본의 가로세로 비율로 정한다(건너뛰며 읽은 그림은 올림 때문에 비율이 조금 다르다).
        double scale = Math.min(1.0, (double) maxLongSide / Math.max(decoded.sourceWidth(), decoded.sourceHeight()));
        int sw = Math.max(1, (int) Math.round(decoded.sourceWidth() * scale));
        int sh = Math.max(1, (int) Math.round(decoded.sourceHeight() * scale));
        boolean sideways = orientation >= 5;
        BufferedImage out = new BufferedImage(sideways ? sh : sw, sideways ? sw : sh, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, out.getWidth(), out.getHeight());
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            AffineTransform transform = orientationTransform(orientation, sw, sh);
            transform.scale((double) sw / w, (double) sh / h);
            g.drawImage(src, transform, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    /**
     * 가로 w, 세로 h 인 그림을 EXIF 방향값(1~8)에 맞게 세우는 변환. 5~8 은 결과의 가로세로가 바뀐다.
     * AffineTransform(m00, m10, m01, m11, m02, m12): x' = m00·x + m01·y + m02, y' = m10·x + m11·y + m12.
     */
    private static AffineTransform orientationTransform(int orientation, int w, int h) {
        return switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);   // 좌우 뒤집기
            case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);  // 180도
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);   // 상하 뒤집기
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);    // 왼쪽 위 대각선으로 뒤집기
            case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);   // 시계 방향 90도
            case 7 -> new AffineTransform(0, -1, -1, 0, h, w);  // 오른쪽 위 대각선으로 뒤집기
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);   // 시계 반대 방향 90도
            default -> new AffineTransform();
        };
    }

    private static byte[] encode(BufferedImage image) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName(JPEG);
        if (!writers.hasNext()) {
            throw new IllegalStateException("이 JVM 에 jpeg 인코더가 없습니다");
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(out);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            writer.write(null, new IIOImage(image, null, null), param);
        } catch (IOException e) {
            throw new UncheckedIOException("사진을 JPEG 로 만들지 못했습니다", e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    // ---- EXIF 방향값 ----

    /**
     * JPEG 의 APP1(Exif) 조각에서 방향값(태그 0x0112)을 읽는다. 없거나 형식이 어긋나면 1(그대로).
     * 화소 데이터(SOS)가 시작되면 더 찾지 않는다.
     */
    private static int readExifOrientation(byte[] b) {
        int pos = 2;
        while (pos + 4 <= b.length) {
            if (u(b[pos]) != 0xFF) {
                return 1;
            }
            int marker = u(b[pos + 1]);
            if (marker == 0xFF) { // 채움 바이트
                pos++;
                continue;
            }
            if (marker == 0xDA || marker == 0xD9) { // 화소 데이터 시작, 파일 끝
                return 1;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD8)) { // 길이가 없는 조각
                pos += 2;
                continue;
            }
            int length = u16(b, pos + 2, true);
            if (length < 2 || pos + 2 + length > b.length) {
                return 1;
            }
            if (marker == 0xE1 && length >= 8 && b[pos + 4] == 'E' && b[pos + 5] == 'x' && b[pos + 6] == 'i'
                    && b[pos + 7] == 'f' && b[pos + 8] == 0 && b[pos + 9] == 0) {
                return orientationFromTiff(b, pos + 10, pos + 2 + length);
            }
            pos += 2 + length;
        }
        return 1;
    }

    /** TIFF 머리(start 부터 end 앞까지)의 첫 목록에서 방향값을 찾는다. */
    private static int orientationFromTiff(byte[] b, int start, int end) {
        if (start + 8 > end) {
            return 1;
        }
        boolean bigEndian;
        if (b[start] == 'M' && b[start + 1] == 'M') {
            bigEndian = true;
        } else if (b[start] == 'I' && b[start + 1] == 'I') {
            bigEndian = false;
        } else {
            return 1;
        }
        if (u16(b, start + 2, bigEndian) != 42) {
            return 1;
        }
        long ifdOffset = u32(b, start + 4, bigEndian);
        if (ifdOffset < 8 || start + ifdOffset + 2 > end) {
            return 1;
        }
        int ifd = (int) (start + ifdOffset);
        int count = u16(b, ifd, bigEndian);
        for (int i = 0; i < count; i++) {
            int entry = ifd + 2 + i * 12;
            if (entry + 12 > end) {
                return 1;
            }
            if (u16(b, entry, bigEndian) == 0x0112) {
                boolean oneShort = u16(b, entry + 2, bigEndian) == 3 && u32(b, entry + 4, bigEndian) == 1;
                int value = oneShort ? u16(b, entry + 8, bigEndian) : 1;
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    private static int u(byte value) {
        return value & 0xFF;
    }

    private static int u16(byte[] b, int at, boolean bigEndian) {
        return bigEndian ? (u(b[at]) << 8) | u(b[at + 1]) : (u(b[at + 1]) << 8) | u(b[at]);
    }

    private static long u32(byte[] b, int at, boolean bigEndian) {
        long hi = u16(b, bigEndian ? at : at + 2, bigEndian);
        long lo = u16(b, bigEndian ? at + 2 : at, bigEndian);
        return (hi << 16) | lo;
    }
}
