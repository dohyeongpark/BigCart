package com.bigcart.server.address.mapper;

import com.bigcart.server.address.dto.AddressDto;
import com.bigcart.server.address.dto.AddressRequestDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** SQL 위치: src/main/resources/mapper/address/AddressMapper.xml */
@Mapper
public interface AddressMapper {

    /** 같은 회원의 추가·삭제·기본 지정이 겹치지 않게 회원 행을 잠근다. 없거나 탈퇴한 회원이면 null. */
    Long lockUser(@Param("userId") long userId);

    /** 기본 배송지가 먼저, 나머지는 추가한 순서. */
    List<AddressDto> selectAll(@Param("userId") long userId);

    /** 내 배송지가 아니면 null. */
    AddressDto selectOne(@Param("userId") long userId, @Param("id") long id);

    int count(@Param("userId") long userId);

    void insert(@Param("userId") long userId, @Param("address") AddressRequestDto address,
                @Param("isDefault") boolean isDefault);

    /** 같은 트랜잭션에서 방금 넣은 배송지 id. */
    long selectLastInsertId();

    int update(@Param("userId") long userId, @Param("id") long id, @Param("address") AddressRequestDto address);

    int delete(@Param("userId") long userId, @Param("id") long id);

    void clearDefault(@Param("userId") long userId);

    void setDefault(@Param("userId") long userId, @Param("id") long id);

    /** 이 회원의 배송지를 모두 지운다(탈퇴). */
    int deleteAllByUser(@Param("userId") long userId);
}
