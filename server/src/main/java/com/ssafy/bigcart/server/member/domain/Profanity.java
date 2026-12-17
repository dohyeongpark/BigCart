package com.ssafy.bigcart.server.member.domain;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 닉네임에 비속어가 들어 있는지 본다. 단어는 resources/nickname 의 banned-words.txt 와 allowed-words.txt 에서 고친다.
 * 대소문자를 맞추고 숫자·기호를 뺀 뒤, 허용 단어를 지우고 금지 단어를 찾는다.
 */
final class Profanity {

    private static final Pattern ALLOWED = anyOf("/nickname/allowed-words.txt", word -> word);
    private static final Pattern BANNED = anyOf("/nickname/banned-words.txt", Profanity::bannedRegex);

    private Profanity() {
    }

    static boolean isIn(String text) {
        String letters = normalize(text).replaceAll("[^\\p{L}\\s]", "");
        return BANNED.matcher(ALLOWED.matcher(letters).replaceAll(" ")).find();
    }

    /**
     * 붙여 쓴 단어는 어디에 있든 찾고, 공백으로 띄운 단어("시 발")는 말이 시작되는 자리에서만 찾는다.
     * "다시 발견"처럼 앞말 끝과 뒷말 처음이 우연히 이어지는 경우를 거르기 위해서다.
     */
    private static String bannedRegex(String word) {
        return word + "|(?<!\\S)" + String.join("\\s*", word.split(""));
    }

    private static Pattern anyOf(String resource, UnaryOperator<String> toRegex) {
        return Pattern.compile(readWords(resource).stream().map(toRegex).collect(Collectors.joining("|")));
    }

    private static List<String> readWords(String resource) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(Profanity.class.getResourceAsStream(resource), StandardCharsets.UTF_8))) {
            return reader.lines().map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .map(Profanity::normalize)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 자모가 나뉘어 들어온 한글을 합치고 영문을 소문자로 바꾼다. */
    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }
}
