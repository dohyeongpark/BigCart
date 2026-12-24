package com.bigcart.server.store.service;

import com.bigcart.server.store.dto.StoreDto;
import com.bigcart.server.store.mapper.StoreMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StoreServiceImpl implements StoreService {

    private final StoreMapper storeMapper;

    public StoreServiceImpl(StoreMapper storeMapper) {
        this.storeMapper = storeMapper;
    }

    @Override
    public List<StoreDto> getStores() {
        return storeMapper.selectAll();
    }
}
