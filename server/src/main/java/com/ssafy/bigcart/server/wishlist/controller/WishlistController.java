package com.ssafy.bigcart.server.wishlist.controller;

import com.ssafy.bigcart.server.global.auth.AuthUser;
import com.ssafy.bigcart.server.global.auth.LoginUser;
import com.ssafy.bigcart.server.product.dto.ProductListItemDto;
import com.ssafy.bigcart.server.wishlist.service.WishlistService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Wishlist", description = "찜 목록 (고객 본인)")
@RestController
@RequestMapping("/api/wishlist")
public class WishlistController {

    private final WishlistService wishlistService;

    public WishlistController(WishlistService wishlistService) {
        this.wishlistService = wishlistService;
    }

    @Operation(summary = "내 찜 목록", description = "최근에 찜한 상품부터. 찜한 상품이 없으면 빈 배열. 고객만, 다른 역할은 403")
    @GetMapping
    public List<ProductListItemDto> getMyWishlist(@LoginUser AuthUser user) {
        return wishlistService.getMyWishlist(user);
    }

    @Operation(summary = "찜하기",
            description = "이미 찜한 상품이면 바뀌는 것 없이 204(목록 순서도 그대로). 없는 상품이나 푸드코트 메뉴면 404 NOT_FOUND. 고객만, 다른 역할은 403")
    @PutMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@LoginUser AuthUser user, @PathVariable long productId) {
        wishlistService.add(user, productId);
    }

    @Operation(summary = "찜 해제", description = "찜하지 않았거나 없는 상품이어도 204. 고객만, 다른 역할은 403")
    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@LoginUser AuthUser user, @PathVariable long productId) {
        wishlistService.remove(user, productId);
    }
}
