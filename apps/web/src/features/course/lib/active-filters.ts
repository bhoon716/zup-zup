import type { CourseSearchCondition } from "@/shared/types/api";
interface FilterChip {
  id: string;
  label: string;
  patch: Partial<CourseSearchCondition>;
}

const multipleChoiceFilters = [
  ["classifications", "이수구분"],
  ["gradingMethods", "성적평가"],
  ["lectureLanguages", "강의언어"],
  ["credits", "학점"],
  ["statuses", "강의방식"],
  ["targetGrades", "학년"],
] as const;

function singleValueLabel(key: keyof CourseSearchCondition, value: string) {
  if (key === "credits") return value + "학점";
  if (key === "targetGrades") return value === "GRADUATE" ? "대학원" : value + "학년";
  return value;
}

export function getActiveFilters(condition: CourseSearchCondition) {
  const filters: FilterChip[] = [];
  function add(key: keyof CourseSearchCondition, label: string, id: string = key) {
    filters.push({ id, label, patch: { [key]: undefined } });
  }
  if (condition.department) add("department", `학과명: ${condition.department}`);
  for (const [key, title] of multipleChoiceFilters) {
    const values = condition[key];
    if (!values?.length) continue;
    add(key, values.length === 1 ? singleValueLabel(key, values[0]) : `${title} ${values.length}개`);
  }
  const scheduleCount = condition.selectedSchedules?.length ?? 0;
  const activeFiltersCount = filters.length + Number(scheduleCount > 0);
  if (condition.keyword) add("keyword", `검색어: ${condition.keyword}`);
  if (condition.name) add("name", `강의명: ${condition.name}`);
  if (condition.professor) add("professor", `교수: ${condition.professor}`);
  if (condition.isAvailableOnly) add("isAvailableOnly", "빈자리 있는 강의", "available");
  if (condition.isWishedOnly) add("isWishedOnly", "관심 강의만", "wished");
  if (scheduleCount) add("selectedSchedules", `시간대 ${scheduleCount}칸`, "schedule");
  return { activeFilters: filters, activeFiltersCount };
}
