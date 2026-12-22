package com.ssafy.bigcart.server.membership.mapper;

import com.ssafy.bigcart.server.membership.dto.MembershipRowDto;
import com.ssafy.bigcart.server.membership.dto.ShopperDeviceDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 회원권 심사 쿼리. SQL 위치: src/main/resources/mapper/membership/MembershipMapper.xml
 * 제출할 때마다 행이 쌓이고, 가장 최근 행(id 가 가장 큰 행)이 현재 상태다.
 * 조회 결과의 status 는 승인 뒤 1년이 지났으면 EXPIRED 다(저장하지 않고 조회할 때 계산).
 */
@Mapper
public interface MembershipMapper {

    /** 같은 쇼퍼의 동시 제출을 막으려고 users 행을 잠근다. */
    void lockUser(@Param("userId") long userId);

    /** 쇼퍼의 가장 최근 심사 행. 제출한 적이 없으면 null. */
    MembershipRowDto selectLatestByUser(@Param("userId") long userId);

    /** 지금 주문을 맡을 수 있는 쇼퍼(최근 심사 행이 승인이고 만료 전)와 그 FCM 토큰. 토큰이 없는 쇼퍼는 뺀다. */
    List<ShopperDeviceDto> selectApprovedShopperDevices();

    void insert(@Param("userId") long userId, @Param("cardImageUrl") String cardImageUrl);

    /** 승인 대기 목록. 먼저 제출한 것부터. */
    List<MembershipRowDto> selectPending();

    MembershipRowDto selectById(@Param("id") long id);

    /** 승인. PENDING 일 때만 바뀐다. */
    int approve(@Param("id") long id, @Param("adminId") long adminId);

    /** 반려. PENDING 일 때만 바뀐다. */
    int reject(@Param("id") long id, @Param("adminId") long adminId, @Param("reason") String reason);
}
