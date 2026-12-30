package com.bigcart.server.review.domain;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 후기를 쓰고 고칠 수 있는 기한(2026-12-30 확정). 쓰기는 배달 완료일부터 writeDays 일, 고치기는 editDays 일이고 지우기는 기한이 없다.
 * 날짜는 한국 시간으로 센다. 완료한 날을 0일째로 보고 N일째 되는 날의 끝(자정 직전)까지 된다.
 * 예: 12월 1일 오후에 받았고 기한이 30일이면 12월 31일 23시 59분까지 되고 1월 1일 0시부터 안 된다.
 *
 * @param writeDays 쓰기 기한(일). bigcart.review.write-window-days
 * @param editDays  고치기 기한(일). bigcart.review.edit-window-days
 */
public record ReviewWindow(int writeDays, int editDays) {

    public ReviewWindow {
        if (writeDays < 0 || editDays < 0) {
            throw new IllegalArgumentException("후기 기한은 0일 이상이어야 합니다");
        }
    }

    /** 후기를 쓸 수 있는 마지막 날. */
    public LocalDate writableUntil(LocalDateTime completedAt) {
        return completedAt.toLocalDate().plusDays(writeDays);
    }

    /** 후기를 고칠 수 있는 마지막 날. */
    public LocalDate editableUntil(LocalDateTime completedAt) {
        return completedAt.toLocalDate().plusDays(editDays);
    }

    public boolean canWrite(LocalDateTime completedAt, LocalDateTime now) {
        return isOpen(writableUntil(completedAt), now);
    }

    public boolean canEdit(LocalDateTime completedAt, LocalDateTime now) {
        return isOpen(editableUntil(completedAt), now);
    }

    /** 마지막 날이 끝나기 전인지. now 는 한국 시각이다. */
    public static boolean isOpen(LocalDate lastDay, LocalDateTime now) {
        return !now.toLocalDate().isAfter(lastDay);
    }
}
