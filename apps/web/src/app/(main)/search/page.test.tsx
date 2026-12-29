import { initializeAnalytics } from "@/shared/analytics/ga-events";
import { act, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

import SearchPage from "./page";
import { COURSE_GUIDE_MODAL_STORAGE_KEY } from "@/features/course/components/course-guide-modal";
import type { CourseSearchCondition } from "@/shared/types/api";

const createLocalStorageMock = () => {
  const store = new Map<string, string>();

  return {
    getItem: (key: string) => store.get(key) ?? null,

    setItem: (key: string, value: string) => {
      store.set(key, value);
    },

    removeItem: (key: string) => {
      store.delete(key);
    },

    clear: () => {
      store.clear();
    },
  };
};

const { mockAuthState, mockCourseTable, mockUseCourses, mockSearchBar } = vi.hoisted(() => ({
  mockAuthState: {
    user: null as null | { id: number; email: string; name: string; role: string },
    isAuthenticated: false,
    isLoading: false,
  },
  mockCourseTable: vi.fn(),
  mockUseCourses: vi.fn(),
  mockSearchBar: vi.fn(),
}));

vi.mock("@/features/course/hooks/useCourses", () => ({
  useCourses: (...args: unknown[]) => mockUseCourses(...args),

  useSearchDefaultSemester: () => ({
    data: { academicYear: "2027", semester: "U211600010" },
    isLoading: false,
  }),
}));

vi.mock("@/features/auth/store/useAuthStore", () => ({
  useAuthStore: (selector: (state: typeof mockAuthState) => unknown) => selector(mockAuthState),
}));

vi.mock("@/features/course/components/course-search-bar", () => ({
  CourseSearchBar: (props: unknown) => {
    mockSearchBar(props);
    return <div data-testid="course-search-bar" />;
  },
}));

vi.mock("@/features/course/components/course-table", () => ({
  CourseTable: (props: unknown) => {
    mockCourseTable(props);
    return <div data-testid="course-table" />;
  },
}));

vi.mock("@/features/course/components/course-table-skeleton", () => ({
  CourseTableSkeleton: () => <div data-testid="course-table-skeleton" />,
}));

describe("SearchPage", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockAuthState.user = null;
    mockAuthState.isAuthenticated = false;
    mockAuthState.isLoading = false;
    Object.defineProperty(window, "localStorage", {
      value: createLocalStorageMock(),
      configurable: true,
    });
    window.localStorage.setItem(COURSE_GUIDE_MODAL_STORAGE_KEY, "seen");
    mockUseCourses.mockReturnValue({
      data: { pages: [{ content: [] }] },
      isLoading: false,
      error: null,
      fetchNextPage: vi.fn(),
      hasNextPage: false,
      isFetchingNextPage: false,
    });
  });

  it("서버의 기본 학년도와 학기를 검색과 필터에 함께 적용한다", () => {
    render(<SearchPage />);

    const target = { academicYear: "2027", semester: "U211600010" };
    expect(mockUseCourses.mock.lastCall?.[0]).toMatchObject(target);
    expect(mockSearchBar.mock.lastCall?.[0].initialCondition).toMatchObject(target);
  });

  it("직접 제출한 조건만 집계하고 입력값과 초안 변경을 제외한다", () => {
    window.dataLayer = [];
    initializeAnalytics("G-LOCALTEST");
    render(<SearchPage />);
    const condition = {
      keyword: "secret",
      professor: "private",
      selectedSchedules: [{ dayOfWeek: "월", startTime: "09:00", endTime: "10:00" }],
    };
    act(() => mockSearchBar.mock.lastCall?.[0].onConditionChange(condition));
    act(() => mockSearchBar.mock.lastCall?.[0].onSearch({}, "reset"));
    expect(window.dataLayer).toEqual([]);
    act(() => mockSearchBar.mock.lastCall?.[0].onSearch(condition));
    expect(window.dataLayer).toHaveLength(1);
    expect(window.dataLayer[0]).toEqual([
      "event",
      "course_search_submit",
      expect.objectContaining({ filter_count: 3, has_free_time_filter: true }),
    ]);
    expect(JSON.stringify(window.dataLayer)).not.toMatch(/secret|private/);
  });

  it.each([
    { condition: { isWishedOnly: true }, label: "찜" },
    {
      condition: { selectedSchedules: [{ dayOfWeek: "월", startTime: "09:00", endTime: "10:00" }] },
      label: "개인 공강",
    },
  ])("$label 필터는 공개 강의 예외를 끄고 초기화 시 복구한다", ({ condition }) => {
    render(<SearchPage />);
    expect(mockCourseTable.mock.lastCall?.[0].unmaskPublicCourseInfo).toBe(true);
    act(() => mockSearchBar.mock.lastCall?.[0].onSearch(condition as CourseSearchCondition));
    expect(mockCourseTable.mock.lastCall?.[0].unmaskPublicCourseInfo).toBe(false);
    act(() => mockSearchBar.mock.lastCall?.[0].onSearch({}));
    expect(mockCourseTable.mock.lastCall?.[0].unmaskPublicCourseInfo).toBe(true);
  });

  it("정렬 기준과 정렬 방향 버튼에 이름을 제공한다", () => {
    render(<SearchPage />);

    expect(screen.getByRole("combobox", { name: "정렬 기준" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "정렬 방향 오름차순" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "사용법" })).toBeInTheDocument();
  });

  it("캐시된 검색 결과를 다시 조회하는 동안 페이지 추가를 멈추고 완료하면 재개한다", () => {
    const fetchNextPage = vi.fn();
    const query = {
      data: { pages: [{ content: [] }] },
      isLoading: false,
      error: null,
      fetchNextPage,
      hasNextPage: true,
      isFetchingNextPage: false,
    };
    mockUseCourses.mockReturnValue({ ...query, isFetching: true });

    const { rerender } = render(<SearchPage />);
    expect(mockCourseTable.mock.lastCall?.[0].onLoadMore).toBeUndefined();

    mockUseCourses.mockReturnValue({ ...query, isFetching: false });
    rerender(<SearchPage />);
    act(() => mockCourseTable.mock.lastCall?.[0].onLoadMore());

    expect(fetchNextPage).toHaveBeenCalledExactlyOnceWith({ cancelRefetch: false });
  });

  it("검색 페이지는 전역 인증 상태의 사용자를 공통 기준으로 사용한다", () => {
    mockAuthState.user = {
      id: 1,
      email: "user@test.com",
      name: "사용자",
      role: "USER",
    };
    mockAuthState.isAuthenticated = true;

    render(<SearchPage />);

    expect(mockCourseTable).toHaveBeenCalledWith(
      expect.objectContaining({
        initialUser: mockAuthState.user,
        skipPersonalFetch: false,
      }),
    );
  });

  it("복원된 미검증 사용자는 개인화 요청의 사용자 근거로 전달하지 않는다", () => {
    mockAuthState.user = {
      id: 1,
      email: "restored@test.com",
      name: "복원 사용자",
      role: "USER",
    };
    mockAuthState.isAuthenticated = false;

    render(<SearchPage />);

    expect(mockCourseTable).toHaveBeenCalledWith(
      expect.objectContaining({
        initialUser: null,
        skipPersonalFetch: true,
      }),
    );
  });

  it("모바일 검색어를 로컬에서 편집하고 전체 초기화와 동기화한다", async () => {
    const user = userEvent.setup();
    render(<SearchPage />);

    const getKeywordInput = () => screen.getByRole("searchbox", { name: "강의명" });
    await user.type(getKeywordInput(), "자료구조");
    await user.click(screen.getByRole("button", { name: "검색" }));

    expect(getKeywordInput()).toHaveValue("자료구조");
    await user.clear(getKeywordInput());
    await user.type(getKeywordInput(), "미적분");
    await user.click(screen.getByRole("button", { name: "초기화" }));

    expect(getKeywordInput()).toHaveValue("");
  });
});
