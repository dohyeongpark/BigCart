package com.bigcart.server.wishlist.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.product.dto.ProductListItemDto;
import com.bigcart.server.product.mapper.ProductMapper;
import com.bigcart.server.product.service.ProductServiceImpl;
import com.bigcart.server.wishlist.mapper.WishlistMapper;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class WishlistServiceImpl implements WishlistService {

    private final WishlistMapper mapper;
    private final ProductMapper productMapper;

    public WishlistServiceImpl(WishlistMapper mapper, ProductMapper productMapper) {
        this.mapper = mapper;
        this.productMapper = productMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductListItemDto> getMyWishlist(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        return mapper.selectProducts(user.id()).stream().map(ProductListItemDto::from).toList();
    }

    @Override
    public void add(AuthUser user, long productId) {
        user.requireRole(Role.CUSTOMER);
        if (productMapper.selectById(productId, ProductServiceImpl.EXCLUDED_CATEGORIES) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없어요.");
        }
        mapper.insert(user.id(), productId);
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
