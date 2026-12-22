package com.ssafy.bigcart.server.stamp.service;

import com.ssafy.bigcart.server.global.error.BusinessException;
import com.ssafy.bigcart.server.global.error.ErrorCode;
import com.ssafy.bigcart.server.stamp.domain.StampGrade;
import com.ssafy.bigcart.server.stamp.mapper.StampMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class StampServiceImpl implements StampService {

    private final StampMapper mapper;

    public StampServiceImpl(StampMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public StampGrade gradeOf(long customerId) {
        Integer count = mapper.selectStampCount(customerId);
        if (count == null) {
            // 토큰은 유효하지만 계정이 없어진 경우
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return StampGrade.of(count);
    }

    @Override
    public void earn(long customerId, long orderId) {
        // 기록과 누적 수를 같은 트랜잭션에서 함께 바꾼다. 수는 UPDATE 한 줄로 올려 동시 완료에도 빠지지 않는다.
        // 수를 먼저 올린다. 기록을 먼저 넣으면 외래 키가 고객 행에 공유 잠금을 걸어, 같은 고객의 동시 완료가 교착된다.
        mapper.incrementStampCount(customerId);
        mapper.insertHistory(customerId, orderId);
    }
}
