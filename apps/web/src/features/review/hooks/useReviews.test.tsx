import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import * as reviewApi from "@/features/review/api/review.api";
import { getReviewScopeKey, normalizeCourse } from "@/shared/lib/course";
import type { Course, EmojiReviewResponse, ReviewResponse } from "@/shared/types/api";
import { createQueryWrapper, createTestQueryClient } from "@/test/query-client";
import { useCourseEmojis, useReviews, useToggleCourseEmoji } from "./useReviews";

vi.mock("@/features/review/api/review.api", () => ({
  getReviews: vi.fn(),
  getCourseEmojis: vi.fn(),
  toggleCourseEmoji: vi.fn(),
}));

describe("강의 리뷰 훅", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  const COURSE_KEY = "TEST-COURSE";
  const DIFFERENT_SCOPE_COURSE_KEY = "TEST-COURSE-OTHER";

  const MOCK_COURSE: Course = {
    courseKey: COURSE_KEY,
    subjectCode: "CSE101",
    professor: "김교수",
    name: "자료구조",
    classNumber: "01",
    academicYear: "2026",
    semester: "U211600010",
    capacity: 30,
    current: 20,
    available: 10,
    classTime: "월 1,2",
    schedules: [{ dayOfWeek: "MONDAY", startTime: "09:00", endTime: "11:00" }],
    averageRating: 4,
    reviewCount: 10,
    isReviewed: false,
  };

  const DIFFERENT_SCOPE_COURSE: Course = {
    ...MOCK_COURSE,
    courseKey: DIFFERENT_SCOPE_COURSE_KEY,
    subjectCode: "CSE102",
    professor: "다른교수",
    averageRating: 2,
    reviewCount: 3,
  };

  const REVIEW_SCOPE_KEY = getReviewScopeKey(MOCK_COURSE);

  it("교수 미지정 값은 강의별로, 외부교원N은 교수별로 리뷰 키를 사용한다", () => {
    const rawCourse = {
      courseKey: COURSE_KEY,
      subjectCode: "CSE101",
      professor: "",
    } as Course;

    const normalizedCourse = normalizeCourse({
      courseKey: COURSE_KEY,
      subjectCode: "CSE101",
    });

    expect(getReviewScopeKey(rawCourse)).toBe(`course:${COURSE_KEY}`);
    expect(getReviewScopeKey(normalizedCourse)).toBe(`course:${COURSE_KEY}`);
    expect(getReviewScopeKey({ courseKey: COURSE_KEY, subjectCode: "CSE101", professor: "외부교원1" })).toBe(
      "CSE101::외부교원1",
    );
  });

  const MOCK_REVIEW: ReviewResponse = {
    id: 1,
    courseKey: COURSE_KEY,
    rating: 5,
    likeCount: 2,
    dislikeCount: 0,
    isMine: true,
    createdAt: "2024-03-07T00:00:00",
    updatedAt: "2024-03-07T00:00:00",
  };

  const MOCK_EMOJIS: EmojiReviewResponse[] = [
    { emoji: "👍", count: 3, isMine: true },
    { emoji: "😂", count: 1, isMine: false },
  ];

  it("첫 번째 리뷰가 타인의 리뷰면 내 리뷰로 반환하지 않는다", async () => {
    vi.mocked(reviewApi.getReviews).mockResolvedValue({
      content: [{ ...MOCK_REVIEW, isMine: false }],
      last: true,
      number: 0,
    } as Awaited<ReturnType<typeof reviewApi.getReviews>>);

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const { result } = renderHook(() => useReviews(REVIEW_SCOPE_KEY, COURSE_KEY), { wrapper });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data).toBeNull();
  });

  it("이모지 토글 성공 후 같은 scope만 서버 기준 통계로 재조회한다", async () => {
    const differentScopeKey = getReviewScopeKey(DIFFERENT_SCOPE_COURSE);
    const authoritativeEmojis = [
      { emoji: "👍", count: 4, isMine: true },
      { emoji: "😂", count: 3, isMine: true },
    ];
    const fetchCounts = new Map<string, number>();

    vi.mocked(reviewApi.getCourseEmojis).mockImplementation(async (courseKey) => {
      fetchCounts.set(courseKey, (fetchCounts.get(courseKey) ?? 0) + 1);
      const data =
        courseKey === COURSE_KEY
          ? fetchCounts.get(courseKey) === 1
            ? MOCK_EMOJIS
            : authoritativeEmojis
          : [{ emoji: "🥹", count: 7, isMine: false }];

      return data as Awaited<ReturnType<typeof reviewApi.getCourseEmojis>>;
    });
    vi.mocked(reviewApi.toggleCourseEmoji).mockResolvedValue(
      undefined as Awaited<ReturnType<typeof reviewApi.toggleCourseEmoji>>,
    );

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const { result } = renderHook(
      () => ({
        emojis: useCourseEmojis(REVIEW_SCOPE_KEY, COURSE_KEY),
        differentScopeEmojis: useCourseEmojis(differentScopeKey, DIFFERENT_SCOPE_COURSE_KEY),
        toggle: useToggleCourseEmoji(REVIEW_SCOPE_KEY, COURSE_KEY),
      }),
      { wrapper },
    );

    await waitFor(() => {
      expect(result.current.emojis.isSuccess).toBe(true);
      expect(result.current.differentScopeEmojis.isSuccess).toBe(true);
    });

    await act(async () => {
      await result.current.toggle.mutateAsync("😂");
    });

    expect(reviewApi.toggleCourseEmoji).toHaveBeenCalledWith(COURSE_KEY, "😂");
    await waitFor(() => expect(fetchCounts.get(COURSE_KEY)).toBe(2));
    expect(fetchCounts.get(DIFFERENT_SCOPE_COURSE_KEY)).toBe(1);
    expect(queryClient.getQueryData(["course-emojis", REVIEW_SCOPE_KEY])).toEqual(authoritativeEmojis);
  });

  it("이모지 토글은 서버 기준 재조회가 끝날 때까지 완료되지 않는다", async () => {
    const authoritativeEmojis = [
      { emoji: "👍", count: 3, isMine: true },
      { emoji: "😂", count: 2, isMine: true },
    ];
    let resolveRefetch!: (value: Awaited<ReturnType<typeof reviewApi.getCourseEmojis>>) => void;
    const pendingRefetch = new Promise<Awaited<ReturnType<typeof reviewApi.getCourseEmojis>>>((resolve) => {
      resolveRefetch = resolve;
    });

    vi.mocked(reviewApi.getCourseEmojis)
      .mockResolvedValueOnce(MOCK_EMOJIS as Awaited<ReturnType<typeof reviewApi.getCourseEmojis>>)
      .mockReturnValueOnce(pendingRefetch);
    vi.mocked(reviewApi.toggleCourseEmoji).mockResolvedValue(
      undefined as Awaited<ReturnType<typeof reviewApi.toggleCourseEmoji>>,
    );

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const { result } = renderHook(
      () => ({
        emojis: useCourseEmojis(REVIEW_SCOPE_KEY, COURSE_KEY),
        toggle: useToggleCourseEmoji(REVIEW_SCOPE_KEY, COURSE_KEY),
      }),
      { wrapper },
    );

    await waitFor(() => expect(result.current.emojis.isSuccess).toBe(true));

    let togglePromise!: Promise<Awaited<ReturnType<typeof reviewApi.toggleCourseEmoji>>>;
    act(() => {
      togglePromise = result.current.toggle.mutateAsync("😂");
    });

    await waitFor(() => expect(reviewApi.getCourseEmojis).toHaveBeenCalledTimes(2));
    expect(result.current.toggle.isPending).toBe(true);

    resolveRefetch(authoritativeEmojis as Awaited<ReturnType<typeof reviewApi.getCourseEmojis>>);

    await act(async () => {
      await togglePromise;
    });

    await waitFor(() => expect(result.current.toggle.isPending).toBe(false));
    expect(queryClient.getQueryData(["course-emojis", REVIEW_SCOPE_KEY])).toEqual(authoritativeEmojis);
  });

  it("이모지 토글 실패 후 rollback에 머물지 않고 서버 기준 통계로 재조회한다", async () => {
    const authoritativeEmojis = [
      { emoji: "👍", count: 5, isMine: true },
      { emoji: "😂", count: 2, isMine: true },
    ];

    vi.mocked(reviewApi.getCourseEmojis)
      .mockResolvedValueOnce(MOCK_EMOJIS as Awaited<ReturnType<typeof reviewApi.getCourseEmojis>>)
      .mockResolvedValue(authoritativeEmojis as Awaited<ReturnType<typeof reviewApi.getCourseEmojis>>);
    vi.mocked(reviewApi.toggleCourseEmoji).mockRejectedValue(new Error("응답 유실"));

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const { result } = renderHook(
      () => ({
        emojis: useCourseEmojis(REVIEW_SCOPE_KEY, COURSE_KEY),
        toggle: useToggleCourseEmoji(REVIEW_SCOPE_KEY, COURSE_KEY),
      }),
      { wrapper },
    );

    await waitFor(() => expect(result.current.emojis.isSuccess).toBe(true));

    await act(async () => {
      await expect(result.current.toggle.mutateAsync("😂")).rejects.toThrow("응답 유실");
    });

    await waitFor(() => expect(reviewApi.getCourseEmojis).toHaveBeenCalledTimes(2));
    expect(queryClient.getQueryData(["course-emojis", REVIEW_SCOPE_KEY])).toEqual(authoritativeEmojis);
  });

  it("이모지 토글 시 캐시를 즉시 반영하고 0개가 되면 제거한다", async () => {
    vi.mocked(reviewApi.toggleCourseEmoji).mockResolvedValue(
      undefined as Awaited<ReturnType<typeof reviewApi.toggleCourseEmoji>>,
    );

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    queryClient.setQueryData(
      ["course-emojis", REVIEW_SCOPE_KEY],
      [
        { emoji: "👍", count: 3, isMine: true },
        { emoji: "😂", count: 1, isMine: false },
        { emoji: "🥹", count: 1, isMine: true },
      ],
    );

    const { result } = renderHook(() => useToggleCourseEmoji(REVIEW_SCOPE_KEY, COURSE_KEY), { wrapper });

    await act(async () => {
      await result.current.mutateAsync("😂");
    });

    expect(queryClient.getQueryData(["course-emojis", REVIEW_SCOPE_KEY])).toEqual([
      { emoji: "👍", count: 3, isMine: true },
      { emoji: "😂", count: 2, isMine: true },
      { emoji: "🥹", count: 1, isMine: true },
    ]);

    await act(async () => {
      await result.current.mutateAsync("🥹");
    });

    expect(queryClient.getQueryData(["course-emojis", REVIEW_SCOPE_KEY])).toEqual([
      { emoji: "👍", count: 3, isMine: true },
      { emoji: "😂", count: 2, isMine: true },
    ]);
  });
});
