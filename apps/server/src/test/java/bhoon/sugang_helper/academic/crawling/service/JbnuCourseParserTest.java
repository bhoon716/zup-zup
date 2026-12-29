package bhoon.sugang_helper.academic.crawling.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import bhoon.sugang_helper.academic.course.dto.external.ParsedCourse;
import bhoon.sugang_helper.academic.course.dto.external.ParsedCourseSchedule;
import bhoon.sugang_helper.academic.course.enums.CourseDayOfWeek;
import bhoon.sugang_helper.academic.course.enums.TargetGrade;
import bhoon.sugang_helper.common.api.error.CustomException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.Iterator;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JbnuCourseParserTest {

    private static final String COURSE_ROWS_JSON_PREFIX = "{\"dsEstSbjList\":[";
    private static final String EMPTY_COURSE_LIST_JSON = COURSE_ROWS_JSON_PREFIX + "]}";

    private final JbnuCourseParser parser = new JbnuCourseParser();

    @Test
    @DisplayName("JUMP JSON에서 내부 코드와 학수번호를 분리해 파싱합니다")
    void parseCourses_jumpJson() {

        String json = readFixture("/mock/jump_course_response.json");


        List<ParsedCourse> courses = parser.parseCourses(json);


        assertThat(courses).hasSize(1);
        ParsedCourse course = courses.get(0);
        assertThat(course.subjectCode()).isEqualTo("0000131925");
        assertThat(course.stdtrNo()).isEqualTo("GECO178");
        assertThat(course.courseKey()).isEqualTo("2026:SUSR016.010:0000131925:1");
        assertThat(course.name()).isEqualTo("자료구조");
        assertThat(course.capacity()).isEqualTo(40);
        assertThat(course.current()).isEqualTo(12);
        assertThat(course.targetGrade()).isEqualTo(TargetGrade.GRADE_3);
        assertThat(course.schedules()).hasSize(1);
        assertThat(course.schedules().get(0).startTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(course.schedules().get(0).endTime()).isEqualTo(LocalTime.of(10, 0));
    }

    @Test
    @DisplayName("강의 스트림은 JSON 행을 읽는다")
    void streamCoursesReadsJsonRows() {

        Iterator<ParsedCourse> iterator = parser.streamCourses(
                new ByteArrayInputStream(jsonResponse("""
                        {
                          "SBJCT_CD": "A001",
                          "DVCLS_NO": 1,
                          "YRSA": "2026",
                          "SEMSTR_CD": "SUSR016.010",
                          "STDTR_NO": "GECO001"
                        }
                        """).getBytes(StandardCharsets.UTF_8)), "2027", "SUSR016.020");


        assertThat(iterator).toIterable().singleElement().satisfies(course -> {
            assertThat(course.stdtrNo()).isEqualTo("GECO001");
            assertThat(course.courseKey()).isEqualTo("2027:SUSR016.020:A001:1");
        });
    }

    @Test
    @DisplayName("학수번호가 누락된 강의도 파싱한다")
    void parseCourses_allowsMissingStdtrNo() {

        ParsedCourse course = parser.parseCourses(jsonResponse("""
                {
                  "SBJCT_CD": "A001",
                  "DVCLS_NO": 1,
                  "YRSA": "2026",
                  "SEMSTR_CD": "SUSR016.010"
                }
                """)).get(0);


        assertThat(course.stdtrNo()).isNull();
    }

    @Test
    @DisplayName("JUMP 오류 응답은 강의로 파싱하지 않는다")
    void parseCourses_rejectsJumpErrorEnvelope() {

        String json = readFixture("/mock/jump_error_response.json");


        assertThatThrownBy(() -> parser.parseCourses(json))
                .isInstanceOf(CustomException.class)
                .satisfies(t -> assertThat(((CustomException) t).getDetail()).contains("JUMP 응답에 오류 정보가 포함됐습니다"));
    }

    @Test
    @DisplayName("필수 응답 형식이 누락되면 파싱을 거부한다")
    void parseCourses_rejectsMissingEnvelope() {

        assertThatThrownBy(() -> parser.parseCourses("{}"))
                .isInstanceOf(CustomException.class)
                .satisfies(t -> assertThat(((CustomException) t).getDetail()).contains("다음 필드가 없습니다: dsEstSbjList"));
    }

    @Test
    @DisplayName("분류별 정상 빈 배열은 빈 목록으로 반환한다")
    void parseCourses_allowsEmptyCourseList() {

        String json = EMPTY_COURSE_LIST_JSON;


        List<ParsedCourse> courses = parser.parseCourses(json);


        assertThat(courses).isEmpty();
    }

    @Test
    @DisplayName("수집용 스트림 파싱에서도 정상 빈 배열은 빈 iterator로 반환한다")
    void streamCourses_allowsEmptyCourseList() {

        ByteArrayInputStream stream = new ByteArrayInputStream(
                EMPTY_COURSE_LIST_JSON.getBytes(StandardCharsets.UTF_8));


        Iterator<ParsedCourse> courses = parser.streamCourses(stream, "2026", "U211600025");


        assertThat(courses).isExhausted();
    }

    @Test
    @DisplayName("강의 식별 정보가 누락되면 파싱을 거부한다")
    void parseCourses_rejectsMissingRequiredIdentity() {

        assertThatThrownBy(() -> parser.parseCourses(jsonResponse("""
                {
                  "SBJCT_CD": "A001",
                  "DVCLS_NO": 1,
                  "YRSA": "2026"
                }
                """)))
                .isInstanceOf(CustomException.class)
                .satisfies(t -> assertThat(((CustomException) t).getDetail()).contains("강의를 식별하는 필수 값"));
    }

    @Test
    @DisplayName("잘못된 JSON은 파싱을 거부한다")
    void parseCourses_rejectsMalformedJson() {

        assertThatThrownBy(() -> parser.parseCourses(COURSE_ROWS_JSON_PREFIX))
                .isInstanceOf(CustomException.class)
                .satisfies(t -> assertThat(((CustomException) t).getDetail()).contains("JSON 형식이 올바르지 않습니다"));
    }

    @Test
    @DisplayName("대상 학년과 학과의 학년 표기를 분리해 파싱합니다")
    void parseCourses_extractsGradeAndDepartment() {

        ParsedCourse course = parser.parseCourses(jsonResponse("""
                {
                  "SBJCT_CD": "A001",
                  "DVCLS_NO": 1,
                  "YRSA": "2026",
                  "SEMSTR_CD": "SUSR016.010",
                  "ATNLC_TRGT_DIVCDNM": "전체(학부)",
                  "SCSBJT_SCYR_NTC_CN": "컴퓨터공학부 3",
                  "MNG_SCSBJT_CDNM": "컴퓨터공학부 3"
                }
                """)).get(0);


        assertThat(course.targetGrade()).isEqualTo(TargetGrade.GRADE_3);
        assertThat(course.department()).isEqualTo("컴퓨터공학부");
    }

    @Test
    @DisplayName("학년 배분 제한 과목은 전체 정원보다 허용 인원을 유효 정원으로 사용합니다")
    void parseCourses_usesAllowedEnrollmentAsEffectiveCapacity() {

        ParsedCourse course = parser.parseCourses(jsonResponse("""
                {
                  "SBJCT_CD": "0000100522",
                  "DVCLS_NO": 8,
                  "YRSA": "2026",
                  "SEMSTR_CD": "SUSR016.020",
                  "SBJCT_NM": "공업수학 2",
                  "STAFFNM": "함운철",
                  "RLM_DIVCDNM": "균형교양",
                  "ATNLC_PSCP_CNT": 60,
                  "PRM_NMPR_CNT": 18,
                  "TLSN_RCNT": 18
                }
                """)).get(0);


        assertThat(course.capacity()).isEqualTo(18);
        assertThat(course.current()).isEqualTo(18);
    }

    @Test
    @DisplayName("허용 인원이 없으면 기존 수강 정원을 사용합니다")
    void parseCourses_fallsBackToCourseCapacityWhenAllowedEnrollmentIsMissing() {

        ParsedCourse course = parser.parseCourses(jsonResponse("""
                {
                  "SBJCT_CD": "A001",
                  "DVCLS_NO": 1,
                  "YRSA": "2026",
                  "SEMSTR_CD": "SUSR016.020",
                  "ATNLC_PSCP_CNT": 50,
                  "TLSN_RCNT": 12
                }
                """)).get(0);


        assertThat(course.capacity()).isEqualTo(50);
    }

    @Test
    @DisplayName("단일 반 교시의 강의 시간을 보존한다")
    void parseCourses_preservesSingleHalfSlot() {

        ParsedCourse course = parser.parseCourses(jsonResponse("""
                {
                  "SBJCT_CD": "A001",
                  "DVCLS_NO": 1,
                  "YRSA": "2026",
                  "SEMSTR_CD": "SUSR016.010",
                  "DOW_HR_CN": "화 3-B"
                }
                """)).get(0);


        assertThat(course.schedules()).extracting(ParsedCourseSchedule::dayOfWeek)
                .containsExactly(CourseDayOfWeek.TUESDAY);
        assertThat(course.schedules().get(0).startTime()).isEqualTo(LocalTime.of(11, 30));
        assertThat(course.schedules().get(0).endTime()).isEqualTo(LocalTime.of(12, 0));
    }

    @Test
    @DisplayName("계절학기 숫자 교시를 한 시간씩 변환하고 같은 요일의 연속 교시만 합친다")
    void parseCourses_mergesConsecutiveFullPeriods() {
        String json = jsonResponse("""
                {
                  "SBJCT_CD": "0000109560",
                  "DVCLS_NO": 1,
                  "YRSA": "2026",
                  "SEMSTR_CD": "SUSR016.025",
                  "DOW_HR_CN": "월 6,월 7,월 8,화 6,화 8,수 16"
                }
                """);

        ParsedCourse course = parser.parseCourses(json).getFirst();

        assertThat(course.schedules()).containsExactly(
                new ParsedCourseSchedule(CourseDayOfWeek.MONDAY, LocalTime.of(14, 0), LocalTime.of(17, 0)),
                new ParsedCourseSchedule(CourseDayOfWeek.TUESDAY, LocalTime.of(14, 0), LocalTime.of(15, 0)),
                new ParsedCourseSchedule(CourseDayOfWeek.TUESDAY, LocalTime.of(16, 0), LocalTime.of(17, 0)));
    }

    @Test
    @DisplayName("혼합된 시간 표기를 요일순으로 정리하고 이어지는 반 교시만 합친다")
    void parseCourses_ordersAndMergesMixedScheduleFormats() {

        String json = jsonResponse("""
                {
                  "SBJCT_CD": "A001",
                  "DVCLS_NO": 1,
                  "YRSA": "2026",
                  "SEMSTR_CD": "SUSR016.010",
                  "DOW_HR_CN": "목 13:00-14:00, 수 2a~3B, 월 1-B, 화 2~3, 월 1a, 금 15-B, 수 99-A, 토 24:00-25:00"
                }
                """);


        ParsedCourse course = parser.parseCourses(json).getFirst();


        assertThat(course.schedules()).containsExactly(
                new ParsedCourseSchedule(CourseDayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0)),
                new ParsedCourseSchedule(CourseDayOfWeek.TUESDAY, LocalTime.of(10, 0), LocalTime.of(12, 0)),
                new ParsedCourseSchedule(CourseDayOfWeek.WEDNESDAY, LocalTime.of(10, 0), LocalTime.of(12, 0)),
                new ParsedCourseSchedule(CourseDayOfWeek.THURSDAY, LocalTime.of(13, 0), LocalTime.of(14, 0)),
                new ParsedCourseSchedule(CourseDayOfWeek.FRIDAY, LocalTime.of(23, 30), LocalTime.of(23, 59)));
    }

    private String jsonResponse(String row) {
        return COURSE_ROWS_JSON_PREFIX + row + "]}";
    }

    private String readFixture(String path) {
        try (var is = getClass().getResourceAsStream(path)) {
            if (is == null) {
                throw new IllegalArgumentException("Fixture not found: " + path);
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
