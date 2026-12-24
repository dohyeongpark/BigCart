package com.bigcart.server.store.service;

import com.bigcart.server.store.dto.StoreDto;
import java.util.List;

public interface StoreService {

    List<StoreDto> getStores();
}
