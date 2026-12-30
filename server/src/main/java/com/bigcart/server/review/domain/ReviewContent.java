package com.bigcart.server.review.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * 후기 본문을 저장하기 전에 정리하는 규칙. 글자 종류는 요청 DTO 의 @PlainMultilineText 가 먼저 거른다.
 * 여기서는 줄만 다룬다: 줄바꿈을 \n 하나로 맞추고, 빈 줄이 이어지면 하나만 남기고, 줄 수를 센다.
 * 앱 core 의 ReviewRule 이 같은 규칙으로 미리 정리해 보낸다.
 */
public final class ReviewContent {

    /** 본문 최대 글자 수(요청 DTO 의 @Size 와 같다). */
    public static final int MAX_LENGTH = 1000;
    /** 정리한 뒤의 최대 줄 수. 문단 사이의 빈 줄도 한 줄로 센다. */
    public static final int MAX_LINES = 20;

    private ReviewContent() {
    }

    /**
     * \r\n 을 \n 으로 바꾸고, 줄 끝의 공백을 지우고, 이어진 빈 줄은 하나만 남기고, 맨 앞과 맨 뒤의 빈 줄·공백을 지운다.
     * 빈 줄 수백 개로 화면을 밀어내는 글을 막으면서 문단 나눔은 남긴다.
     */
    public static String normalize(String raw) {
        List<String> lines = new ArrayList<>();
        boolean previousBlank = true;   // 맨 앞의 빈 줄은 버린다
        for (String line : raw.replace("\r\n", "\n").split("\n", -1)) {
            String trimmed = line.stripTrailing();
            boolean blank = trimmed.isBlank();
            if (blank && previousBlank) {
                continue;
            }
            lines.add(blank ? "" : trimmed);
            previousBlank = blank;
        }
        return String.join("\n", lines).strip();
    }

    /** 정리한 본문의 줄 수. */
    public static int lineCount(String normalized) {
        return (int) normalized.chars().filter(c -> c == '\n').count() + 1;
    }

    /** 정리한 본문이 줄 수 상한을 넘는지. */
    public static boolean exceedsLineLimit(String normalized) {
        return lineCount(normalized) > MAX_LINES;
    }
}
