package bhoon.sugang_helper.academic.crawling.service;

import bhoon.sugang_helper.academic.course.dto.external.ParsedCourse;
import bhoon.sugang_helper.academic.course.dto.external.ParsedCourseSchedule;
import bhoon.sugang_helper.academic.course.enums.SemesterType;
import bhoon.sugang_helper.academic.crawling.client.CourseApiClient;
import bhoon.sugang_helper.academic.crawling.client.CourseApiClient.Query;
import bhoon.sugang_helper.common.api.concurrent.MdcTaskDecorator;
import bhoon.sugang_helper.common.api.error.CustomException;
import bhoon.sugang_helper.common.api.error.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
@RequiredArgsConstructor
@Slf4j
public class CourseCrawlFetcher {

    private static final String UNDERGRADUATE_MAJOR_DIVISION = "1";
    private static final List<String> DEFAULT_DIVISIONS = List.of("1", "2", "5", "7", "3", "4");
    private static final List<Query> MAJOR_GRADE_QUERIES = List.of(
            majorByGrade(1), majorByGrade(2), majorByGrade(3), majorByGrade(4),
            majorByGrade(5), majorByGrade(6), majorByGrade(0));
    // 기본 분류에서는 응답이 오래 걸린 조회를 먼저 시작한다.
    private static final List<Query> PARTITIONED_REQUEST_ORDER = List.of(
            Query.whole("5"), majorByGrade(2), majorByGrade(3), majorByGrade(4), Query.whole("2"), majorByGrade(1),
            majorByGrade(5), majorByGrade(6), majorByGrade(0), Query.whole("7"), Query.whole("3"), Query.whole("4"));
    private static final MdcTaskDecorator TASK_DECORATOR = new MdcTaskDecorator();
    private static final String COURSE_API_STAGE = "COURSE_API";
    private static final String CERT_DIVISION_KEY = "certDiv";
    private static final String EVENT_KEY = "event";
    private static final String GRADE_CODE_KEY = "gradeCode";
    private static final String RESULT_KEY = "result";
    private static final String SEMESTER_KEY = "semester";
    private static final String STAGE_KEY = "stage";
    private static final String YEAR_KEY = "year";

    private final CourseApiClient apiClient;
    private final JbnuCourseParser courseParser;

    @Value("${jbnu.api.cert-divisions}")
    private List<String> certDivisions;

    @Value("${jbnu.api.partition-major-by-year:true}")
    private boolean partitionMajorByYear = true;

    public List<ParsedCourse> fetch(String year, String semester) {
        boolean partitioned = canPartitionMajor(semester);
        List<Query> queries = planQueries(partitioned);
        List<ParsedCourse> allCourses = fetchAllChunks(year, semester, queries, partitioned);

        validateCompleteResult(allCourses);
        return allCourses;
    }

    private boolean canPartitionMajor(String semester) {
        if (!partitionMajorByYear || Collections.frequency(certDivisions, UNDERGRADUATE_MAJOR_DIVISION) != 1) {
            return false;
        }
        String jumpCode = SemesterType.toJumpCode(semester);
        return SemesterType.FIRST_SEMESTER.getJumpCode().equals(jumpCode)
                || SemesterType.SECOND_SEMESTER.getJumpCode().equals(jumpCode);
    }

    private List<Query> planQueries(boolean partitioned) {
        return certDivisions.stream()
                .flatMap(division -> partitioned && UNDERGRADUATE_MAJOR_DIVISION.equals(division)
                        ? MAJOR_GRADE_QUERIES.stream() : Stream.of(Query.whole(division)))
                .toList();
    }

    private List<ScheduledQuery> scheduleQueries(List<Query> queries, boolean partitioned) {
        List<ScheduledQuery> schedule = new ArrayList<>(queries.size());
        for (int index = 0; index < queries.size(); index++) {
            schedule.add(new ScheduledQuery(index, queries.get(index)));
        }
        if (partitioned && certDivisions.equals(DEFAULT_DIVISIONS)) {
            schedule.sort(Comparator.comparingInt(query -> PARTITIONED_REQUEST_ORDER.indexOf(query.query())));
        }
        return schedule;
    }

    private static Query majorByGrade(int grade) {
        return new Query(UNDERGRADUATE_MAJOR_DIVISION, "SUSR017.00" + grade);
    }

    private List<ParsedCourse> fetchAllChunks(String year, String semester, List<Query> queries, boolean partitioned) {
        List<ScheduledQuery> schedule = scheduleQueries(queries, partitioned);
        List<List<ParsedCourse>> chunks = new ArrayList<>(Collections.nCopies(queries.size(), List.of()));

        try (CourseApiClient.Session session = apiClient.openSession();
             ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            int totalCourses = 0;
            for (CourseChunk chunk : submitChunks(executor, session, year, semester, schedule)) {
                int courseCount = chunk.courses().size();
                chunks.set(chunk.index(), chunk.courses());
                totalCourses += courseCount;
                logChunkSucceeded(year, semester, queries.get(chunk.index()), courseCount, totalCourses,
                        chunk.elapsedMs());
            }
            if (partitioned) {
                mergeMajorChunks(executor, session, year, semester, queries, chunks);
            }
        }
        return chunks.stream().flatMap(List::stream).toList();
    }

