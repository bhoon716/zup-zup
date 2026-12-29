package bhoon.sugang_helper.planning.timetable.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import bhoon.sugang_helper.academic.api.catalog.CourseScheduleSummary;
import bhoon.sugang_helper.academic.api.catalog.CourseSummary;
import bhoon.sugang_helper.academic.course.service.CourseCatalogQueryService;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.planning.api.PrimaryTimetableSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCourseScheduleSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCourseSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCustomScheduleSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCustomScheduleTimeSnapshot;
import bhoon.sugang_helper.planning.timetable.dto.request.CustomScheduleRequest;
import bhoon.sugang_helper.planning.timetable.dto.request.CustomScheduleTimeRequest;
import bhoon.sugang_helper.planning.timetable.entity.CustomSchedule;
import bhoon.sugang_helper.planning.timetable.entity.CustomScheduleTime;
import bhoon.sugang_helper.planning.timetable.entity.Timetable;
import bhoon.sugang_helper.planning.timetable.entity.TimetableEntry;
import bhoon.sugang_helper.planning.timetable.repository.CustomScheduleRepository;
import bhoon.sugang_helper.planning.timetable.repository.TimetableEntryRepository;
import bhoon.sugang_helper.planning.timetable.repository.TimetableRepository;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class TimetableServiceTest {

    @InjectMocks
    private TimetableService timetableService;

    @Mock
    private TimetableRepository timetableRepository;

    @Mock
    private TimetableEntryRepository timetableEntryRepository;

    @Mock
    private CustomScheduleRepository customScheduleRepository;

    @Mock
    private CourseCatalogQueryService courseCatalogQuery;

    @Mock
    private UserIdentityQueryService userIdentityQuery;

    @BeforeEach
    void setUp() {
        given(userIdentityQuery.requireCurrentUser()).willReturn(new UserIdentity(1L, false));
    }

    @Test
    @DisplayName("강좌 추가 - 성공 (시간 겹침 허용)")
    void addCourse_OverlapAllowed_Success() {
        Timetable timetable = Timetable.builder().userId(1L).name("P1").build();
        TimetableEntry existingEntry = TimetableEntry.builder().timetable(timetable).courseKey("EXISTING").build();
        timetable.addEntry(existingEntry);
        given(timetableRepository.findForUpdateByIdAndUserId(1L, 1L)).willReturn(Optional.of(timetable));
        given(courseCatalogQuery.existsByCourseKey("NEW")).willReturn(true);

        timetableService.addCourse(1L, "NEW");

        assertThat(timetable.getEntries()).hasSize(2);
    }

    @Test
    @DisplayName("커스텀 일정 추가 - 강좌와 시간 겹침 허용")
    void addCustomSchedule_OverlapAllowed_Success() {
        Timetable timetable = Timetable.builder().userId(1L).name("P1").build();
        given(timetableRepository.findById(1L)).willReturn(Optional.of(timetable));
        CustomScheduleRequest request = new CustomScheduleRequest("Lunch", null, List.of(
                new CustomScheduleTimeRequest("월", LocalTime.of(9, 45), LocalTime.of(10, 45),
                        null)));

        timetableService.addCustomSchedule(1L, request);

        assertThat(timetable.getCustomSchedules()).hasSize(1);
    }

    @Test
    @DisplayName("시간표 상세 조회 - 중복 courseKey는 기존 강의로 병합한다")
    void getTimetableDetail_DuplicateCourseKey_KeepsExistingCourse() {
        Timetable timetable = Timetable.builder().userId(1L).name("P1").build();
        TimetableEntry entry = TimetableEntry.builder().timetable(timetable).courseKey("CK1").build();
        timetable.addEntry(entry);
        given(timetableRepository.findWithEntriesById(1L)).willReturn(Optional.of(timetable));
        CourseSummary existingCourse = summary("CK1", "Existing Course");
        CourseSummary replacementCourse = summary("CK1", "Replacement Course");
        given(courseCatalogQuery.findByCourseKeyIn(List.of("CK1")))
                .willReturn(List.of(existingCourse, replacementCourse));

        var response = timetableService.getTimetableDetail(1L);

        assertThat(response.getCourses()).singleElement().satisfies(course ->
                assertThat(course.getName()).isEqualTo("Existing Course"));
    }

    @Test
    @DisplayName("학점이 유효하지 않은 강좌는 합계에서 제외한다")
    void excludesNonFiniteCredits() {
        Timetable timetable = Timetable.builder().userId(1L).name("P1").build();
        timetable.addEntry(TimetableEntry.builder().courseKey("CK1").build());
        timetable.addEntry(TimetableEntry.builder().courseKey("CK2").build());
        given(timetableRepository.findWithEntriesById(1L)).willReturn(Optional.of(timetable));
        CourseSummary invalid = summary("CK2", "강의명", "NaN");
        given(courseCatalogQuery.findByCourseKeyIn(List.of("CK1", "CK2")))
                .willReturn(List.of(summary("CK1", "강의"), invalid));

        var response = timetableService.getTimetableDetail(1L);

        assertThat(response.getTotalCredits()).isEqualTo("3.0");
    }

    @Test
    @DisplayName("대표 시간표 snapshot은 강좌와 사용자 일정의 모든 표시 값을 보존한다")
    void primarySnapshotPreservesCoursesAndCustomSchedules() {
        Timetable primary = Timetable.builder().userId(1L).name("대표 시간표").isPrimary(true).build();
        ReflectionTestUtils.setField(primary, "id", 11L);
        primary.addEntry(TimetableEntry.builder().courseKey("CK1").build());
        CustomSchedule custom = CustomSchedule.builder().title("사용자 일정").professor("담당자").build();
        ReflectionTestUtils.setField(custom, "id", 21L);
        CustomScheduleTime time = CustomScheduleTime.builder().dayOfWeek("TUESDAY")
                .startTime(LocalTime.of(14, 0)).endTime(LocalTime.of(15, 0)).classroom("일정 장소").build();
        ReflectionTestUtils.setField(time, "id", 31L);
        custom.addTime(time);
        primary.addCustomSchedule(custom);
        CourseSummary course = new CourseSummary("CK1", "SUBJECT", "01", "강의명", "교수명", 30, 0,
                "2026", "U211600010", "전공필수", "3", "월 1교시", "강의실",
                List.of(new CourseScheduleSummary("MONDAY", "09:00", "10:00")));
        given(timetableRepository.findWithEntriesByUserIdAndIsPrimaryTrue(1L)).willReturn(List.of(primary));
        given(customScheduleRepository.findWithTimesByTimetableId(11L)).willReturn(List.of(custom));
        given(courseCatalogQuery.findByCourseKeyIn(List.of("CK1"))).willReturn(List.of(course));

        PrimaryTimetableSnapshot snapshot = timetableService.findPrimaryForCurrentUser().orElseThrow();

        assertThat(snapshot).isEqualTo(new PrimaryTimetableSnapshot(11L, "대표 시간표", true,
                List.of(new TimetableCourseSnapshot("CK1", "강의명", "교수명", "월 1교시", "3", "전공필수", "강의실",
                        List.of(new TimetableCourseScheduleSnapshot("MONDAY", "09:00", "10:00")))),
                List.of(new TimetableCustomScheduleSnapshot(21L, "사용자 일정", "담당자",
                        List.of(new TimetableCustomScheduleTimeSnapshot(31L, "TUESDAY",
                                LocalTime.of(14, 0), LocalTime.of(15, 0), "일정 장소")))), "3.0"));
    }

    @Test
    @DisplayName("대표 시간표가 없으면 snapshot도 비어 있다")
    void primarySnapshotIsEmptyWithoutAPrimaryTimetable() {
        given(timetableRepository.findWithEntriesByUserIdAndIsPrimaryTrue(1L)).willReturn(List.of());

        Optional<PrimaryTimetableSnapshot> snapshot = timetableService.findPrimaryForCurrentUser();

        assertThat(snapshot).isEmpty();
    }

    private CourseSummary summary(String courseKey, String name) {
        return summary(courseKey, name, "3");
    }

    private CourseSummary summary(String courseKey, String name, String credits) {
        return new CourseSummary(courseKey, "SUBJECT", "01", name, "Professor", 30, 0,
                "2026", "U211600010", "전공필수", credits, "", "", List.of());
    }
}
