import type { CourseSearchCondition } from "@/shared/types/api";

export const dashboardKey = ["dashboard", "snapshot"] as const;
export const adminDashboardKey = ["admin", "dashboard-snapshot"] as const;
export const announcementsKey = ["announcements"] as const;

export const courseKeys = {
  lists: ["courses"] as const,
  defaultSemester: ["courses", "search-default-semester"] as const,
  search: (condition: CourseSearchCondition, userId?: number) =>
    condition.isWishedOnly
      ? ([...courseKeys.lists, condition, userId] as const)
      : ([...courseKeys.lists, condition] as const),
  details: ["course-detail"] as const,
  detail: (key: string) => [...courseKeys.details, key] as const,
  publicDetail: (key: string) => ["public-course-detail", key] as const,
};

export const timetableKeys = {
  list: ["timetables"] as const,
  detail: (id: number | null) => ["timetable", id] as const,
};
