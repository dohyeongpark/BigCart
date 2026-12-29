package com.bigcart.server.cart.service;

import com.bigcart.server.cart.dto.CartItemDto;
import com.bigcart.server.cart.mapper.CartMapper;
import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.product.mapper.ProductMapper;
import com.bigcart.server.product.service.ProductServiceImpl;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CartServiceImpl implements CartService {

    private final CartMapper mapper;
    private final ProductMapper productMapper;

    public CartServiceImpl(CartMapper mapper, ProductMapper productMapper) {
        this.mapper = mapper;
        this.productMapper = productMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CartItemDto> getMyCart(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        return mapper.selectItems(user.id());
    }

    @Override
    public void setQuantity(AuthUser user, long productId, int quantity) {
        user.requireRole(Role.CUSTOMER);
        if (productMapper.selectById(productId, ProductServiceImpl.EXCLUDED_CATEGORIES) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없어요.");
        }
        mapper.upsert(user.id(), productId, quantity);
    }

    @Override
    public void remove(AuthUser user, long productId) {
        user.requireRole(Role.CUSTOMER);
        mapper.delete(user.id(), productId);
    }

    @Override
    public void deleteAllOnWithdrawal(long userId) {
        mapper.deleteAllByUser(userId);
    }
}
