package com.ssafy.bigcart.server.shopper.dto;

import com.ssafy.bigcart.server.shopper.domain.SettlementPeriod;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 쇼퍼 배달비 정산. 앱 core/network/dto/ShopperDto.kt 의 ShopperSettlementDto 와 같은 모양이다.
 *
 * @param startDate     기간의 첫날
 * @param endDate       기간의 마지막 날(이 날까지 포함)
 * @param deliveryCount 기간 안에 완료한 배달 수. 소분 구매는 배송지 한 곳이 한 건이다.
 * @param totalAmount   기간의 정산 합계
 * @param deliveries    DAY 일 때 배달별 내역. 최근에 완료한 배달부터. 다른 기간은 빈 목록
 * @param groups        WEEK 은 날짜별, MONTH 는 주별 내역. 최근부터, 배달이 있는 것만. DAY 는 빈 목록
 */
public record ShopperSettlementDto(
        SettlementPeriod period,
        LocalDate startDate,
        LocalDate endDate,
        int deliveryCount,
        int totalAmount,
        List<Delivery> deliveries,
        List<Group> groups) {

    public record Delivery(long orderId, String storeName, LocalDateTime completedAt, int amount) {
    }

    /** 하루(startDate 와 endDate 가 같다) 또는 한 주의 합계. 달의 첫 주와 마지막 주는 그 달의 날짜로 자른다. */
    public record Group(LocalDate startDate, LocalDate endDate, int deliveryCount, int amount) {
    }
}
