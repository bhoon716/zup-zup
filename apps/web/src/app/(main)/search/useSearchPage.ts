"use client";

import { trackSearch } from "@/shared/analytics/course-events";
import { useCallback, useMemo, useState } from "react";
import { useCourses, useSearchDefaultSemester } from "@/features/course/hooks/useCourses";
import { getDefaultCourseSortOrder } from "@/features/course/lib/course-sort";
import { resolveVisibleSearchCondition } from "@/features/course/lib/course-utils";
import type { CourseSearchCondition, CourseSortOption, CourseSortOrder } from "@/shared/types/api";
import { useVerifiedUser } from "@/features/auth/hooks/useVerifiedUser";

import { getActiveFilters } from "@/features/course/lib/active-filters";
const FALLBACK_DEFAULT_CONDITION: CourseSearchCondition = {
  academicYear: "2026",
  semester: undefined,
  disclosure: "공개",
  sortBy: "name",
  sortOrder: "asc",
};

export function useSearchPage() {
  const { data: defaultSemester, isLoading: isSemesterLoading } = useSearchDefaultSemester();
  const verifiedUser = useVerifiedUser();
  const skipPersonalFetch = !verifiedUser;

  const [userCondition, setUserCondition] = useState<CourseSearchCondition>({
    disclosure: FALLBACK_DEFAULT_CONDITION.disclosure,
    sortBy: FALLBACK_DEFAULT_CONDITION.sortBy,
    sortOrder: FALLBACK_DEFAULT_CONDITION.sortOrder,
  });
  const [draftCondition, setDraftCondition] = useState<CourseSearchCondition>(FALLBACK_DEFAULT_CONDITION);
  const [sortOption, setSortOption] = useState<CourseSortOption>("name");
  const [sortOrder, setSortOrder] = useState<CourseSortOrder>("asc");
  const [isFilterExpanded, setIsFilterExpanded] = useState(false);

  const searchCondition = useMemo<CourseSearchCondition>(
    () => ({
      ...FALLBACK_DEFAULT_CONDITION,
      ...userCondition,
      academicYear:
        userCondition.academicYear ??
        defaultSemester?.academicYear ??
        FALLBACK_DEFAULT_CONDITION.academicYear,
      semester: userCondition.semester ?? defaultSemester?.semester ?? FALLBACK_DEFAULT_CONDITION.semester,
    }),
    [defaultSemester, userCondition],
  );

  const resolvedDefaultCondition = useMemo<CourseSearchCondition>(
    () => ({
      ...FALLBACK_DEFAULT_CONDITION,
      academicYear: defaultSemester?.academicYear ?? FALLBACK_DEFAULT_CONDITION.academicYear,
      semester: defaultSemester?.semester ?? FALLBACK_DEFAULT_CONDITION.semester,
    }),
    [defaultSemester],
  );
  const visibleDraftCondition = useMemo(
    () => resolveVisibleSearchCondition(draftCondition, resolvedDefaultCondition, FALLBACK_DEFAULT_CONDITION),
    [draftCondition, resolvedDefaultCondition],
  );

  const { data, isLoading, isFetching, error, fetchNextPage, hasNextPage, isFetchingNextPage } = useCourses(
    {
      ...searchCondition,
      sortBy: sortOption,
      sortOrder,
    },
    {
      enabled: !isSemesterLoading,
    },
  );

  const loadMoreCourses = useCallback(() => {
    void fetchNextPage({ cancelRefetch: false });
  }, [fetchNextPage]);

  const handleSearch = useCallback(
    (condition: CourseSearchCondition, source: "submit" | "reset" = "submit") => {
      if (source === "submit") {
        trackSearch(getActiveFilters(condition).activeFilters.length, !!condition.selectedSchedules?.length);
      }
      setUserCondition(condition);
      setDraftCondition(condition);
      setIsFilterExpanded(false);
    },
    [],
  );

  const handleSortOptionChange = useCallback((value: CourseSortOption) => {
    setSortOption(value);
    setSortOrder(getDefaultCourseSortOrder(value));
  }, []);

  const allCourses = useMemo(() => data?.pages.flatMap((page) => page.content) || [], [data]);

  const searchConditionKey = useMemo(
    () => JSON.stringify({ ...searchCondition, sortOption, sortOrder }),
    [searchCondition, sortOption, sortOrder],
  );

  const { activeFilters, activeFiltersCount } = useMemo(
    () => getActiveFilters(searchCondition),
    [searchCondition],
  );
  const clearSingleFilter = useCallback((patch: Partial<CourseSearchCondition>) => {
    setUserCondition((prev) => ({ ...prev, ...patch }));
    setDraftCondition((prev) => ({ ...prev, ...patch }));
  }, []);

  const resetAllFilters = useCallback(() => {
    setUserCondition(resolvedDefaultCondition);
    setDraftCondition(resolvedDefaultCondition);
    setSortOption(resolvedDefaultCondition.sortBy ?? "name");
    setSortOrder(resolvedDefaultCondition.sortOrder ?? "asc");
  }, [resolvedDefaultCondition]);

  const personal = { initialUser: verifiedUser ?? null, skipPersonalFetch };
  const searchTitle = searchCondition.keyword || searchCondition.name || searchCondition.professor;
  const searchBarProps = {
    ...personal,
    onSearch: handleSearch,
    onConditionChange: setDraftCondition,
    isLoading,
    initialCondition: visibleDraftCondition,
    defaultCondition: resolvedDefaultCondition,
  };
  const tableProps = {
    ...personal,
    courses: allCourses,
    surface: searchCondition.isWishedOnly ? ("wishlist" as const) : ("search" as const),
    unmaskPublicCourseInfo: !searchCondition.isWishedOnly && !searchCondition.selectedSchedules?.length,
    onLoadMore: isFetching ? undefined : loadMoreCourses,
    hasMore: hasNextPage,
    isFetchingNextPage,
  };
  return {
    searchTitle,
    searchBarProps,
    tableProps,
    isSemesterLoading,
    draftCondition: visibleDraftCondition,
    sortOption,
    sortOrder,
    setSortOrder,
    isFilterExpanded,
    setIsFilterExpanded,
    isLoading,
    error,
    handleSearch,
    handleSortOptionChange,
    searchConditionKey,
    activeFilters,
    activeFiltersCount,
    clearSingleFilter,
    resetAllFilters,
  };
}
