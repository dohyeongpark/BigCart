package com.ssafy.bigcart.server.setting.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** SQL 위치: src/main/resources/mapper/setting/AppSettingMapper.xml. 키 이름은 SettingKey 참고. */
@Mapper
public interface AppSettingMapper {

    /** 키에 해당하는 setting_value. 키가 없으면 null. */
    String selectValue(@Param("key") String key);

    /** catalog_version 을 정한 뒤 수령 완료된 주문이 있으면 버전을 1 올린다. 올렸으면 1, 아니면 0. */
    int bumpCatalogVersionIfOrdersCompleted();
}
