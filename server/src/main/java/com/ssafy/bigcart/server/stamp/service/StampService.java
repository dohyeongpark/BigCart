package com.ssafy.bigcart.server.stamp.service;

import com.ssafy.bigcart.server.stamp.domain.StampGrade;

public interface StampService {

    /** 고객의 지금 등급. 견적·주문 수수료 할인에 쓴다. */
    StampGrade gradeOf(long customerId);

    /** 주문이 COMPLETED 가 되면 고객에게 Stamp 1개를 쌓는다. 호출한 쪽 트랜잭션 안에서 실행된다. */
    void earn(long customerId, long orderId);
}
