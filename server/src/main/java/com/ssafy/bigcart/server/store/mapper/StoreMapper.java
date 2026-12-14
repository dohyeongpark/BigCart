package com.ssafy.bigcart.server.store.mapper;

import com.ssafy.bigcart.server.store.dto.StoreDto;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;

/** SQL 위치: src/main/resources/mapper/store/StoreMapper.xml */
@Mapper
public interface StoreMapper {

    /** 전체 매장을 id 순으로 조회한다. */
    List<StoreDto> selectAll();
}
