import { describe, it, expect, vi, beforeEach } from "vitest";
import { act, renderHook, waitFor } from "@testing-library/react";
import * as adminApi from "@/features/admin/api/admin.api";
import { toast } from "sonner";
import {
  useCrawlCourses,
  useCrawlCoursesByTarget,
  useSendTestNotification,
  useUpdateAdminCrawlTarget,
} from "./useAdminActions";
import { createQueryWrapper, createTestQueryClient } from "@/test/query-client";

vi.mock("@/features/admin/api/admin.api", () => ({
  crawlCourses: vi.fn(),
  crawlCoursesByTarget: vi.fn(),
  updateCrawlTarget: vi.fn(),
  sendTestNotification: vi.fn(),
}));

vi.mock("sonner", () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
  },
}));

describe("useAdminActions hooks", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("크롤링 성공 시 통계 쿼리를 무효화하고 성공 토스트를 노출한다", async () => {
    const mockedCrawlCourses = vi.mocked(adminApi.crawlCourses);
    mockedCrawlCourses.mockResolvedValue("크롤링 시작" as never);

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");
    const { result } = renderHook(() => useCrawlCourses(), { wrapper });

    act(() => {
      result.current.mutate();
    });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ["admin", "dashboard-snapshot"] });
    expect(toast.success).toHaveBeenCalledWith("크롤링 시작");
  });

  it("크롤링 실패 시 에러 토스트를 노출한다", async () => {
    const mockedCrawlCourses = vi.mocked(adminApi.crawlCourses);
    mockedCrawlCourses.mockRejectedValue({
      response: { data: { message: "크롤링 실패" } },
    });

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const { result } = renderHook(() => useCrawlCourses(), { wrapper });

    act(() => {
      result.current.mutate();
    });

    await waitFor(() => expect(result.current.isError).toBe(true));
    expect(toast.error).toHaveBeenCalledWith("크롤링 실패");
  });

  it("기본 크롤링이 이미 진행 중이면 성공 토스트나 갱신 없이 사유를 표시한다", async () => {
    const message = "이미 강의 수집이 진행 중입니다. 완료된 후 다시 시도해 주세요.";
    vi.mocked(adminApi.crawlCourses).mockRejectedValue({
      response: { status: 409, data: { code: "C006", message } },
    });
    const queryClient = createTestQueryClient();
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");
    const { result } = renderHook(() => useCrawlCourses(), { wrapper: createQueryWrapper(queryClient) });

    act(() => {
      result.current.mutate();
    });

    await waitFor(() => expect(toast.error).toHaveBeenCalledWith(message));
    expect(toast.success).not.toHaveBeenCalled();
    expect(invalidateSpy).not.toHaveBeenCalled();
  });

  it("특정 학기 크롤링이 생략되면 성공 토스트나 갱신 없이 사유를 표시한다", async () => {
    const message = "이미 강의 수집이 진행 중입니다. 완료된 후 다시 시도해 주세요.";
    vi.mocked(adminApi.crawlCoursesByTarget).mockRejectedValue({
      response: { status: 409, data: { code: "C006", message } },
    });
    const queryClient = createTestQueryClient();
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");
    const { result } = renderHook(() => useCrawlCoursesByTarget(), {
      wrapper: createQueryWrapper(queryClient),
    });

    act(() => {
      result.current.mutate({ year: "2026", semester: "U211600010" });
    });

    await waitFor(() => expect(toast.error).toHaveBeenCalledWith(message));
    expect(toast.success).not.toHaveBeenCalled();
    expect(invalidateSpy).not.toHaveBeenCalled();
  });

  it("테스트 알림 전송 성공 시 성공 토스트를 노출한다", async () => {
    const mockedSend = vi.mocked(adminApi.sendTestNotification);
    mockedSend.mockResolvedValue(undefined as never);

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const { result } = renderHook(() => useSendTestNotification(), { wrapper });

    act(() => {
      result.current.mutate();
    });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(toast.success).toHaveBeenCalledWith("테스트 알림이 성공적으로 전송되었습니다.");
  });

  it("기본 크롤링 타겟 저장 성공 시 관련 쿼리를 무효화하고 토스트를 노출한다", async () => {
    const mockedUpdateTarget = vi.mocked(adminApi.updateCrawlTarget);
    mockedUpdateTarget.mockResolvedValue({ year: "2026", semester: "U211600010" } as never);

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");
    const { result } = renderHook(() => useUpdateAdminCrawlTarget(), { wrapper });

    act(() => {
      result.current.mutate({ year: "2026", semester: "U211600010" });
    });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ["admin", "dashboard-snapshot"] });
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ["courses", "search-default-semester"] });
    expect(toast.success).toHaveBeenCalledWith("기본 크롤링 타겟을 저장했습니다.");
  });

  it("특정 타겟 크롤링 성공 시 통계 쿼리를 무효화하고 토스트를 노출한다", async () => {
    const mockedCrawlByTarget = vi.mocked(adminApi.crawlCoursesByTarget);
    mockedCrawlByTarget.mockResolvedValue("특정 타겟 크롤링 시작" as never);

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const invalidateSpy = vi.spyOn(queryClient, "invalidateQueries");
    const { result } = renderHook(() => useCrawlCoursesByTarget(), { wrapper });

    act(() => {
      result.current.mutate({ year: "2024", semester: "U211600025" });
    });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ["admin", "dashboard-snapshot"] });
    expect(toast.success).toHaveBeenCalledWith("특정 타겟 크롤링 시작");
  });
});
