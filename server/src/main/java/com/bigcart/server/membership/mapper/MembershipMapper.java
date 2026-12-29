package com.bigcart.server.membership.mapper;

import com.bigcart.server.membership.dto.MembershipRowDto;
import com.bigcart.server.notification.dto.PushDeviceDto;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 회원권 심사 쿼리. SQL 위치: src/main/resources/mapper/membership/MembershipMapper.xml
 * 제출할 때마다 행이 쌓인다. 쇼퍼의 지금 회원권은 가장 최근에 승인된 행이고, 지금 심사는 가장 최근 행(id 가 가장 큰 행)이다.
 * 조회 결과의 status 는 유효 기간이 지났으면 EXPIRED, 승인 취소의 효력일이 됐으면 REVOKED 다(저장하지 않고 조회할 때 계산).
 */
@Mapper
public interface MembershipMapper {

    /** 같은 쇼퍼의 제출·승인·취소가 겹치지 않게 users 행을 잠근다. */
    void lockUser(@Param("userId") long userId);

    /** 쇼퍼의 가장 최근 심사 행. 제출한 적이 없으면 null. */
    MembershipRowDto selectLatestByUser(@Param("userId") long userId);

    /** 쇼퍼의 가장 최근 승인 행(만료·취소됐어도 준다). 승인된 적이 없으면 null. */
    MembershipRowDto selectCurrentApprovalByUser(@Param("userId") long userId);

    /** 지금 주문을 맡을 수 있는 쇼퍼(가장 최근 승인 행이 유효)와 그 FCM 토큰. 토큰이 없는 쇼퍼는 뺀다. */
    List<PushDeviceDto> selectApprovedShopperDevices();

    void insert(@Param("userId") long userId, @Param("cardImageUrl") String cardImageUrl);

    /** 심사 대기 건수(전체). */
    int countPending();

    /** 승인 대기 목록. 먼저 제출한 것부터. */
    List<MembershipRowDto> selectPending(@Param("offset") int offset, @Param("limit") int limit);

    /** 심사 대기 행의 사진 저장 경로 전부. 사진 정리 작업이 남길 파일을 고를 때 쓴다. */
    List<String> selectPendingPhotoUrls();

    /** 지금 유효한 회원권(쇼퍼마다 가장 최근 승인 행, 탈퇴한 회원은 뺀다). 취소 예정인 것 먼저, 그다음 최근에 승인한 것부터. */
    List<MembershipRowDto> selectValidApprovals(@Param("offset") int offset, @Param("limit") int limit);

    MembershipRowDto selectById(@Param("id") long id);

    /** 승인. PENDING 일 때만 바뀐다. 유효 기간은 carryUntil(없으면 오늘)과 오늘 중 늦은 날부터 1년. */
    int approve(@Param("id") long id, @Param("adminId") long adminId, @Param("carryUntil") LocalDate carryUntil);

    /** 반려. PENDING 일 때만 바뀐다. */
    int reject(@Param("id") long id, @Param("adminId") long adminId, @Param("reason") String reason);

    /** 승인 취소. 아직 취소하지 않은 승인 행만 바뀐다. 효력일은 오늘 + graceDays + 1일. */
    int revoke(@Param("id") long id, @Param("adminId") long adminId, @Param("reason") String reason,
               @Param("graceDays") int graceDays);

    /** 승인 취소 되돌리기. 효력일 전인 승인 행만 바뀐다. */
    int undoRevoke(@Param("id") long id);

    /** 탈퇴하는 회원의 심사 대기 행을 반려로 닫는다. 닫은 건수를 돌려준다. */
    int closePendingByUser(@Param("userId") long userId, @Param("reason") String reason);
}
