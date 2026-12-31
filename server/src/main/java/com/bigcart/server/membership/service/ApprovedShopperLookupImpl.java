package com.bigcart.server.membership.service;

import com.bigcart.server.membership.mapper.MembershipMapper;
import com.bigcart.server.notification.dto.PushDeviceDto;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ApprovedShopperLookupImpl implements ApprovedShopperLookup {

    private final MembershipMapper mapper;

    public ApprovedShopperLookupImpl(MembershipMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public List<PushDeviceDto> approvedShopperDevices() {
        return mapper.selectApprovedShopperDevices();
    }
}
