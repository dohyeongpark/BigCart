package com.bigcart.server.wishlist.service;

import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.member.service.MemberService;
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
    private final MemberService memberService;

    public WishlistServiceImpl(WishlistMapper mapper, ProductMapper productMapper, MemberService memberService) {
        this.mapper = mapper;
        this.productMapper = productMapper;
        this.memberService = memberService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductListItemDto> getMyWishlist(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        return mapper.selectProducts(user.id(), ProductServiceImpl.EXCLUDED_CATEGORIES).stream()
                .map(ProductListItemDto::from).toList();
    }

    /** 잠그는 순서는 장바구니 담기(CartServiceImpl.setQuantity)와 같은 상품 → 회원 → 찜 행이다. 이유도 같다. */
    @Override
    public void add(AuthUser user, long productId) {
        user.requireRole(Role.CUSTOMER);
        if (productMapper.lockVisibleForShare(productId, ProductServiceImpl.EXCLUDED_CATEGORIES) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없어요.");
        }
        // 로그인 확인을 지난 뒤에 탈퇴한 회원이면 여기서 막는다. 탈퇴하면서 비운 찜 목록에 행이 다시 생기지 않게 한다.
        memberService.requireNotWithdrawn(user.id());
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
