package com.ssafy.bigcart.server.store.service;

import com.ssafy.bigcart.server.store.dto.StoreDto;
import java.util.List;

public interface StoreService {

    List<StoreDto> getStores();
}
