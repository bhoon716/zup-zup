import { act, renderHook, waitFor } from "@testing-library/react";
import { beforeEach, expect, it, vi } from "vitest";
import api from "@/shared/api/client";
import * as hooks from "./useSchedules";
import { createQueryWrapper, createTestQueryClient } from "@/test/query-client";

vi.mock("@/shared/api/client", () => ({
  default: { get: vi.fn(), delete: vi.fn() },
}));

const schedule = {
  id: 7,
  dDay: "진행 중",
  deletedAt: null,
  scheduleType: "수강신청",
  startDate: "2026-10-26",
  endDate: "2026-10-27",
  ddayEnabled: true,
};

beforeEach(() => vi.resetAllMocks());

it("삭제 실패를 전파하고 성공한 뒤에만 대표·관리자·대시보드 캐시를 무효화한다", async () => {
  const failure = new Error("삭제 실패");
  vi.mocked(api.delete).mockRejectedValueOnce(failure).mockResolvedValueOnce({ status: 204 });
  const client = createTestQueryClient();
  const keys = [
    ["schedules", "ddays"],
    ["schedules", "admin"],
    ["dashboard", "snapshot"],
  ];
  for (const key of keys) client.setQueryData(key, []);
  const { result } = renderHook(() => hooks.useDeleteSchedule(), { wrapper: createQueryWrapper(client) });

  await act(async () => {
    await expect(result.current.mutateAsync(7)).rejects.toBe(failure);
  });
  for (const key of keys) expect(client.getQueryState(key)?.isInvalidated).toBe(false);

  await act(async () => {
    await result.current.mutateAsync(7);
  });
  for (const key of keys) expect(client.getQueryState(key)?.isInvalidated).toBe(true);
});

it("대표 일정과 관리자 목록을 분리하고 서버 순서·진행 상태·삭제된 관리자 항목을 보존한다", async () => {
  const deleted = { ...schedule, id: 9, deletedAt: "2026-10-26T10:00:00" };
  vi.mocked(api.get).mockImplementation(async (url) => ({
    data: url === "/api/v1/schedules/ddays" ? [schedule] : [schedule, deleted],
  }));
  const client = createTestQueryClient();
  const wrapper = createQueryWrapper(client);
  const publicSchedules = renderHook(({ enabled }) => hooks.useScheduleDdays(enabled), {
    wrapper,
    initialProps: { enabled: false },
  });
  expect(api.get).not.toHaveBeenCalled();
  publicSchedules.rerender({ enabled: true });
  const admin = renderHook(() => hooks.useAdminSchedules(), { wrapper });
  await waitFor(() =>
    expect(publicSchedules.result.current.isSuccess && admin.result.current.isSuccess).toBe(true),
  );
  expect(publicSchedules.result.current.data).toEqual([schedule]);
  expect(admin.result.current.data).toEqual([schedule, deleted]);
  expect(client.getQueryData(["schedules", "ddays"])).toEqual([schedule]);
});

it("대표 조회의 401은 로그인 안내 없이 게스트의 빈 목록으로 처리한다", async () => {
  vi.mocked(api.get).mockRejectedValueOnce({ response: { status: 401 } });
  const { result } = renderHook(() => hooks.useScheduleDdays(), {
    wrapper: createQueryWrapper(createTestQueryClient()),
  });
  await waitFor(() => expect(result.current.isSuccess).toBe(true));
  expect(result.current.data).toEqual([]);
  expect(api.get).toHaveBeenCalledWith("/api/v1/schedules/ddays", { silentAuthFailure: true });
});

it("대표 조회의 서버 장애를 빈 목록으로 숨기지 않는다", async () => {
  const failure = new Error("제공 불가");
  vi.mocked(api.get).mockRejectedValueOnce(failure);
  const { result } = renderHook(() => hooks.useScheduleDdays(), {
    wrapper: createQueryWrapper(createTestQueryClient()),
  });
  await waitFor(() => expect(result.current.isError).toBe(true));
  expect(result.current.error).toBe(failure);
});
