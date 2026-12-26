package com.jspark.pw3_attendant.service.integration.acts29;

import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29AttendanceChange;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29AttendanceSyncResponse;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29LocalAttendanceUpdate;
import com.jspark.pw3_attendant.service.integration.acts29.dto.Acts29MatchIssue;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

/**
 * Acts29 정기 동기화 결과를 Discord 웹훅으로 보낸다.
 */
@Slf4j
@Component
public class Acts29SyncNotifier {

    private static final int FIELD_LIMIT = 600; // Discord embed 전체 6000자 제한을 넘지 않도록 필드별로 자른다.
    private static final int COLOR_SUCCESS = 5763719;
    private static final int COLOR_WARNING = 16705372;
    private static final int COLOR_FAILURE = 15548997;

    private final RestTemplate restTemplate;
    private final String webhookUrl;

    public Acts29SyncNotifier(
            RestTemplate restTemplate,
            @Value("${app.acts29.notify-webhook-url:}") String webhookUrl
    ) {
        this.restTemplate = restTemplate;
        this.webhookUrl = webhookUrl;
    }

    public void notifySuccess(Acts29AttendanceSyncResponse response) {
        boolean partial = "PARTIALLY_SYNCED".equals(response.result()) || !response.matchIssues().isEmpty();
        List<Map<String, Object>> fields = new ArrayList<>();
        fields.add(field("결과", response.result(), true));
        fields.add(field("Acts29 출석", response.remotePresentBefore() + "명 → " + response.remotePresentAfter() + "명", true));
        fields.add(field("매칭", response.matchedCount() + " / 로컬 " + response.localStudentCount() + "명", true));
        fields.add(field(
                "Acts29 출석 반영 " + response.changedCount() + "명",
                names(response.changes().stream().map(Acts29AttendanceChange::studentName).toList()),
                false
        ));
        fields.add(field(
                "로컬 지각 전환 " + response.localLateUpdatedCount() + "명",
                names(response.localLateUpdates().stream().map(Acts29LocalAttendanceUpdate::studentName).toList()),
                false
        ));
        if (!response.matchIssues().isEmpty()) {
            Map<String, List<String>> byReason = response.matchIssues().stream()
                    .collect(Collectors.groupingBy(
                            Acts29MatchIssue::reason,
                            LinkedHashMap::new,
                            Collectors.mapping(Acts29MatchIssue::studentName, Collectors.toList())
                    ));
            byReason.forEach((reason, students) -> fields.add(field(
                    "⚠️ " + reason + " (" + students.size() + "명)", names(students), false)));
        }
        send(embed(
                (partial ? "⚠️" : "✅") + " Acts29 출석 동기화 " + response.date(),
                partial ? COLOR_WARNING : COLOR_SUCCESS,
                fields
        ));
    }

    public void notifyFailure(LocalDate date, String code, String message) {
        send(embed(
                "❌ Acts29 출석 동기화 실패 " + date,
                COLOR_FAILURE,
                List.of(
                        field("코드", code == null ? "-" : code, true),
                        field("메시지", message == null ? "-" : message, false)
                )
        ));
    }

    private Map<String, Object> embed(String title, int color, List<Map<String, Object>> fields) {
        return Map.of(
                "username", "Acts29 출석 동기화",
                "embeds", List.of(Map.of(
                        "title", title,
                        "color", color,
                        "fields", fields
                ))
        );
    }

    private void send(Map<String, Object> payload) {
        if (!StringUtils.hasText(webhookUrl)) {
            log.warn("Acts29 sync notification skipped: webhook URL is not configured.");
            return;
        }
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            restTemplate.postForEntity(webhookUrl, new HttpEntity<>(payload, headers), String.class);
        } catch (RuntimeException exception) {
            log.warn("Acts29 sync notification failed: {}", exception.getMessage());
        }
    }

    private static Map<String, Object> field(String name, String value, boolean inline) {
        return Map.of("name", name, "value", truncate(value), "inline", inline);
    }

    private static String names(List<String> names) {
        return names.isEmpty() ? "-" : String.join(", ", names);
    }

    private static String truncate(String text) {
        if (!StringUtils.hasText(text)) {
            return "-";
        }
        return text.length() > FIELD_LIMIT ? text.substring(0, FIELD_LIMIT - 3) + "..." : text;
    }
}
