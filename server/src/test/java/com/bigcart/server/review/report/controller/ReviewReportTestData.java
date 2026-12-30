package com.bigcart.server.review.report.controller;

import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;

/** 후기 신고 통합 테스트가 함께 쓰는 데이터 만들기. 시드 후기와 섞이지 않게 회원과 후기를 새로 만든다. */
final class ReviewReportTestData {

    /** 시드 후기가 없는 상품을 골라 쓴다. 다른 테스트가 평점을 확인하는 상품(2, 115, 124)을 건드리지 않는다. */
    static long productWithoutReviews(JdbcTemplate jdbc) {
        return jdbc.queryForObject("""
                SELECT MIN(p.id) FROM product p
                 WHERE p.category NOT IN ('푸드코트')
                   AND NOT EXISTS (SELECT 1 FROM review r WHERE r.product_id = p.id)
                   AND NOT EXISTS (SELECT 1 FROM review_removal x WHERE x.product_id = p.id)
                """, Long.class);
    }

    static long insertUser(JdbcTemplate jdbc, String role, String name) {
        return new SimpleJdbcInsert(jdbc).withTableName("users")
                .usingColumns("email", "password_hash", "name", "phone", "role")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("email", role.toLowerCase() + "-" + System.nanoTime() + "@bigcart.test",
                        "password_hash", "x", "name", name, "phone", "010-0000-9999", "role", role))
                .longValue();
    }

    /** 주문 없이 후기 행만 넣는다(is_seed). 상품 평점은 서버 동작처럼 다시 계산해 둔다. */
    static long insertReview(JdbcTemplate jdbc, long userId, long productId, int rating, String content) {
        long reviewId = new SimpleJdbcInsert(jdbc).withTableName("review")
                .usingColumns("user_id", "product_id", "rating", "content", "is_seed")
                .usingGeneratedKeyColumns("id")
                .executeAndReturnKey(Map.of("user_id", userId, "product_id", productId, "rating", rating,
                        "content", content, "is_seed", true))
                .longValue();
        jdbc.update("""
                UPDATE product p
                  JOIN (SELECT COUNT(*) AS cnt, COALESCE(ROUND(AVG(rating), 1), 0) AS avg_rating
                          FROM review WHERE product_id = ?) r
                   SET p.review_count = r.cnt, p.rating_avg = r.avg_rating
                 WHERE p.id = ?
                """, productId, productId);
        return reviewId;
    }

    private ReviewReportTestData() {
    }
}
