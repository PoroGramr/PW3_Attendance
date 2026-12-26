package com.jspark.pw3_attendant.service.integration.acts29;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29AttendanceChange;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29AttendanceSyncResponse;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29LocalAttendanceUpdate;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29MatchIssue;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpEntity;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

class Acts29SyncNotifierTest {

    private static final LocalDate DATE = LocalDate.of(2026, 12, 27);
    private static final String URL = "https://discord.example/webhook";

    private final RestTemplate restTemplate = mock(RestTemplate.class);

    @Test
    @DisplayName("동기화 결과의 반영 학생, 지각 전환, 매칭 이슈를 Discord로 보낸다")
    void sendsSummary() throws Exception {
        String longName = "가".repeat(2000);
        Acts29AttendanceSyncResponse response = new Acts29AttendanceSyncResponse(DATE, 2026, null,
                "PARTIALLY_SYNCED", false, 192, 180, 166, 1, 26, 54, 80,
                List.of(new Acts29AttendanceChange(1L, "김유니스", "ATTEND", "N", "Y", "")),
                List.of(new Acts29MatchIssue(2L, "구교윤", LocalDate.of(2008, 1, 1), "이름과 생년월일이 일치하는 Acts29 학생이 없습니다."),
                        new Acts29MatchIssue(3L, longName, LocalDate.of(2008, 1, 1), "이름과 생년월일이 일치하는 Acts29 학생이 없습니다.")),
                1,
                List.of(new Acts29LocalAttendanceUpdate(4L, "권자영", "UNCHECKED", "LATE")));

        new Acts29SyncNotifier(restTemplate, URL).notifySuccess(response);

        ArgumentCaptor<HttpEntity> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(eq(URL), captor.capture(), eq(String.class));
        String json = new ObjectMapper().writeValueAsString(captor.getValue().getBody());
        assertThat(json).contains("⚠️ Acts29 출석 동기화 2026-12-27", "PARTIALLY_SYNCED", "54명 → 80명",
                "김유니스", "로컬 지각 전환 1명", "권자영", "일치하는 Acts29 학생이 없습니다. (2명)", "구교윤");
        assertThat(json.length()).isLessThan(6000);
    }

    @Test
    @DisplayName("실패 알림을 보낸다")
    void sendsFailure() throws Exception {
        new Acts29SyncNotifier(restTemplate, URL).notifyFailure(DATE, "ACTS29_LOGIN_FAILED", "로그인 실패");

        ArgumentCaptor<HttpEntity> captor = ArgumentCaptor.forClass(HttpEntity.class);
        verify(restTemplate).postForEntity(eq(URL), captor.capture(), eq(String.class));
        assertThat(new ObjectMapper().writeValueAsString(captor.getValue().getBody()))
                .contains("❌ Acts29 출석 동기화 실패", "ACTS29_LOGIN_FAILED", "로그인 실패");
    }

    @Test
    @DisplayName("웹훅이 없으면 보내지 않고, 전송 오류는 삼킨다")
    void skipsWithoutUrlAndSwallowsErrors() {
        new Acts29SyncNotifier(restTemplate, "").notifyFailure(DATE, "X", "Y");
        verifyNoInteractions(restTemplate);

        given(restTemplate.postForEntity(anyString(), any(), eq(String.class))).willThrow(new RestClientException("down"));
        new Acts29SyncNotifier(restTemplate, URL).notifyFailure(DATE, "X", "Y");
    }
}
