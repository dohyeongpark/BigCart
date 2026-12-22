package com.ssafy.bigcart.server.splitroom.service;

import com.ssafy.bigcart.server.splitroom.mapper.SplitRoomMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 마감까지 안 찬 방과 쇼퍼가 없는 방을 매분 찾아 취소한다.
 * 방마다 트랜잭션을 따로 열려고 서비스와 나눴다. 같은 클래스 안에서 부르면 트랜잭션이 걸리지 않는다.
 */
@Component
public class SplitRoomAutoCancelScheduler {

    private static final Logger log = LoggerFactory.getLogger(SplitRoomAutoCancelScheduler.class);

    private final SplitRoomMapper mapper;
    private final SplitRoomService service;
    private final Clock clock;

    public SplitRoomAutoCancelScheduler(SplitRoomMapper mapper, SplitRoomService service, Clock clock) {
        this.mapper = mapper;
        this.service = service;
        this.clock = clock;
    }

    @Scheduled(cron = "0 * * * * *")
    public void cancelOverdueRooms() {
        for (long roomId : mapper.selectAutoCancelCandidates(LocalDateTime.now(clock))) {
            try {
                service.autoCancel(roomId);
            } catch (RuntimeException e) {
                log.error("소분 방 {} 을(를) 자동 취소하지 못했습니다. 다음 분에 다시 시도합니다", roomId, e);
            }
        }
    }
}
