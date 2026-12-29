import type { CourseSortOption, CourseSortOrder } from "@/shared/types/api";

const DEFAULT_SORT_ORDER: Record<CourseSortOption, CourseSortOrder> = {
  name: "asc",
  popular: "desc",
  rating: "desc",
  current: "desc",
  available: "desc",
};

export function getDefaultCourseSortOrder(sortBy: CourseSortOption): CourseSortOrder {
  return DEFAULT_SORT_ORDER[sortBy];
}
