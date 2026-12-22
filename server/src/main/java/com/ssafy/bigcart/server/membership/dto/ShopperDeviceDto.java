package com.ssafy.bigcart.server.membership.dto;

/** 푸시를 받을 쇼퍼와 그 폰의 FCM 토큰. */
public record ShopperDeviceDto(long userId, String fcmToken) {
}
