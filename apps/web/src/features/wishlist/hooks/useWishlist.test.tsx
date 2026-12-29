import { describe, it, expect, vi, beforeEach } from "vitest";
import { act, renderHook, waitFor } from "@testing-library/react";
import * as wishlistApi from "@/features/wishlist/api/wishlist.api";
import { useUser } from "@/features/user/hooks/useUser";
import { toast } from "sonner";
import { useSetWishlist, useWishlist } from "./useWishlist";
import { createQueryWrapper, createTestQueryClient } from "@/test/query-client";
import type { WishlistResponse } from "@/shared/types/api";

vi.mock("@/features/wishlist/api/wishlist.api", () => ({
  getMyWishlist: vi.fn(),
  setWishlist: vi.fn(),
}));

vi.mock("@/features/user/hooks/useUser", () => ({
  useUser: vi.fn(),
}));

const authSession = vi.hoisted(() => ({ isAuthenticated: true, sessionVersion: 1 }));

vi.mock("@/features/auth/store/useAuthStore", () => ({
  useAuthStore: Object.assign((selector: (state: typeof authSession) => unknown) => selector(authSession), {
    getState: () => authSession,
  }),
}));

vi.mock("sonner", () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
  },
}));

describe("useWishlist hooks", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    authSession.sessionVersion = 1;
  });

  it("로그인 사용자일 때 찜 목록을 조회한다", async () => {
    vi.mocked(useUser).mockReturnValue({ data: { id: 1 } } as never);
    vi.mocked(wishlistApi.getMyWishlist).mockResolvedValue([
      {
        id: 1,
        userId: 1,
        courseKey: "CSE-101",
        courseName: "자료구조",
        professor: "김교수",
        classification: "전공",
        credits: "3",
        classTime: "월 09:00-10:15",
        capacity: 40,
        current: 30,
        available: 10,
        subjectCode: "CSE101",
        classNumber: "01",
        createdAt: "2026-01-01T00:00:00",
      },
    ] as never);

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const { result } = renderHook(() => useWishlist(), { wrapper });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data).toHaveLength(1);
    expect(wishlistApi.getMyWishlist).toHaveBeenCalledTimes(1);
  });

  it("인증 스토어가 인증된 상태면 사용자 쿼리 데이터 없이 찜 목록을 조회한다", async () => {
    vi.mocked(useUser).mockReturnValue({ data: null } as never);
    vi.mocked(wishlistApi.getMyWishlist).mockResolvedValue([] as never);

    const queryClient = createTestQueryClient();
    const wrapper = createQueryWrapper(queryClient);
    const { result } = renderHook(() => useWishlist(), { wrapper });

    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data).toEqual([]);
    expect(wishlistApi.getMyWishlist).toHaveBeenCalledTimes(1);
  });

  it("같은 강의의 중복 요청만 차단하고 다른 강의의 대기 상태는 독립적으로 유지한다", async () => {
    const existing = { courseKey: "EXISTING" } as WishlistResponse;
    const queryClient = createTestQueryClient();
    queryClient.setQueryData(["wishlist", 1], [existing]);
    const invalidate = vi.spyOn(queryClient, "invalidateQueries");
    const wrapper = createQueryWrapper(queryClient);
    const first = renderHook(() => useSetWishlist(), { wrapper });
    const second = renderHook(() => useSetWishlist(), { wrapper });
    const failed = Promise.withResolvers<WishlistResponse | null>();
    const succeeded = Promise.withResolvers<WishlistResponse | null>();
    vi.mocked(wishlistApi.setWishlist)
      .mockReturnValueOnce(failed.promise)
      .mockReturnValueOnce(succeeded.promise);

    act(() => {
      first.result.current.mutate({ courseKey: "EXISTING", wished: false });
      second.result.current.mutate({ courseKey: "EXISTING", wished: false });
      second.result.current.mutate({ courseKey: "NEW", wished: true });
    });

    await waitFor(() =>
      expect(first.result.current.pendingWishlist).toEqual(
        new Map([
          ["EXISTING", false],
          ["NEW", true],
        ]),
      ),
    );
    expect(second.result.current.pendingWishlist).toEqual(first.result.current.pendingWishlist);
    expect(wishlistApi.setWishlist).toHaveBeenCalledTimes(2);
    expect(wishlistApi.setWishlist).toHaveBeenNthCalledWith(1, "EXISTING", false);
    expect(wishlistApi.setWishlist).toHaveBeenNthCalledWith(2, "NEW", true);
    expect(queryClient.getQueryData(["wishlist", 1])).toEqual([existing]);

    failed.reject({ response: { data: { message: "좋아요 변경 실패" } } });
    await waitFor(() => expect(first.result.current.pendingWishlist).toEqual(new Map([["NEW", true]])));
    expect(toast.error).toHaveBeenCalledWith("좋아요 변경 실패");
    expect(queryClient.getQueryData(["wishlist", 1])).toEqual([existing]);

    const added = { id: 2, courseKey: "NEW" } as WishlistResponse;
    succeeded.resolve(added);
    await waitFor(() => expect(first.result.current.pendingWishlist.size).toBe(0));
    expect(toast.success).toHaveBeenCalledWith("좋아요 목록이 업데이트되었습니다.");
    expect(invalidate).toHaveBeenCalledTimes(2);
    expect(queryClient.getQueryData(["wishlist", 1])).toEqual([added, existing]);
  });

  it("쓰기 성공 후 재조회가 실패해도 추가와 해제의 확정 상태를 유지한다", async () => {
    const saved = { id: 15, courseKey: "CSE-101", courseName: "자료구조" } as WishlistResponse;
    const queryClient = createTestQueryClient();
    vi.mocked(wishlistApi.getMyWishlist).mockResolvedValueOnce([]).mockRejectedValue(new Error("GET failed"));
    vi.mocked(wishlistApi.setWishlist).mockResolvedValueOnce(saved).mockResolvedValueOnce(null);
    const { result } = renderHook(() => ({ list: useWishlist(), change: useSetWishlist() }), {
      wrapper: createQueryWrapper(queryClient),
    });
    await waitFor(() => expect(result.current.list.data).toEqual([]));

    act(() => result.current.change.mutate({ courseKey: "cse-101", wished: true }));
    await waitFor(() => {
      expect(result.current.list.isRefetchError).toBe(true);
      expect(result.current.change.pendingWishlist.size).toBe(0);
      expect(result.current.list.data).toEqual([saved]);
    });

    act(() => result.current.change.mutate({ courseKey: "CSE-101", wished: false }));
    await waitFor(() => {
      expect(wishlistApi.setWishlist).toHaveBeenLastCalledWith("CSE-101", false);
      expect(result.current.change.pendingWishlist.size).toBe(0);
      expect(result.current.list.data).toEqual([]);
    });
  });

  it("저장 직후 재조회가 대기 중이어도 같은 강의를 바로 해제할 수 있다", async () => {
    const saved = { id: 15, courseKey: "CSE-101" } as WishlistResponse;
    const refresh = Promise.withResolvers<WishlistResponse[]>();
    vi.mocked(wishlistApi.getMyWishlist)
      .mockResolvedValueOnce([])
      .mockReturnValueOnce(refresh.promise)
      .mockResolvedValueOnce([]);
    vi.mocked(wishlistApi.setWishlist).mockResolvedValueOnce(saved).mockResolvedValueOnce(null);
    const { result } = renderHook(() => ({ list: useWishlist(), change: useSetWishlist() }), {
      wrapper: createQueryWrapper(createTestQueryClient()),
    });
    await waitFor(() => expect(result.current.list.data).toEqual([]));

    act(() => result.current.change.mutate({ courseKey: "CSE-101", wished: true }));
    await waitFor(() => {
      expect(result.current.list.isFetching).toBe(true);
      expect(result.current.change.pendingWishlist.size).toBe(0);
      expect(result.current.list.data).toEqual([saved]);
    });
    act(() => result.current.change.mutate({ courseKey: "CSE-101", wished: false }));
    await waitFor(() => expect(result.current.list.data).toEqual([]));
    await act(async () => {
      refresh.resolve([saved]);
    });
    expect(result.current.list.data).toEqual([]);
  });

  it("다른 강의 쓰기가 이전 재조회 응답을 취소해도 두 강의의 확정 상태를 보존한다", async () => {
    const first = { id: 1, courseKey: "A" } as WishlistResponse;
    const second = { id: 2, courseKey: "B" } as WishlistResponse;
    const stale = Promise.withResolvers<WishlistResponse[]>();
    const secondWrite = Promise.withResolvers<WishlistResponse>();
    vi.mocked(wishlistApi.getMyWishlist)
      .mockResolvedValueOnce([])
      .mockReturnValueOnce(stale.promise)
      .mockRejectedValue(new Error("GET failed"));
    vi.mocked(wishlistApi.setWishlist).mockResolvedValueOnce(first).mockReturnValueOnce(secondWrite.promise);
    const { result } = renderHook(() => ({ list: useWishlist(), change: useSetWishlist() }), {
      wrapper: createQueryWrapper(createTestQueryClient()),
    });
    await waitFor(() => expect(result.current.list.data).toEqual([]));

    act(() => {
      result.current.change.mutate({ courseKey: "A", wished: true });
      result.current.change.mutate({ courseKey: "B", wished: true });
    });
    await waitFor(() => expect(wishlistApi.getMyWishlist).toHaveBeenCalledTimes(2));
    const obsoleteSignal = vi.mocked(wishlistApi.getMyWishlist).mock.calls[1][0];
    secondWrite.resolve(second);
    await waitFor(() => expect(obsoleteSignal?.aborted).toBe(true));
    await act(async () => {
      stale.resolve([first]);
    });
    await waitFor(() => {
      expect(result.current.change.pendingWishlist.size).toBe(0);
      expect(result.current.list.data).toEqual([second, first]);
    });
  });

  it("세션이 바뀌면 기존 목록과 진행 중 요청이 새 세션에 반영되지 않는다", async () => {
    const oldItem = { id: 1, courseKey: "A" } as WishlistResponse;
    const newItem = { id: 2, courseKey: "B" } as WishlistResponse;
    const pending = Promise.withResolvers<WishlistResponse>();
    const queryClient = createTestQueryClient();
    queryClient.setQueryData(["wishlist", 1], []);
    vi.mocked(wishlistApi.getMyWishlist).mockResolvedValueOnce([newItem]);
    vi.mocked(wishlistApi.setWishlist).mockReturnValueOnce(pending.promise);
    const { result, rerender } = renderHook(() => ({ list: useWishlist(false), change: useSetWishlist() }), {
      wrapper: createQueryWrapper(queryClient),
    });
    act(() => result.current.change.mutate({ courseKey: "A", wished: true }));
    await waitFor(() => expect(result.current.change.pendingWishlist.has("A")).toBe(true));

    authSession.sessionVersion = 2;
    queryClient.setQueryData(["wishlist", 2], [newItem]);
    rerender();
    await waitFor(() => expect(result.current.change.pendingWishlist.size).toBe(0));
    await act(async () => {
      pending.resolve(oldItem);
    });
    await waitFor(() => expect(result.current.change.isSuccess).toBe(true));
    expect(result.current.list.data).toEqual([newItem]);
    expect(queryClient.getQueryData(["wishlist", 1])).toEqual([]);
    expect(toast.success).not.toHaveBeenCalled();
    expect(wishlistApi.getMyWishlist).not.toHaveBeenCalled();
  });
  it("조회 취소를 기다리는 중 세션이 바뀌면 이전 응답을 적용하지 않는다", async () => {
    const saved = { id: 1, courseKey: "A" } as WishlistResponse;
    const cancellation = Promise.withResolvers<void>();
    const queryClient = createTestQueryClient();
    const cancelQueries = vi.spyOn(queryClient, "cancelQueries").mockReturnValueOnce(cancellation.promise);
    queryClient.setQueryData(["wishlist", 1], []);
    vi.mocked(wishlistApi.setWishlist).mockResolvedValueOnce(saved);
    const { result } = renderHook(() => useSetWishlist(), { wrapper: createQueryWrapper(queryClient) });

    act(() => result.current.mutate({ courseKey: "A", wished: true }));
    await waitFor(() => expect(cancelQueries).toHaveBeenCalledOnce());
    authSession.sessionVersion = 2;
    await act(async () => {
      cancellation.resolve();
    });
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(queryClient.getQueryData(["wishlist", 1])).toEqual([]);
    expect(queryClient.getQueryData(["wishlist", 2])).toBeUndefined();
    expect(toast.success).not.toHaveBeenCalled();
  });
});
