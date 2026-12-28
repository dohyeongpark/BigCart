package com.bigcart.server.setting;

/** app_setting 테이블의 키 이름 (값은 server 아래 db-seed/02_seed_base.sql 참고). */
public final class SettingKey {

    public static final String FEE_RATE = "fee_rate";
    public static final String DELIVERY_FEE = "delivery_fee";
    public static final String SURCHARGE_FEE = "surcharge_fee";
    public static final String SURCHARGE_ON = "surcharge_on";
    public static final String CATALOG_VERSION = "catalog_version";

    private SettingKey() {
    }
}
