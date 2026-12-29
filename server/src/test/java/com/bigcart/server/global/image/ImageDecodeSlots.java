package com.bigcart.server.global.image;

import java.util.concurrent.TimeUnit;

/**
 * 테스트가 {@link ImageReencoder} 의 "사진을 여는 자리"를 모두 차지해, 그다음 올리기가 자리를 기다리게 만든다.
 * 사진을 여는 동안 DB 행을 잠그지 않는지, 자리가 없을 때의 응답이 무엇인지 볼 때 쓴다.
 *
 * <pre>
 * try (ImageDecodeSlots.Held held = ImageDecodeSlots.occupyAll()) {
 *     // 여기서 올린 사진은 자리를 기다린다
 * }
 * </pre>
 */
public final class ImageDecodeSlots {

    private ImageDecodeSlots() {
    }

    /** 자리를 모두 차지한다. 닫으면 돌려준다. */
    public static Held occupyAll() {
        try {
            if (!ImageReencoder.SLOTS.tryAcquire(ImageReencoder.MAX_CONCURRENT_DECODES, 10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("사진을 여는 자리를 10초 안에 차지하지 못했습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        return () -> ImageReencoder.SLOTS.release(ImageReencoder.MAX_CONCURRENT_DECODES);
    }

    /** 자리를 기다리는 요청이 있는지. */
    public static boolean hasWaiting() {
        return ImageReencoder.SLOTS.hasQueuedThreads();
    }

    public interface Held extends AutoCloseable {
        @Override
        void close();
    }
}
