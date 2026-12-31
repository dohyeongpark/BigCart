package com.bigcart.server.setting.service;

import com.bigcart.server.setting.mapper.AppSettingMapper;
import org.springframework.stereotype.Service;

@Service
public class SettingServiceImpl implements SettingService {

    private final AppSettingMapper mapper;

    public SettingServiceImpl(AppSettingMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public String findValue(String key) {
        return mapper.selectValue(key);
    }

    @Override
    public int bumpCatalogVersionIfOrdersCompleted() {
        return mapper.bumpCatalogVersionIfOrdersCompleted();
    }
}
