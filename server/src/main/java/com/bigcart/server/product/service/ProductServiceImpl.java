package com.bigcart.server.product.service;

import com.bigcart.server.global.error.BusinessException;
import com.bigcart.server.global.error.ErrorCode;
import com.bigcart.server.product.domain.ProductPageRule;
import com.bigcart.server.product.domain.ProductSearchRule;
import com.bigcart.server.product.domain.ProductVisibility;
import com.bigcart.server.product.dto.PageResponseDto;
import com.bigcart.server.product.dto.ProductDetailDto;
import com.bigcart.server.product.dto.ProductDto;
import com.bigcart.server.product.dto.ProductListItemDto;
import com.bigcart.server.product.dto.ProductReviewDto;
import com.bigcart.server.product.dto.ProductReviewRowDto;
import com.bigcart.server.product.mapper.ProductMapper;
import com.bigcart.server.review.service.ReviewSummaryService;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductServiceImpl implements ProductService {

    /**
     * 앱 상위 탭 9개 → DB 하위 카테고리(product.category).
     * 앱 core 의 designsystem Catalog.kt, docs "BigCart DB 설계.md" product 절 표와 같아야 한다.
     */
    static final Map<String, List<String>> CATEGORY_TABS = Map.of(
            "채소·과일", List.of("채소", "과일"),
            "정육·수산", List.of("정육", "가공육", "수산", "계란"),
            "유제품", List.of("유제품"),
            "베이커리", List.of("베이커리", "시리얼"),
            "간편식", List.of("간편식", "통조림", "두부·반찬", "면·곡물"),
            "간식", List.of("과자·스낵", "견과류", "건과일", "디저트", "건강식품"),
            "음료", List.of("생수·음료", "커피·차"),
            "양념·오일", List.of("소스·조미료", "오일"),
            "생활용품", List.of("생활용품"));

    /** 상품 상세에 붙이는 최신 후기 수. 전체 후기는 후기 목록 API(F11)로 받는다. */
    static final int DETAIL_REVIEW_LIMIT = 5;

    private final ProductMapper productMapper;
    private final ReviewSummaryService reviewSummaryService;

    public ProductServiceImpl(ProductMapper productMapper, ReviewSummaryService reviewSummaryService) {
        this.productMapper = productMapper;
        this.reviewSummaryService = reviewSummaryService;
    }

    @Override
    public PageResponseDto<ProductListItemDto> getProducts(String category, String keyword, int page, int size) {
        ProductPageRule.validate(page, size);
        List<String> categories = resolveCategories(category);
        String likeKeyword = toLikeKeyword(keyword);

        long total = productMapper.count(categories, ProductVisibility.EXCLUDED_CATEGORIES, likeKeyword);
        List<ProductListItemDto> content = productMapper
                .selectPage(categories, ProductVisibility.EXCLUDED_CATEGORIES, likeKeyword, (long) page * size, size).stream()
                .map(ProductListItemDto::from)
                .toList();
        return PageResponseDto.of(content, page, size, total);
    }

    @Override
    public ProductDetailDto getProduct(long productId) {
        ProductDto p = productMapper.selectById(productId, ProductVisibility.EXCLUDED_CATEGORIES);
        if (p == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없어요.");
        }
        List<ProductReviewDto> reviews = productMapper.selectRecentReviews(productId, DETAIL_REVIEW_LIMIT).stream()
                .map(ProductReviewRowDto::toDto)
                .toList();
        Double rating = p.getReviewCount() == 0 || p.getRatingAvg() == null ? null : p.getRatingAvg().doubleValue();

        return new ProductDetailDto(
                p.getId(),
                p.getName(),
                p.getCategory(),
                p.getPrice(),
                p.getImage(),
                p.getUnitDesc(),
                productMapper.selectDescription(productId),
                productMapper.selectNotices(productId),
                rating,
                p.getReviewCount(),
                p.getTotalOrderCount(),
                null,
                unitPriceLabel(p.getUnitPrice(), p.getUnitBasis()),
                reviewSummaryService.getSummary(productId),
                reviews);
    }

    @Override
    public void requireVisible(long productId) {
        if (productMapper.selectById(productId, ProductVisibility.EXCLUDED_CATEGORIES) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없어요.");
        }
    }

    @Override
    @Transactional
    public void lockVisibleForShare(long productId) {
        if (productMapper.lockVisibleForShare(productId, ProductVisibility.EXCLUDED_CATEGORIES) == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "상품을 찾을 수 없어요.");
        }
    }

    @Override
    public List<ProductDto> listVisibleProducts() {
        return productMapper.selectAllExcludingCategories(ProductVisibility.EXCLUDED_CATEGORIES);
    }

    /**
     * 상위 탭이면 묶인 하위 카테고리 전체, 아니면 하위 카테고리 이름 하나. 비어 있으면 null(전체).
     * 컬럼 길이보다 긴 이름은 INVALID_INPUT.
     */
    static List<String> resolveCategories(String category) {
        String name = ProductSearchRule.normalize(category);
        if (name == null) {
            return null;
        }
        if (ProductSearchRule.isLongerThan(name, ProductSearchRule.MAX_CATEGORY_LENGTH)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "category 는 " + ProductSearchRule.MAX_CATEGORY_LENGTH + "자까지 보낼 수 있어요.");
        }
        return CATEGORY_TABS.getOrDefault(name, List.of(name));
    }

    /**
     * 매퍼의 LIKE 조건에 넣을 검색어. 앞뒤 공백을 떼고 LIKE 특수 문자를 글자 그대로 찾게 바꾼다. 비어 있으면 null(전체).
     * 다듬은 검색어가 한도보다 길면 INVALID_INPUT.
     */
    static String toLikeKeyword(String keyword) {
        String trimmed = ProductSearchRule.normalize(keyword);
        if (ProductSearchRule.isLongerThan(trimmed, ProductSearchRule.MAX_KEYWORD_LENGTH)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT,
                    "검색어는 " + ProductSearchRule.MAX_KEYWORD_LENGTH + "자까지 입력할 수 있어요.");
        }
        return ProductSearchRule.escapeLike(trimmed);
    }

    /** "100g당 1,139원", 기준이 "개"면 "개당 749원". 단위 가격을 모르면 null. */
    static String unitPriceLabel(Integer unitPrice, String unitBasis) {
        if (unitPrice == null || unitBasis == null || unitBasis.isBlank()) {
            return null;
        }
        return unitBasis + "당 " + NumberFormat.getNumberInstance(Locale.KOREA).format(unitPrice) + "원";
    }
}
