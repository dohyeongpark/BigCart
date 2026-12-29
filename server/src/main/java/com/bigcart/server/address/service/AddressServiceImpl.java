package com.bigcart.server.address.service;

import com.bigcart.server.address.dto.AddressDto;
import com.bigcart.server.address.dto.AddressRequestDto;
import com.bigcart.server.address.mapper.AddressMapper;
import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class AddressServiceImpl implements AddressService {

    private final AddressMapper mapper;

    public AddressServiceImpl(AddressMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AddressDto> getMyAddresses(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        return mapper.selectAll(user.id());
    }

    @Override
    public AddressDto add(AuthUser user, AddressRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        // 잠그지 않으면 동시에 온 추가 요청이 둘 다 개수 검사를 지나 10개를 넘을 수 있다.
        if (mapper.lockUser(user.id()) == null) {
            // 로그인 확인을 지난 뒤에 탈퇴한 회원. 탈퇴하면서 지운 배송지가 다시 생기지 않게 한다.
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        int count = mapper.count(user.id());
        if (count >= MAX_ADDRESSES) {
            throw new BusinessException(ErrorCode.ADDRESS_LIMIT_EXCEEDED);
        }
        mapper.insert(user.id(), request, count == 0);
        return mapper.selectOne(user.id(), mapper.selectLastInsertId());
    }

    @Override
    public AddressDto update(AuthUser user, long addressId, AddressRequestDto request) {
        user.requireRole(Role.CUSTOMER);
        if (mapper.update(user.id(), addressId, request) == 0) {
            throw notFound();
        }
        return mapper.selectOne(user.id(), addressId);
    }

    @Override
    public void delete(AuthUser user, long addressId) {
        user.requireRole(Role.CUSTOMER);
        mapper.lockUser(user.id());
        AddressDto address = mapper.selectOne(user.id(), addressId);
        if (address == null) {
            throw notFound();
        }
        mapper.delete(user.id(), addressId);
        if (address.isDefault()) {
            // 기본 배송지가 없어진 목록이라 추가한 순서대로 온다.
            mapper.selectAll(user.id()).stream().findFirst()
                    .ifPresent(oldest -> mapper.setDefault(user.id(), oldest.id()));
        }
    }

    @Override
    public void setDefault(AuthUser user, long addressId) {
        user.requireRole(Role.CUSTOMER);
        mapper.lockUser(user.id());
        if (mapper.selectOne(user.id(), addressId) == null) {
            throw notFound();
        }
        // uk_user_address_default 때문에 먼저 풀고 나서 지정한다.
        mapper.clearDefault(user.id());
        mapper.setDefault(user.id(), addressId);
    }

    /** 남의 배송지 id 가 있는지 드러내지 않게 FORBIDDEN 과 나누지 않는다. */
    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "배송지를 찾을 수 없어요.");
    }

    @Override
    public void deleteAllOnWithdrawal(long userId) {
        mapper.deleteAllByUser(userId);
    }
}