    private List<CourseChunk> submitChunks(ExecutorService executor, CourseApiClient.Session session,
                                           String year, String semester, List<ScheduledQuery> schedule) {
        List<Future<CourseChunk>> futures = new ArrayList<>(schedule.size());
        var firstFailure = new AtomicReference<Throwable>();

        try {
            for (ScheduledQuery scheduled : schedule) {
                throwFirstFailure(firstFailure);
                var started = new CountDownLatch(1);
                futures.add(executor.submit(TASK_DECORATOR.decorateCallable(() -> {
                    try {
                        // 실제 HTTP 요청 간격은 세션에서 적용하고, 응답 완료는 기다리지 않는다.
                        return fetchSingleChunk(session, year, semester, scheduled, started::countDown);
                    } catch (RuntimeException | Error failure) {
                        firstFailure.compareAndSet(null, failure);
                        throw failure;
                    } finally {
                        started.countDown();
                    }
                })));
                started.await();
            }
            throwFirstFailure(firstFailure);
            List<CourseChunk> chunks = new ArrayList<>(futures.size());
            for (Future<CourseChunk> future : futures) {
                chunks.add(future.get());
            }
            return chunks;
        } catch (InterruptedException exception) {
            futures.forEach(future -> future.cancel(true));
            Thread.currentThread().interrupt();
            throw new CustomException(ErrorCode.INTERNAL_ERROR, "강의 묶음 수집 대기 중 중단되었습니다.");
        } catch (ExecutionException exception) {
            throwFirstFailure(firstFailure);
            throw propagateFailure(exception.getCause());
        }
    }

    private void throwFirstFailure(AtomicReference<Throwable> firstFailure) {
        Throwable failure = firstFailure.get();
        if (failure != null) {
            throw propagateFailure(failure);
        }
    }

    private void mergeMajorChunks(ExecutorService executor, CourseApiClient.Session session, String year,
                                  String semester, List<Query> queries, List<List<ParsedCourse>> chunks) {
        List<Integer> gradeChunks = IntStream.range(0, queries.size())
                .filter(index -> !queries.get(index).gradeCode().isEmpty())
                .boxed().toList();
        int firstMajorIndex = gradeChunks.getFirst();
        List<ParsedCourse> majors = combineMajorChunks(chunks, gradeChunks).orElseGet(() -> {
            log.warn("[Crawler] 학년별 조회에서 동일 강의의 내용이 달라 학부전공 전체를 다시 조회합니다.");
            var wholeMajor = new ScheduledQuery(firstMajorIndex, Query.whole(UNDERGRADUATE_MAJOR_DIVISION));
            List<ParsedCourse> reloadedMajors = submitChunks(executor, session, year, semester, List.of(wholeMajor))
                    .getFirst().courses();
            if (reloadedMajors.isEmpty()) {
                throwParsingError("학년별 결과를 확인한 학부전공 재조회에서 강의가 누락됐습니다.");
            }
            return reloadedMajors;
        });
        gradeChunks.forEach(index -> chunks.set(index, List.of()));
        chunks.set(firstMajorIndex, majors);
    }

    private Optional<List<ParsedCourse>> combineMajorChunks(List<List<ParsedCourse>> chunks, List<Integer> gradeChunks) {
        Map<String, ParsedCourse> courses = new LinkedHashMap<>();
        boolean conflictingRecords = false;
        for (int index : gradeChunks) {
            Set<String> keysInGrade = new HashSet<>();
            for (ParsedCourse course : chunks.get(index)) {
                validateCourseEntry(course, keysInGrade);
                ParsedCourse previous = courses.putIfAbsent(course.courseKey().trim(), course);
                if (previous != null && !previous.equals(course)) {
                    conflictingRecords = true;
                }
            }
        }
        return conflictingRecords ? Optional.empty() : Optional.of(List.copyOf(courses.values()));
    }

    private RuntimeException propagateFailure(Throwable cause) {
        if (cause instanceof RuntimeException failure) {
            return failure;
        }
        if (cause instanceof Error failure) {
            throw failure;
        }
        return new IllegalStateException("강의 묶음 수집에 실패했습니다.", cause);
    }

