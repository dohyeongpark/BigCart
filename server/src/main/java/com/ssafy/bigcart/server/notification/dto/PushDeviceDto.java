package com.ssafy.bigcart.server.notification.dto;

/** 푸시를 받을 회원과 그 폰의 FCM 토큰. */
public record PushDeviceDto(long userId, String fcmToken) {
}
