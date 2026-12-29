import { formatDayOfWeek } from "@/shared/lib/formatters";
import type {
  Course,
  CourseClassification,
  TimetableEntryResponse,
  TimetableDetailResponse,
  WishlistResponse,
} from "@/shared/types/api";

const COURSE_CLASSIFICATIONS = new Set<CourseClassification>([
  "계열공통",
  "교양",
  "교직(대학원)",
  "교직(대)",
  "교직",
  "군사학",
  "기초필수",
  "선수",
  "일반선택",
  "전공",
  "전공선택",
  "전공필수",
]);

export type SidebarCourseSource = TimetableEntryResponse | WishlistResponse;

function normalizeClassification(value?: string): CourseClassification | undefined {
  if (!value || !COURSE_CLASSIFICATIONS.has(value as CourseClassification)) {
    return undefined;
  }

  return value as CourseClassification;
}

export function getTotalCredits(timetableDetail?: TimetableDetailResponse | null) {
  if (!timetableDetail) {
    return 0;
  }

  const parsedTotal = Number(timetableDetail.totalCredits);
  if (Number.isFinite(parsedTotal)) {
    return parsedTotal;
  }

  return timetableDetail.courses.reduce((sum, course) => sum + (Number(course.credits) || 0), 0);
}

export function getSidebarCourses(timetableDetail?: TimetableDetailResponse | null) {
  if (!timetableDetail) {
    return [];
  }

  return timetableDetail.courses.map((course) => {
    const scheduleText = (course.schedules ?? [])
      .map(
        (schedule) =>
          `${formatDayOfWeek(String(schedule.dayOfWeek))} ${schedule.startTime}-${schedule.endTime}`,
      )
      .join(", ");

    return {
      key: course.courseKey,
      name: course.name,
      professor: course.professor,
      classroom: course.classroom,
      credits: course.credits,
      classification: course.classification,
      scheduleText: scheduleText || course.classTime || "시간 정보 없음",
    };
  });
}

export function toCourseDetail(course: SidebarCourseSource): Course {
  return {
    courseKey: course.courseKey,
    subjectCode: "subjectCode" in course ? course.subjectCode : "",
    name: "courseName" in course ? course.courseName : course.name,
    classNumber: "classNumber" in course ? course.classNumber : "",
    professor: course.professor,
    credits: course.credits,
    classification: normalizeClassification(course.classification),
    classroom: "classroom" in course ? course.classroom : undefined,
    classTime: course.classTime,
  };
}
