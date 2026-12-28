package bhoon.sugang_helper.planning.timetable.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import bhoon.sugang_helper.academic.api.catalog.CourseScheduleSummary;
import bhoon.sugang_helper.academic.api.catalog.CourseSummary;
import bhoon.sugang_helper.academic.course.service.CourseCatalogQueryService;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import bhoon.sugang_helper.identity.api.users.UserIdentity;
import bhoon.sugang_helper.identity.events.UserRegisteredEvent;
import bhoon.sugang_helper.identity.user.service.UserIdentityQueryService;
import bhoon.sugang_helper.planning.api.PrimaryTimetableSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCourseScheduleSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCourseSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCustomScheduleSnapshot;
import bhoon.sugang_helper.planning.api.TimetableCustomScheduleTimeSnapshot;
import bhoon.sugang_helper.planning.timetable.dto.request.CustomScheduleRequest;
import bhoon.sugang_helper.planning.timetable.dto.request.CustomScheduleTimeRequest;
import bhoon.sugang_helper.planning.timetable.dto.request.TimetableRequest;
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

    private static final String ERROR_CODE_FIELD = "errorCode";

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

    private UserIdentity testUser;

    @BeforeEach
    void setUp() {
        testUser = new UserIdentity(1L, false);
    }

    private void mockUser() {
        given(userIdentityQuery.requireCurrentUser()).willReturn(testUser);
    }

    private void mockLockedUser() {
        given(userIdentityQuery.requireCurrentUserForUpdate()).willReturn(testUser);
    }

    @Test
    @DisplayName("시간표 생성 - 성공")
    void createTimetable_Success() {
        mockLockedUser();
        TimetableRequest request = new TimetableRequest("My Timetable", false);
        given(timetableRepository.countByUserId(1L)).willReturn(0L);
        given(timetableRepository.save(any(Timetable.class))).willAnswer(invocation -> invocation.getArgument(0));

        var response = timetableService.createTimetable(request);

        assertThat(response.getName()).isEqualTo("My Timetable");
        verify(timetableRepository, times(1)).save(any(Timetable.class));
    }

    @Test
    @DisplayName("시간표 생성 - 10개 초과 시 예외 발생")
    void createTimetable_LimitExceeded_ThrowsException() {
        mockLockedUser();
        TimetableRequest request = new TimetableRequest("My Timetable", false);
        given(timetableRepository.countByUserId(1L)).willReturn(10L);

        assertThatThrownBy(() -> timetableService.createTimetable(request))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.MAX_TIMETABLE_LIMIT_EXCEEDED);
    }

    @Test
    @DisplayName("강좌 추가 - 성공 (시간 겹침 없음)")
    void addCourse_Success() {
        mockUser();
        Timetable timetable = Timetable.builder().userId(1L).name("P1").build();
        given(timetableRepository.findForUpdateByIdAndUserId(1L, testUser.id())).willReturn(Optional.of(timetable));
        given(courseCatalogQuery.existsByCourseKey("CK1")).willReturn(true);

        timetableService.addCourse(1L, "CK1");

        assertThat(timetable.getEntries()).hasSize(1);
    }

    @Test
    @DisplayName("강좌 추가 - 성공 (시간 겹침 허용)")
    void addCourse_OverlapAllowed_Success() {
        mockUser();
        Timetable timetable = Timetable.builder().userId(1L).name("P1").build();
        TimetableEntry existingEntry = TimetableEntry.builder().timetable(timetable).courseKey("EXISTING").build();
        timetable.addEntry(existingEntry);
        given(timetableRepository.findForUpdateByIdAndUserId(1L, testUser.id())).willReturn(Optional.of(timetable));
        given(courseCatalogQuery.existsByCourseKey("NEW")).willReturn(true);

        timetableService.addCourse(1L, "NEW");

        assertThat(timetable.getEntries()).hasSize(2);
    }

    @Test
    @DisplayName("이미 시간표에 있는 강좌를 다시 추가할 수 없다")
    void rejectsDuplicateCourse() {
        mockUser();
        Timetable timetable = Timetable.builder().userId(1L).name("P1").build();
        timetable.addEntry(TimetableEntry.builder().courseKey("CK1").build());
        given(timetableRepository.findForUpdateByIdAndUserId(1L, 1L)).willReturn(Optional.of(timetable));
        given(courseCatalogQuery.existsByCourseKey("CK1")).willReturn(true);
        given(timetableEntryRepository.existsByTimetableIdAndCourseKey(1L, "CK1")).willReturn(true);

        assertThatThrownBy(() -> timetableService.addCourse(1L, "CK1"))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.INVALID_INPUT);
        assertThat(timetable.getEntries()).hasSize(1);
    }

    @Test
    @DisplayName("다른 사용자의 시간표에 강좌를 추가할 수 없다")
    void cannotAddCourseToAnotherUsersTimetable() {
        mockUser();
        given(timetableRepository.existsById(1L)).willReturn(true);

        assertThatThrownBy(() -> timetableService.addCourse(1L, "CK1"))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.FORBIDDEN);
    }

    @Test
    @DisplayName("존재하지 않는 시간표에 강좌를 추가할 수 없다")
    void cannotAddCourseToMissingTimetable() {
        mockUser();

        assertThatThrownBy(() -> timetableService.addCourse(1L, "CK1"))
                .isInstanceOf(CustomException.class)
                .hasFieldOrPropertyWithValue(ERROR_CODE_FIELD, ErrorCode.NOT_FOUND);
    }

    @Test
    @DisplayName("커스텀 일정 추가 - 강좌와 시간 겹침 허용")
    void addCustomSchedule_OverlapAllowed_Success() {
        mockUser();
        Timetable timetable = Timetable.builder().userId(1L).name("P1").build();
        given(timetableRepository.findById(1L)).willReturn(Optional.of(timetable));
        CustomScheduleRequest request = new CustomScheduleRequest("Lunch", null, List.of(
                new CustomScheduleTimeRequest("월", LocalTime.of(9, 45), LocalTime.of(10, 45),
                        null)));

        timetableService.addCustomSchedule(1L, request);

        assertThat(timetable.getCustomSchedules()).hasSize(1);
    }

    @Test
    @DisplayName("대표 시간표 설정 - 이전 대표 시간표 해제 확인")
    void setPrimary_ResetsPreviousPrimary() {
        mockLockedUser();
        Timetable oldPrimary = Timetable.builder().userId(1L).name("Old").isPrimary(true).build();
        Timetable newPrimary = Timetable.builder().userId(1L).name("New").isPrimary(false).build();
        given(timetableRepository.findForUpdateByIdAndUserId(2L, 1L)).willReturn(Optional.of(newPrimary));
        given(timetableRepository.findByUserIdAndIsPrimaryTrue(1L)).willReturn(List.of(oldPrimary));

        timetableService.setPrimary(2L);

        assertThat(oldPrimary.isPrimary()).isFalse();
        assertThat(newPrimary.isPrimary()).isTrue();
    }

    @Test
    @DisplayName("시간표 삭제 - 대표 시간표 삭제 시 다른 시간표가 승계")
    void deleteTimetable_PrimarySuccession_Success() {
        mockLockedUser();
        Timetable primary = Timetable.builder().userId(1L).name("P1").isPrimary(true).build();
        ReflectionTestUtils.setField(primary, "id", 1L);
        Timetable other = Timetable.builder().userId(1L).name("P2").isPrimary(false).build();
        ReflectionTestUtils.setField(other, "id", 2L);
        given(timetableRepository.findForUpdateByIdAndUserId(1L, 1L)).willReturn(Optional.of(primary));
        given(timetableRepository.findByUserId(1L)).willReturn(List.of(primary, other));

        timetableService.deleteTimetable(1L);

        verify(timetableRepository, times(1)).delete(primary);
        assertThat(other.isPrimary()).isTrue();
    }

    @Test
    @DisplayName("신규 사용자 가입 시 기본 시간표 자동 생성")
    void handleUserRegisteredEvent_Success() {
        UserRegisteredEvent event = new UserRegisteredEvent(1L, "new@example.com");

        timetableService.handleUserRegisteredEvent(event);

        verify(timetableRepository, times(1)).save(any(Timetable.class));
    }

    @Test
    @DisplayName("시간표 상세 조회 - 중복 courseKey는 기존 강의로 병합한다")
    void getTimetableDetail_DuplicateCourseKey_KeepsExistingCourse() {
        mockUser();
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
        mockUser();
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
        mockUser();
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
        mockUser();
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
