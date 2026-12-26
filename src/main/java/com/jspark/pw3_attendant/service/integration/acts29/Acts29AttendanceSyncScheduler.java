package com.jspark.pw3_attendant.service.integration.acts29;

import com.jspark.pw3_attendant.common.exception.ApiException;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29AttendanceSyncRequest;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29AttendanceSyncResponse;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 매주 일요일 21시(Asia/Seoul)에 그날 출석을 Acts29에 반영하고 결과를 알림으로 보낸다.
 */
@Slf4j
@Component
public class Acts29AttendanceSyncScheduler {

    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final Acts29AttendanceSyncService syncService;
    private final Acts29SyncNotifier notifier;
    private final boolean enabled;
    private final Clock clock;

    @Autowired
    public Acts29AttendanceSyncScheduler(
            Acts29AttendanceSyncService syncService,
            Acts29SyncNotifier notifier,
            @Value("${app.acts29.schedule.enabled:true}") boolean enabled
    ) {
        this(syncService, notifier, enabled, Clock.system(SEOUL));
    }

    Acts29AttendanceSyncScheduler(
            Acts29AttendanceSyncService syncService,
            Acts29SyncNotifier notifier,
            boolean enabled,
            Clock clock
    ) {
        this.syncService = syncService;
        this.notifier = notifier;
        this.enabled = enabled;
        this.clock = clock;
    }

    @Scheduled(cron = "${app.acts29.schedule.cron:0 0 21 * * SUN}", zone = "Asia/Seoul")
    public void runWeeklySync() {
        if (!enabled) {
            log.info("Scheduled Acts29 attendance sync is disabled.");
            return;
        }
        LocalDate date = LocalDate.now(clock.withZone(SEOUL));
        log.info("Scheduled Acts29 attendance sync started: date={}", date);
        try {
            Acts29AttendanceSyncResponse response = syncService.sync(
                    date,
                    new Acts29AttendanceSyncRequest(false, true, date, null)
            );
            log.info("Scheduled Acts29 attendance sync finished: date={}, result={}", date, response.result());
            notifier.notifySuccess(response);
        } catch (ApiException exception) {
            // ERROR 로그는 에러 모니터로도 전송되므로 중복 알림을 피하려고 WARN으로 남긴다.
            log.warn("Scheduled Acts29 attendance sync failed: date={}, code={}", date, exception.getCode());
            notifier.notifyFailure(date, exception.getCode(), exception.getMessage());
        } catch (RuntimeException exception) {
            log.warn("Scheduled Acts29 attendance sync failed unexpectedly: date={}", date, exception);
            notifier.notifyFailure(date, exception.getClass().getSimpleName(), exception.getMessage());
        }
    }
}
