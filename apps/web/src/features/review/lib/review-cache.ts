import { courseKeys } from "@/shared/api/query-keys";
import type { QueryClient, InfiniteData } from "@tanstack/react-query";
import type { Course, ReviewResponse, CourseSearchPageResponse } from "@/shared/types/api";
import { getReviewScopeKey } from "@/shared/lib/course";

export const reviewKey = (scope: string) => ["review", scope] as const;

type CourseInfiniteCache = InfiniteData<CourseSearchPageResponse>;

const updateCourseReviewStats = (course: Course, previousRating: number | null, nextRating: number) => {
  const currentCount = course.reviewCount ?? 0;
  const currentTotal = (course.averageRating ?? 0) * currentCount;
  const reviewCount = previousRating === null ? currentCount + 1 : currentCount;
  const nextTotal = currentTotal - (previousRating ?? 0) + nextRating;

  return {
    ...course,
    averageRating: reviewCount > 0 ? nextTotal / reviewCount : nextRating,
    reviewCount,
    isReviewed: true,
  };
};

const withReviewStats = (course: Course, updatedCourse: Course): Course => ({
  ...course,
  averageRating: updatedCourse.averageRating,
  reviewCount: updatedCourse.reviewCount,
  isReviewed: updatedCourse.isReviewed,
});

function isCourseList(current: unknown): current is CourseInfiniteCache {
  return (
    typeof current === "object" && current !== null && "pages" in current && Array.isArray(current.pages)
  );
}

const updateCourseLists = (cache: unknown, updatedCourse: Course) => {
  if (!isCourseList(cache)) return cache;
  const updatedScopeKey = getReviewScopeKey(updatedCourse);

  return {
    ...cache,
    pages: cache.pages.map((page) => ({
      ...page,
      content: page.content.map((course) =>
        getReviewScopeKey(course) === updatedScopeKey ? withReviewStats(course, updatedCourse) : course,
      ),
    })),
  };
};

const updateCourseDetailCaches = (queryClient: QueryClient, updatedCourse: Course) => {
  const updatedScopeKey = getReviewScopeKey(updatedCourse);

  queryClient
    .getQueriesData<Course>({ queryKey: courseKeys.details })
    .forEach(([queryKey, currentCourse]) => {
      if (!currentCourse || getReviewScopeKey(currentCourse) !== updatedScopeKey) {
        return;
      }

      queryClient.setQueryData(queryKey, withReviewStats(currentCourse, updatedCourse));
    });
};

export function saveReviewToCache(
  queryClient: QueryClient,
  reviewScopeKey: string,
  courseKey: string,
  response: ReviewResponse,
) {
  const previousReview = queryClient.getQueryData<ReviewResponse | null>(reviewKey(reviewScopeKey));
  const previousCourse = queryClient.getQueryData<Course>(courseKeys.detail(courseKey));

  queryClient.setQueryData(reviewKey(reviewScopeKey), response);

  if (previousCourse) {
    const updatedCourse = updateCourseReviewStats(
      previousCourse,
      previousReview?.rating ?? null,
      response.rating,
    );
    queryClient.setQueryData(courseKeys.detail(courseKey), updatedCourse);
    queryClient.setQueriesData({ queryKey: courseKeys.lists }, (current) =>
      updateCourseLists(current, updatedCourse),
    );
    updateCourseDetailCaches(queryClient, updatedCourse);
  }
}
