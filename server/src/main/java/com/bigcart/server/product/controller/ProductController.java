package com.bigcart.server.product.controller;

import com.bigcart.server.product.dto.PageResponseDto;
import com.bigcart.server.product.dto.ProductDetailDto;
import com.bigcart.server.product.dto.ProductListItemDto;
import com.bigcart.server.product.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Product", description = "상품 목록·상세 (인증 없음)")
@RestController
@RequestMapping("/api/products")
public class ProductController {

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @Operation(summary = "상품 목록",
            description = "두 매장 공통 상품. 누적 주문 수 내림차순(같으면 id 순)이라 첫 페이지가 \"지금 많이 담는 상품\"이다. "
                    + "푸드코트 메뉴는 빠진다.")
    @GetMapping
    public PageResponseDto<ProductListItemDto> getProducts(
            @Parameter(description = "선택한 매장. 상품이 두 매장 공통이라 목록에는 영향이 없다")
            @RequestParam(required = false) Long storeId,
            @Parameter(description = "앱 상위 탭(예: 채소·과일) 또는 하위 카테고리(예: 과일) 이름")
            @RequestParam(required = false) String category,
            @Parameter(description = "상품명·태그 검색어. 앞뒤 공백을 뗀 뒤 50자까지. 글자 그대로 찾는다(% 와 _ 도 보통 글자)")
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return productService.getProducts(category, keyword, page, size);
    }

    @Operation(summary = "상품 상세", description = "최신 후기 5개 포함. AI 요약(reviewSummary)은 후기 5건 이상일 때만 준다. "
                    + "저장된 요약이 없으면 null 을 주고 뒤에서 만들기 시작하므로, 다시 조회하면 채워진다. 없는 상품이면 404")
    @GetMapping("/{productId}")
    public ProductDetailDto getProduct(@PathVariable long productId) {
        return productService.getProduct(productId);
    }
}
