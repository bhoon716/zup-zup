import { StrictMode } from "react";
import { act, renderHook, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { createQueryWrapper, createTestQueryClient } from "@/test/query-client";
import {
  useSubscribe,
  useUnsubscribe,
  useUnsubscribeAll,
} from "@/features/subscription/hooks/useSubscriptions";
import * as subscriptions from "@/features/subscription/api/subscription.api";
import { useTimetableActions } from "@/features/timetable/hooks/useTimetableActions";
import { createTimetable } from "@/features/timetable/api/timetable.api";
import type { Subscription, TimetableResponse } from "@/shared/types/api";
import { initializeAnalytics } from "@/shared/analytics/ga-events";
import { captureSeatAlert, trackSearch, useCourseDetailOpen } from "@/shared/analytics/course-events";

vi.mock("@/features/subscription/api/subscription.api");
vi.mock("@/features/timetable/api/timetable.api");
vi.mock("@/features/user/hooks/useUser", () => ({}));

const names = () => window.dataLayer.map((entry) => entry[1]);
const location = (path: string) => window.history.replaceState({}, "", path);

describe("수강신청 행동 측정", () => {
  beforeEach(() => {
    location("/search?keyword=secret");
    delete window.gtag;
    window.dataLayer = [];
    initializeAnalytics("G-LOCALTEST");
  });
  afterEach(() => {
    Reflect.deleteProperty(window, "ga-disable-G-LOCALTEST");
    vi.restoreAllMocks();
  });

  it("비활성화 중의 행동을 재전송하지 않는다", () => {
    Reflect.set(window, "ga-disable-G-LOCALTEST", true);
    trackSearch(2, true);
    Reflect.deleteProperty(window, "ga-disable-G-LOCALTEST");
    initializeAnalytics("G-LOCALTEST");
    expect(names()).toEqual([]);
  });

  it("StrictMode 재실행과 데이터 갱신을 제외하고 모달을 열 때마다 한 번만 센다", () => {
    const { rerender } = renderHook((open) => useCourseDetailOpen(open, "search"), {
      initialProps: true,
      wrapper: StrictMode,
    });
    rerender(true);
    rerender(false);
    rerender(true);
    expect(names()).toEqual(["course_detail_open", "course_detail_open"]);
  });

  it("공개 상세 이동은 구분하고 경로와 이벤트에서 강의키를 제거한다", () => {
    location("/courses/secret?token=secret");
    const { rerender } = renderHook((key) => useCourseDetailOpen(!!key, "link", key), {
      initialProps: "secret",
    });
    rerender("");
    rerender("secret");
    rerender("secret2");
    expect(names()).toEqual(["course_detail_open", "course_detail_open"]);
    expect(window.dataLayer[0][2]).toMatchObject({ surface: "link", page_path: "/courses/detail" });
    expect(JSON.stringify(window.dataLayer)).not.toContain("secret");
  });

  it.each(["email", "discord", "web_push"])("알림함의 %s 표시는 한 번만 소비한다", (channel) => {
    location("/notifications?token=secret&seat_alert=" + channel + "#tab");
    captureSeatAlert();
    captureSeatAlert();
    expect(window.location.search + window.location.hash).toBe("?token=secret#tab");
    expect(window.dataLayer).toEqual([
      [
        "event",
        "seat_alert_open",
        {
          channel,
          send_to: "G-LOCALTEST",
          page_path: "/notifications",
          page_location: window.location.origin + "/notifications",
        },
      ],
    ]);
  });

  it.each([
    "/search?seat_alert=email",
    "/notifications?seat_alert=secret",
    "/notifications?seat_alert=email&seat_alert=discord",
  ])("잘못된 경로나 채널을 제외한다 %s", (path) => {
    location(path);
    captureSeatAlert();
    expect(names()).toEqual([]);
  });

  it("구독과 취소는 실패를 제외하고 일괄 취소도 요청당 한 번 기록한다", async () => {
    const wrapper = createQueryWrapper(createTestQueryClient());
    vi.mocked(subscriptions.subscribe)
      .mockRejectedValueOnce(new Error("secret"))
      .mockResolvedValueOnce({ courseKey: "secret" } as Subscription);
    vi.mocked(subscriptions.unsubscribe)
      .mockRejectedValueOnce(new Error("secret"))
      .mockResolvedValueOnce(undefined);
    const { result } = renderHook(
      () => ({ add: useSubscribe("search"), remove: useUnsubscribe("wishlist"), all: useUnsubscribeAll() }),
      { wrapper },
    );
    await act(async () => {
      await expect(result.current.add.mutateAsync({ courseKey: "secret" })).rejects.toThrow();
      await expect(result.current.remove.mutateAsync(1)).rejects.toThrow();
      expect(names()).toEqual([]);
      await result.current.add.mutateAsync({ courseKey: "secret" });
      await result.current.remove.mutateAsync(1);
      await result.current.all.mutateAsync();
    });
    expect(names()).toEqual([
      "seat_alert_subscription_success",
      "seat_alert_subscription_remove",
      "seat_alert_subscription_remove",
    ]);
    expect(window.dataLayer.map((entry) => Reflect.get(entry[2] as object, "surface"))).toEqual([
      "search",
      "wishlist",
      "subscriptions",
    ]);
    expect(JSON.stringify(window.dataLayer)).not.toContain("secret");
  });

  it("시간표 생성 성공만 기록하고 이름을 제외한다", async () => {
    vi.mocked(createTimetable)
      .mockRejectedValueOnce(new Error("secret"))
      .mockResolvedValueOnce({ id: 1 } as TimetableResponse);
    const select = vi.fn();
    const { result } = renderHook(() => useTimetableActions(true, select), {
      wrapper: createQueryWrapper(createTestQueryClient()),
    });
    act(() => result.current.onCreateTimetable("secret"));
    await waitFor(() => expect(createTimetable).toHaveBeenCalledTimes(1));
    act(() => result.current.onCreateTimetable("secret"));
    await waitFor(() => expect(select).toHaveBeenCalledWith(1));
    expect(names()).toEqual(["timetable_create_success"]);
    expect(JSON.stringify(window.dataLayer)).not.toContain("secret");
  });
});
