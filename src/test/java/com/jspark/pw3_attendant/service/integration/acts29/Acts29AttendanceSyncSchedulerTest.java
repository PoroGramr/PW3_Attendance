package com.jspark.pw3_attendant.service.integration.acts29;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.jspark.pw3_attendant.common.exception.ApiException;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29AttendanceSyncRequest;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29AttendanceSyncResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

class Acts29AttendanceSyncSchedulerTest {

    // 2026-12-27 21:00 KST (일요일) = 12:00 UTC
    private static final Clock SUNDAY_9PM = Clock.fixed(Instant.parse("2026-12-27T12:00:00Z"), Acts29AttendanceSyncScheduler.SEOUL);
    private static final LocalDate DATE = LocalDate.of(2026, 12, 27);

    private final Acts29AttendanceSyncService syncService = mock(Acts29AttendanceSyncService.class);
    private final Acts29SyncNotifier notifier = mock(Acts29SyncNotifier.class);

    @Test
    @DisplayName("정기 동기화는 그날 날짜로 실제 반영하고 결과를 알린다")
    void syncsTodayAndNotifiesResult() {
        Acts29AttendanceSyncResponse response = response("SYNCED");
        given(syncService.sync(eq(DATE), any())).willReturn(response);

        new Acts29AttendanceSyncScheduler(syncService, notifier, true, SUNDAY_9PM).runWeeklySync();

        ArgumentCaptor<Acts29AttendanceSyncRequest> captor = ArgumentCaptor.forClass(Acts29AttendanceSyncRequest.class);
        verify(syncService).sync(eq(DATE), captor.capture());
        assertThat(captor.getValue().isDryRun()).isFalse();
        assertThat(captor.getValue().isPartialAllowed()).isTrue();
        assertThat(captor.getValue().confirmDate()).isEqualTo(DATE);
        assertThat(captor.getValue().className()).isNull();
        verify(notifier).notifySuccess(response);
    }

    @Test
    @DisplayName("동기화가 실패하면 실패 코드와 메시지를 알린다")
    void notifiesFailure() {
        given(syncService.sync(eq(DATE), any())).willThrow(
                new ApiException(HttpStatus.BAD_GATEWAY, "ACTS29_LOGIN_FAILED", "로그인 실패"));

        new Acts29AttendanceSyncScheduler(syncService, notifier, true, SUNDAY_9PM).runWeeklySync();

        verify(notifier).notifyFailure(DATE, "ACTS29_LOGIN_FAILED", "로그인 실패");
        verify(notifier, never()).notifySuccess(any());
    }

    @Test
    @DisplayName("예상하지 못한 예외도 알림으로 보낸다")
    void notifiesUnexpectedFailure() {
        given(syncService.sync(eq(DATE), any())).willThrow(new IllegalStateException("boom"));

        new Acts29AttendanceSyncScheduler(syncService, notifier, true, SUNDAY_9PM).runWeeklySync();

        verify(notifier).notifyFailure(DATE, "IllegalStateException", "boom");
    }

    @Test
    @DisplayName("비활성화하면 동기화와 알림을 하지 않는다")
    void skipsWhenDisabled() {
        new Acts29AttendanceSyncScheduler(syncService, notifier, false, SUNDAY_9PM).runWeeklySync();

        verifyNoInteractions(syncService, notifier);
    }

    static Acts29AttendanceSyncResponse response(String result) {
        return new Acts29AttendanceSyncResponse(DATE, 2026, null, result, false,
                10, 10, 10, 0, 0, 5, 5, List.of(), List.of(), 0, List.of());
    }
}