    private CourseChunk fetchSingleChunk(CourseApiClient.Session session, String year, String semester,
                                         ScheduledQuery scheduled, Runnable onRequestStart) {
        long startNs = System.nanoTime();
        Query query = scheduled.query();
        logChunkStarted(year, semester, query);

        try (InputStream responseStream = session.fetchCourseDataStream(year, semester, query, onRequestStart)) {
            Iterator<ParsedCourse> iterator = courseParser.streamCourses(responseStream, year, semester);
            List<ParsedCourse> courses = new ArrayList<>();
            iterator.forEachRemaining(courses::add);
            return new CourseChunk(scheduled.index(), courses, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs));
        } catch (IOException exception) {
            logChunkFailed(year, semester, query, exception);
            throw new CustomException(ErrorCode.CRAWLER_CONNECTION_ERROR);
        }
    }

    private void logChunkStarted(String year, String semester, Query query) {
        log.atDebug().addKeyValue(EVENT_KEY, "chunk_started")
                .addKeyValue(YEAR_KEY, year)
                .addKeyValue(SEMESTER_KEY, semester)
                .addKeyValue(CERT_DIVISION_KEY, query.certDivision())
                .addKeyValue(GRADE_CODE_KEY, query.gradeCode())
                .addKeyValue(STAGE_KEY, COURSE_API_STAGE)
                .addKeyValue(RESULT_KEY, "started")
                .log("[Crawler] 강의 묶음 수집 시작.");
    }

    private void logChunkSucceeded(String year, String semester, Query query, int courseCount,
                                    int totalCount, long elapsedMs) {
        log.atDebug().addKeyValue(EVENT_KEY, "chunk_succeeded")
                .addKeyValue(YEAR_KEY, year)
                .addKeyValue(SEMESTER_KEY, semester)
                .addKeyValue(CERT_DIVISION_KEY, query.certDivision())
                .addKeyValue(GRADE_CODE_KEY, query.gradeCode())
                .addKeyValue("rowCount", courseCount)
                .addKeyValue("totalSoFar", totalCount)
                .addKeyValue("elapsedMs", elapsedMs)
                .addKeyValue(STAGE_KEY, COURSE_API_STAGE)
                .addKeyValue(RESULT_KEY, "success")
                .log("[Crawler] 강의 묶음 수집 완료.");
    }

    private void logChunkFailed(String year, String semester, Query query, IOException exception) {
        log.atError().addKeyValue(EVENT_KEY, "chunk_failed")
                .addKeyValue(YEAR_KEY, year)
                .addKeyValue(SEMESTER_KEY, semester)
                .addKeyValue(CERT_DIVISION_KEY, query.certDivision())
                .addKeyValue(GRADE_CODE_KEY, query.gradeCode())
                .addKeyValue("exceptionType", exception.getClass().getSimpleName())
                .addKeyValue(STAGE_KEY, COURSE_API_STAGE)
                .addKeyValue(RESULT_KEY, "failed")
                .addKeyValue("failureCode", "C001")
                .addKeyValue("retryable", true)
                .log("[Crawler] 강의 묶음 수집 실패.");
    }

    private void validateCompleteResult(List<ParsedCourse> courses) {
        if (courses.isEmpty()) {
            throw new CustomException(ErrorCode.CRAWLER_NO_DATA);
        }

        Set<String> courseKeys = new HashSet<>();
        for (ParsedCourse course : courses) {
            validateCourseEntry(course, courseKeys);
        }
    }

    private void validateCourseEntry(ParsedCourse course, Set<String> courseKeys) {
        validateRequiredFields(course);
        String canonicalCourseKey = course.courseKey().trim();
        if (!courseKeys.add(canonicalCourseKey)) {
            throwParsingError("수집 결과에 중복된 강의 키가 있습니다.");
        }
        validateSchedules(course);
    }

    private void validateRequiredFields(ParsedCourse course) {
        if (course == null
                || !StringUtils.hasText(course.courseKey())
                || !StringUtils.hasText(course.subjectCode())
                || !StringUtils.hasText(course.name())
                || !StringUtils.hasText(course.classNumber())
                || !StringUtils.hasText(course.academicYear())
                || !StringUtils.hasText(course.semester())
                || course.capacity() == null
                || course.current() == null) {
            throwParsingError("수집 결과에 강의 필수 항목이 누락됐습니다.");
        }
    }

    private void validateSchedules(ParsedCourse course) {
        if (course.schedules() == null) {
            return;
        }
        for (ParsedCourseSchedule schedule : course.schedules()) {
            if (schedule == null
                    || schedule.dayOfWeek() == null
                    || schedule.startTime() == null
                    || schedule.endTime() == null) {
                throwParsingError("수집 결과에 필수 값이 누락된 강의 시간표가 있습니다.");
            }
        }
    }

    private void throwParsingError(String detail) {
        throw new CustomException(ErrorCode.CRAWLER_PARSING_ERROR, detail);
    }

    private record ScheduledQuery(int index, Query query) {
    }

    private record CourseChunk(int index, List<ParsedCourse> courses, long elapsedMs) {
    }
}
