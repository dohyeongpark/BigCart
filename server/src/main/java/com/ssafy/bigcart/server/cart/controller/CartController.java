package com.ssafy.bigcart.server.cart.controller;

import com.ssafy.bigcart.server.cart.dto.CartItemDto;
import com.ssafy.bigcart.server.cart.dto.CartQuantityRequestDto;
import com.ssafy.bigcart.server.cart.service.CartService;
import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Cart", description = "장바구니 (고객 본인)")
@RestController
@RequestMapping("/api/cart")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @Operation(summary = "내 장바구니",
            description = "먼저 담은 상품부터. 가격은 지금 상품 가격이고 합계는 주지 않는다(금액은 POST /api/orders/quote). "
                    + "담은 상품이 없으면 빈 배열. 고객만, 다른 역할은 403")
    @GetMapping
    public List<CartItemDto> getMyCart(@LoginUser AuthUser user) {
        return cartService.getMyCart(user);
    }

    @Operation(summary = "담기·수량 바꾸기",
            description = "quantity 는 더할 수량이 아니라 최종 수량(1~999)이고, 벗어나면 400 INVALID_INPUT. "
                    + "이미 담은 상품이면 수량만 바뀌고 목록 순서는 그대로다. 없는 상품이나 푸드코트 메뉴면 404 NOT_FOUND. 고객만, 다른 역할은 403")
    @PutMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setQuantity(@LoginUser AuthUser user, @PathVariable long productId,
                            @Valid @RequestBody CartQuantityRequestDto request) {
        cartService.setQuantity(user, productId, request.quantity());
    }

    @Operation(summary = "장바구니에서 빼기", description = "담지 않았거나 없는 상품이어도 204. 고객만, 다른 역할은 403")
    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@LoginUser AuthUser user, @PathVariable long productId) {
        cartService.remove(user, productId);
    }
}
