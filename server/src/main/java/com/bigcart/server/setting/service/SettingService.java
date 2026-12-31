package com.bigcart.server.setting.service;

/** app_setting 키-값. 다른 기능은 매퍼 대신 이 인터페이스로 설정값을 읽는다. */
public interface SettingService {

    /** 키에 해당하는 값. 키가 없으면 null. */
    String findValue(String key);

    /** catalog_version 을 정한 뒤 수령 완료된 주문이 있으면 버전을 1 올린다. 올렸으면 1, 아니면 0. */
    int bumpCatalogVersionIfOrdersCompleted();
}
