import { render, screen } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import type { DashboardSnapshotResponse } from "@/shared/types/api";
import { createQueryWrapper, createTestQueryClient } from "@/test/query-client";
import { Dashboard } from "./dashboard";

vi.mock("./dashboard-countdown", () => ({
  DashboardCountdown: () => null,
}));

const snapshot: DashboardSnapshotResponse = {
  user: {
    id: 1,
    email: "user@example.com",
    name: "홍길동",
    role: "USER",
    emailEnabled: true,
    webPushEnabled: true,
    discordEnabled: false,
    onboardingCompleted: true,
  },
  notifications: [],
  primaryTimetable: null,
  upcomingSchedules: [],
  announcements: [],
};

describe("Dashboard", () => {
  it.each([
    ["ANNOUNCEMENTS", "공지사항을 불러오지 못했습니다.", "현재 등록된 주요 일정이 없습니다."],
    ["UPCOMING_SCHEDULES", "주요 일정을 불러오지 못했습니다.", "등록된 공지사항이 없습니다."],
  ] as const)("실패한 영역 %s에만 조회 실패를 표시한다", (section, failureMessage, emptyMessage) => {
    const queryClient = createTestQueryClient();
    const { rerender } = render(<Dashboard snapshot={{ ...snapshot, failedSections: [section] }} />, {
      wrapper: createQueryWrapper(queryClient),
    });

    expect(screen.getByRole("status")).toHaveTextContent(failureMessage);
    expect(screen.getByText(emptyMessage)).toBeInTheDocument();
    expect(screen.getByText("등록된 시간표가 없습니다.")).toBeInTheDocument();

    rerender(<Dashboard snapshot={snapshot} />);

    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    expect(screen.getByText("현재 등록된 주요 일정이 없습니다.")).toBeInTheDocument();
    expect(screen.getByText("등록된 공지사항이 없습니다.")).toBeInTheDocument();
  });
});
