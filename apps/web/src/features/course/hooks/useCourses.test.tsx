import { describe, it, expect, vi, beforeEach } from "vitest";
import { act, renderHook, waitFor } from "@testing-library/react";
import * as courseApi from "@/features/course/api/course.api";
import { useAuthStore } from "@/features/auth/store/useAuthStore";
import { useCourseDetail, useCourses } from "./useCourses";
import { createQueryWrapper, createTestQueryClient } from "@/test/query-client";
import type { Course, SliceResponse } from "@/shared/types/api";

vi.mock("@/features/course/api/course.api", () => ({
  searchCourses: vi.fn(),
  getCourseDetail: vi.fn(),
}));

describe("useCourses hooks", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    useAuthStore.getState().logout();
  });

  const course: Course = {
    courseKey: "CSE-101",
    subjectCode: "CSE101",
    name: "자료구조",
    classNumber: "01",
    totalSeats: 40,
    currentSeats: 33,
    professorName: "김교수",
  };
  const normalized = { capacity: 40, current: 33, available: 7, professor: "김교수" };
  const sort = { empty: true, sorted: false, unsorted: true };
  const page: SliceResponse<Course> = {
    content: [course],
    last: true,
    first: true,
    number: 0,
    size: 30,
    numberOfElements: 1,
    empty: false,
    sort,
    pageable: { pageNumber: 0, pageSize: 30, sort, offset: 0, paged: true, unpaged: false },
  };
  const condition = { name: "자료" };

  it("다음 페이지를 순서대로 요청하고 마지막 페이지에서 멈춘다", async () => {
    vi.mocked(courseApi.searchCourses)
      .mockResolvedValueOnce({ ...page, last: false })
      .mockResolvedValueOnce({ ...page, first: false, number: 1 });
    const wrapper = createQueryWrapper(createTestQueryClient());
    const { result } = renderHook(() => useCourses(condition), { wrapper });

    await waitFor(() => expect(result.current.hasNextPage).toBe(true));
    await act(async () => {
      await result.current.fetchNextPage();
    });

    await waitFor(() => expect(result.current.hasNextPage).toBe(false));
    expect(courseApi.searchCourses).toHaveBeenNthCalledWith(1, condition, 0);
    expect(courseApi.searchCourses).toHaveBeenNthCalledWith(2, condition, 1);
  });

  it("같은 공개 검색에 바로 돌아오면 정규화된 결과를 재사용한다", async () => {
    vi.mocked(courseApi.searchCourses).mockResolvedValue(page);
    const wrapper = createQueryWrapper(createTestQueryClient());
    const first = renderHook(() => useCourses(condition), { wrapper });
    await waitFor(() => expect(first.result.current.isSuccess).toBe(true));
    first.unmount();

    const second = renderHook(() => useCourses({ ...condition }), { wrapper });
    expect(second.result.current.data?.pages[0].content[0]).toMatchObject(normalized);
    expect(courseApi.searchCourses).toHaveBeenCalledTimes(1);
  });

  it("공개 강의 초기값을 사용해도 인증 후 개인 리뷰 여부를 새로 조회한다", async () => {
    vi.mocked(courseApi.getCourseDetail).mockResolvedValue({ ...course, isReviewed: true });
    const client = createTestQueryClient();
    client.setDefaultOptions({ queries: { retry: false, staleTime: 60_000 } });
    const { result } = renderHook(
      () => useCourseDetail(course.courseKey, { data: course, updatedAt: Date.now() }),
      {
        wrapper: createQueryWrapper(client),
      },
    );
    expect(result.current.data?.isReviewed).toBe(false);
    expect(courseApi.getCourseDetail).not.toHaveBeenCalled();

    act(() =>
      useAuthStore.getState().setUser({
        id: 7,
        name: "사용자",
        email: "course@example.invalid",
        role: "USER",
        onboardingCompleted: true,
        emailEnabled: true,
        webPushEnabled: false,
        discordEnabled: false,
      }),
    );

    await waitFor(() => expect(result.current.data?.isReviewed).toBe(true));
    expect(result.current.data).toMatchObject(normalized);
    expect(courseApi.getCourseDetail).toHaveBeenCalledExactlyOnceWith(course.courseKey);
    expect(client.getQueryData<Course>(["public-course-detail", course.courseKey])?.isReviewed).toBe(false);
  });

  it("초기 페이지가 있으면 첫 검색 요청 없이 정규화된 결과를 제공한다", () => {
    const wrapper = createQueryWrapper(createTestQueryClient());
    const { result } = renderHook(() => useCourses(condition, { initialPage: page }), { wrapper });

    expect(courseApi.searchCourses).not.toHaveBeenCalled();
    expect(result.current.data?.pages[0].content[0]).toMatchObject(normalized);
  });
});
