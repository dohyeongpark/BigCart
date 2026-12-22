package com.bigcart.core.util

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * 서버가 준 배송 날짜(yyyy-MM-dd)와 희망 시간(HH:mm)을 "희망 배송 · 12월 26일 (토) 오후 2:00" 으로 바꾼다.
 * 소분 주문처럼 시간이 없으면 "배송일 · 12월 26일 (토)". 날짜가 없거나 읽을 수 없으면 null(화면에 그리지 않는다).
 */
fun deliveryLabel(date: String?, time: String?): String? {
    val day = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    val dayText = "${day.monthValue}월 ${day.dayOfMonth}일 (${day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.KOREAN)})"
    val clock = time?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: return "배송일 · $dayText"
    val hour = (clock.hour % 12).let { if (it == 0) 12 else it }
    return "희망 배송 · $dayText ${if (clock.hour < 12) "오전" else "오후"} $hour:${clock.minute.toString().padStart(2, '0')}"
}
