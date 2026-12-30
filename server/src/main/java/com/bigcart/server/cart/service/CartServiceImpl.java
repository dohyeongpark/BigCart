package com.bigcart.server.cart.service;

import com.bigcart.server.cart.dto.CartItemDto;
import com.bigcart.server.cart.mapper.CartMapper;
import com.bigcart.server.global.auth.AuthUser;
import com.bigcart.server.global.auth.Role;
import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.member.service.MemberService;
import com.bigcart.server.product.mapper.ProductMapper;
import com.bigcart.server.product.service.ProductServiceImpl;
import java.util.Collection;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class CartServiceImpl implements CartService {

    private final CartMapper mapper;
    private final ProductMapper productMapper;
    private final MemberService memberService;

    public CartServiceImpl(CartMapper mapper, ProductMapper productMapper, MemberService memberService) {
        this.mapper = mapper;
        this.productMapper = productMapper;
        this.memberService = memberService;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CartItemDto> getMyCart(AuthUser user) {
        user.requireRole(Role.CUSTOMER);
        return mapper.selectItems(user.id());
    }

    /**
     * 잠그는 순서는 상품 → 회원 → 장바구니 행이다. 주문 저장(OrderPlacer.place)·배달 완료와 같은 순서다.
     * 먼저 잠그지 않으면 새 행의 외래 키 확인이 회원 → 상품 순서로 잠가서, 그 상품이 든 주문의 배달 완료와 겹칠 때 서로 기다린다.
     */
    @Override
    public void setQuantity(AuthUser user, long productId, int quantity) {
        user.requireRole(Role.CUSTOMER);
        if (productMapper.lockVisibleForShare(productId, ProductServiceImpl.EXCLUDED_CATEGORIES) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없어요.");
        }
        // 로그인 확인을 지난 뒤에 탈퇴한 회원이면 여기서 막는다. 탈퇴하면서 비운 장바구니에 행이 다시 생기지 않게 한다.
        memberService.requireNotWithdrawn(user.id());
        // 가짓수는 회원끼리 잠그지 않고 센다. 같은 회원이 새 상품 여럿을 같은 순간에 보내면 그 수만큼은 넘을 수 있고,
        // 넘은 장바구니는 견적·주문에서 ORDER_ITEM_LIMIT_EXCEEDED 로 막힌다.
        if (!mapper.exists(user.id(), productId) && mapper.count(user.id()) >= MAX_KINDS) {
            throw new BusinessException(ErrorCode.CART_FULL,
                    "장바구니에는 상품을 " + MAX_KINDS + "가지까지 담을 수 있어요.");
        }
        mapper.upsert(user.id(), productId, quantity);
    }

    @Override
    public void remove(AuthUser user, long productId) {
        user.requireRole(Role.CUSTOMER);
        mapper.delete(user.id(), productId);
    }

    @Override
    public void removeOrdered(long userId, Collection<Long> productIds) {
        if (!productIds.isEmpty()) {
            mapper.deleteByProducts(userId, productIds);
        }
    }

    @Override
    public void deleteAllOnWithdrawal(long userId) {
        mapper.deleteAllByUser(userId);
    }
}
