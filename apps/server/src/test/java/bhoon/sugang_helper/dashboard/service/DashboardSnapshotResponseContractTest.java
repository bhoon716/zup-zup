package bhoon.sugang_helper.dashboard.service;

import static org.assertj.core.api.Assertions.assertThat;

import bhoon.sugang_helper.campus.api.AnnouncementPreview;
import bhoon.sugang_helper.campus.api.ScheduleSummary;
import bhoon.sugang_helper.dashboard.dto.response.DashboardNotificationResult;
import bhoon.sugang_helper.dashboard.dto.response.DashboardPrimaryTimetableResult;
import bhoon.sugang_helper.dashboard.dto.response.DashboardSection;
import bhoon.sugang_helper.dashboard.dto.response.DashboardSnapshotResponse;
import bhoon.sugang_helper.dashboard.dto.response.DashboardUserResult;
import bhoon.sugang_helper.identity.api.users.UserDashboardProfile;
import bhoon.sugang_helper.planning.api.TimetableCourseScheduleSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCourseSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCustomScheduleSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCustomScheduleTimeSnapshot;
import bhoon.sugang_helper.seatalert.api.NotificationChannel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DashboardSnapshotResponseContractTest {

    private static final String ANNOUNCEMENTS_FIELD = "announcements";

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @Test
    @DisplayName("소유 모듈의 계약을 조합해도 대시보드 JSON 필드를 보존한다")
    void preservesDashboardJsonFieldsAcrossOwnerContracts() {

        DashboardNotificationResult notification = new DashboardNotificationResult(
                1L, "CS101", "공석 발생", "알림", NotificationChannel.EMAIL, LocalDateTime.of(2026, 9, 29, 10, 0));
        DashboardPrimaryTimetableResult primaryTimetable = new DashboardPrimaryTimetableResult(
                10L,
                "대표 시간표",
                true,
                List.of(new TimetableCourseSnapshot(
                        "CS101", "자료구조", "홍길동", "월 1-A", "3", "전공", "공대",
                        List.of(new TimetableCourseScheduleSnapshot("MONDAY", "09:00", "10:00")))),
                List.of(new TimetableCustomScheduleSnapshot(
                        20L, "동아리", "김교수",
                        List.of(new TimetableCustomScheduleTimeSnapshot(
                                30L, "TUESDAY", LocalTime.of(18, 0), LocalTime.of(19, 0), "공대")))),
                "3");
        ScheduleSummary upcomingSchedule = new ScheduleSummary(
                40L, "수강 신청", LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 2),
                LocalTime.of(9, 0), LocalTime.of(18, 0), "D-2");
        AnnouncementPreview announcementPreview = new AnnouncementPreview(
                50L, "공지", "미리보기", true, LocalDateTime.of(2026, 9, 29, 9, 0));
        DashboardUserResult user = DashboardUserResult.from(new UserDashboardProfile(
                7L, "user@example.com", "사용자", "USER", "user@example.com", true, false, true, null, false));
        DashboardSnapshotResponse response = DashboardSnapshotResponse.forSignedInUser(
                user, List.of(notification), primaryTimetable, List.of(upcomingSchedule), List.of(announcementPreview), List.of());


        JsonNode json = objectMapper.valueToTree(response);


        assertThat(json.path("notifications").get(0).has("sentAt")).isTrue();
        assertThat(json.path("notifications").get(0).has("courseKey")).isTrue();
        assertThat(json.path("primaryTimetable").has("isPrimary")).isTrue();
        JsonNode course = json.path("primaryTimetable").path("courses").get(0);
        assertThat(course.has("courseKey")).isTrue();
        assertThat(course.path("schedules").get(0).path("dayOfWeek").asText()).isEqualTo("MONDAY");
        JsonNode customTime = json.path("primaryTimetable").path("customSchedules").get(0)
                .path("schedules").get(0);
        assertThat(customTime.has("startTime")).isTrue();
        assertThat(customTime.has("endTime")).isTrue();
        JsonNode schedule = json.path("upcomingSchedules").get(0);
        assertThat(schedule.path("startTime").asText()).isEqualTo("09:00");
        assertThat(schedule.path("dDay").asText()).isEqualTo("D-2");
        JsonNode announcement = json.path(ANNOUNCEMENTS_FIELD).get(0);
        assertThat(announcement.has("previewContent")).isTrue();
        assertThat(announcement.path("pinned").asBoolean()).isTrue();
        assertThat(json.has("failedSections")).isFalse();
    }

    @Test
    @DisplayName("실패 목록으로 공지 조회 실패와 정상 빈 목록을 구분한다")
    void serializesFailedSectionsOnlyWhenPresent() {
        JsonNode empty = objectMapper.valueToTree(DashboardSnapshotResponse.forGuest(
                List.of(), List.of(), List.of()));
        JsonNode partial = objectMapper.valueToTree(DashboardSnapshotResponse.forGuest(
                List.of(), List.of(), List.of(DashboardSection.ANNOUNCEMENTS)));

        assertThat(empty.path(ANNOUNCEMENTS_FIELD).isEmpty()).isTrue();
        assertThat(empty.has("failedSections")).isFalse();
        assertThat(partial.path(ANNOUNCEMENTS_FIELD)).isEqualTo(empty.path(ANNOUNCEMENTS_FIELD));
        assertThat(partial.path("failedSections").get(0).asText()).isEqualTo("ANNOUNCEMENTS");
    }
}
