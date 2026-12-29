export type CourseClassification =
  | "계열공통"
  | "교양"
  | "교직(대학원)"
  | "교직(대)"
  | "교직"
  | "군사학"
  | "기초필수"
  | "선수"
  | "일반선택"
  | "전공"
  | "전공(대학원)"
  | "전공(대)"
  | "전공선택"
  | "전공필수";
export type GradingMethod =
  | "Pass/Fail"
  | "기타(법전원)"
  | "상대평가Ⅰ"
  | "상대평가Ⅱ"
  | "상대평가Ⅲ"
  | "절대평가";
export type LectureLanguage = "한국어" | "영어" | "독일어" | "스페인어" | "일본어" | "중국어" | "프랑스어";
export type CourseDayOfWeek =
  | "MONDAY"
  | "TUESDAY"
  | "WEDNESDAY"
  | "THURSDAY"
  | "FRIDAY"
  | "SATURDAY"
  | "SUNDAY"
  | "MO"
  | "TU"
  | "WE"
  | "TH"
  | "FR"
  | "SA"
  | "SU"
  | "월"
  | "화"
  | "수"
  | "목"
  | "금"
  | "토"
  | "일";

export interface Course {
  courseKey: string;
  subjectCode: string;
  stdtrNo?: string | null;
  name: string;
  classNumber: string;
  professor?: string;
  capacity?: number;
  current?: number;
  available?: number;
  targetGrade?: string;
  academicYear?: string;
  semester?: string;
  classification?: CourseClassification;
  department?: string;
  gradingMethod?: GradingMethod;
  lectureLanguage?: LectureLanguage;
  classTime?: string;
  credits?: string;

  lectureHours?: number;
  hasSyllabus?: boolean;
  generalCategoryByYear?: string;
  courseDirection?: string;
  classDuration?: string;

  generalCategory?: string;
  generalDetail?: string;
  accreditation?: string;
  courseStatus?: string;
  classroom?: string;
  disclosure?: string;
  disclosureReason?: string;
  lastCrawledAt?: string | null;
  isSubscribable?: boolean;

  totalSeats?: number;
  currentSeats?: number;
  professorName?: string;
  status?: string;
  averageRating?: number;
  reviewCount?: number;
  isReviewed?: boolean;
  schedules?: {
    dayOfWeek: CourseDayOfWeek;
    startTime: string;
    endTime: string;
  }[];
}

export interface ScheduleCondition {
  dayOfWeek: CourseDayOfWeek;
  startTime: string;
  endTime: string;
}

export type CourseSortOption = "name" | "popular" | "rating" | "current" | "available";
export type CourseSortOrder = "asc" | "desc";

export interface CourseSearchCondition {
  academicYear?: string;
  semester?: string;
  name?: string;
  keyword?: string;
  professor?: string;
  classifications?: CourseClassification[];
  department?: string;
  gradingMethods?: GradingMethod[];
  subjectCode?: string;
  lectureLanguages?: LectureLanguage[];
  isAvailableOnly?: boolean;
  dayOfWeek?: CourseDayOfWeek;
  selectedSchedules?: ScheduleCondition[];
  credits?: string[];
  lectureHours?: number;
  minLectureHours?: number;
  generalCategory?: string;
  generalDetail?: string;
  isWishedOnly?: boolean;
  statuses?: string[];
  minCredits?: number;
  targetGrades?: string[];
  disclosure?: string;
  courseDirection?: string;
  sortBy?: CourseSortOption;
  sortOrder?: CourseSortOrder;
}

export interface SearchDefaultSemesterResponse {
  academicYear?: string;
  semester: string;
}

export interface CourseSearchPageResponse {
  content: Course[];
  last: boolean;
  number: number;
}
