package com.bigcart.server.notification;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bigcart.server.notification.service.NotificationCleanupScheduler;
import com.bigcart.server.notification.service.NotificationService;
import org.junit.jupiter.api.Test;

/** 정리 작업이 묶음을 어떻게 되풀이하는지만 본다. 실제로 지워지는 것은 NotificationApiIntegrationTest 가 본다. */
class NotificationCleanupSchedulerTest {

    static final int BATCH = 1000;

    final NotificationService service = mock(NotificationService.class);
    final NotificationCleanupScheduler scheduler = new NotificationCleanupScheduler(service);

    @Test
    void 한_묶음을_다_채워_지우는_동안_되풀이하고_덜_지우면_끝낸다() {
        when(service.deleteExpired(BATCH)).thenReturn(BATCH, BATCH, 3);

        scheduler.cleanUp();

        verify(service, times(3)).deleteExpired(BATCH);
    }

    @Test
    void 지울_것이_없으면_한_번만_묻고_끝낸다() {
        when(service.deleteExpired(BATCH)).thenReturn(0);

        scheduler.cleanUp();

        verify(service, times(1)).deleteExpired(BATCH);
    }

    @Test
    void 지울_것이_끝없이_나와도_하루에_정한_묶음_수까지만_지운다() {
        when(service.deleteExpired(BATCH)).thenReturn(BATCH);

        scheduler.cleanUp();

        verify(service, times(1000)).deleteExpired(BATCH);
    }

    @Test
    void 지우다_실패해도_예외를_밖으로_던지지_않는다() {
        when(service.deleteExpired(BATCH)).thenReturn(BATCH).thenThrow(new IllegalStateException("DB 연결 끊김"));

        assertThatCode(scheduler::cleanUp).doesNotThrowAnyException();

        verify(service, times(2)).deleteExpired(BATCH);
    }
}
