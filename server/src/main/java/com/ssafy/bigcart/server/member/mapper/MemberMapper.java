package com.ssafy.bigcart.server.member.mapper;

import com.ssafy.bigcart.server.member.dto.MemberDto;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface MemberMapper {

    MemberDto findByEmail(@Param("email") String email);

    MemberDto findById(@Param("id") long id);

    boolean existsByEmail(@Param("email") String email);

    /** 가입. 생성된 id 는 member.id 에 채워진다. */
    void insert(MemberDto member);

    /** 쇼퍼의 가장 최근 회원권 심사 상태(PENDING/APPROVED/REJECTED). 제출한 적이 없으면 null. */
    String findLatestMembershipStatus(@Param("userId") long userId);

    void updateFcmToken(@Param("userId") long userId, @Param("fcmToken") String fcmToken);
}
