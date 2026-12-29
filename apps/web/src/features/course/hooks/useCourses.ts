import { courseKeys } from "@/shared/api/query-keys";
import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import * as courseApi from "@/features/course/api/course.api";
import type {
  CourseSearchCondition,
  Course,
  SearchDefaultSemesterResponse,
  CourseSearchPageResponse,
} from "@/shared/types/api";
import { normalizeCourse } from "@/shared/lib/course";
import { useAuthStore } from "@/features/auth/store/useAuthStore";
import type { PublicPageData } from "@/shared/lib/public-metadata";

const COURSE_SEARCH_STALE_TIME_MS = 60_000;
const INITIAL_COURSE_SEARCH_STALE_TIME_MS = 5 * 60 * 1000;

export const useCourses = (
  condition: CourseSearchCondition,
  options?: {
    enabled?: boolean;
    initialPage?: CourseSearchPageResponse;
  },
) => {
  const userId = useAuthStore((state) => (state.isAuthenticated ? state.user?.id : undefined));
  const initialPage = options?.initialPage;
  const publicStaleTime = initialPage ? INITIAL_COURSE_SEARCH_STALE_TIME_MS : COURSE_SEARCH_STALE_TIME_MS;

  return useInfiniteQuery({
    queryKey: courseKeys.search(condition, userId),
    enabled: (options?.enabled ?? true) && (!condition.isWishedOnly || userId !== undefined),
    queryFn: async ({ pageParam = 0 }) => {
      const page = await courseApi.searchCourses(condition, pageParam);
      return {
        content: ("content" in page ? page.content : Array.isArray(page) ? page : []).map(normalizeCourse),
        last: "last" in page ? page.last : true,
        number: "number" in page ? page.number : pageParam,
      };
    },
    initialData: initialPage
      ? { pages: [{ ...initialPage, content: initialPage.content.map(normalizeCourse) }], pageParams: [0] }
      : undefined,
    getNextPageParam: (page) => (page.last ? undefined : page.number + 1),
    initialPageParam: 0,
    staleTime: condition.isWishedOnly ? 0 : publicStaleTime,
  });
};

export const useCourseDetail = (courseKey: string, initialPublicCourse?: PublicPageData<Course> | null) => {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const hasCheckedSession = useAuthStore((state) => state.hasCheckedSession);
  const publicSeed =
    !isAuthenticated && initialPublicCourse?.data.courseKey === courseKey ? initialPublicCourse : undefined;

  return useQuery({
    queryKey: publicSeed ? courseKeys.publicDetail(courseKey) : courseKeys.detail(courseKey),
    queryFn: async () => {
      const course = await courseApi.getCourseDetail(courseKey);
      if (!course) return null;

      return normalizeCourse(publicSeed ? { ...course, isReviewed: false } : course);
    },
    initialData: publicSeed && normalizeCourse({ ...publicSeed.data, isReviewed: false }),
    initialDataUpdatedAt: publicSeed?.updatedAt,
    enabled: !!courseKey && (!publicSeed || hasCheckedSession),
  });
};

export const useSearchDefaultSemester = () => {
  return useQuery<SearchDefaultSemesterResponse>({
    queryKey: courseKeys.defaultSemester,
    queryFn: () => courseApi.getSearchDefaultSemester(),
    staleTime: 1000 * 60 * 60,
  });
};
