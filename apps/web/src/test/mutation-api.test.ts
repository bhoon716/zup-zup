import { beforeEach, expect, it, vi } from "vitest";
import { deleteAdminAnnouncement } from "@/features/admin/api/admin.api";
import { deleteFeedback } from "@/features/feedback/api/feedback.api";
import { updateInbox } from "@/features/notification/api/inbox.api";
import { toggleCourseEmoji } from "@/features/review/api/review.api";
import { deleteSchedule } from "@/features/schedule/api/schedule.api";
import { unsubscribe } from "@/features/subscription/api/subscription.api";
import { removeCourse } from "@/features/timetable/api/timetable.api";
import { logout } from "@/features/user/api/user.api";
import { setWishlist } from "@/features/wishlist/api/wishlist.api";
import api from "@/shared/api/client";

vi.mock("@/shared/api/client", () => ({
  default: { post: vi.fn(), patch: vi.fn(), delete: vi.fn() },
}));

beforeEach(() => {
  vi.resetAllMocks();
  for (const method of [api.post, api.patch, api.delete]) {
    vi.mocked(method).mockResolvedValue({ data: "" });
  }
});

it.each([
  ["공지 삭제", () => deleteAdminAnnouncement(1)],
  ["피드백 삭제", () => deleteFeedback(1)],
  ["알림 읽음", () => updateInbox({ kind: "read", id: 1 })],
  ["이모지 토글", () => toggleCourseEmoji("과목:01", "👍")],
  ["일정 삭제", () => deleteSchedule(1)],
  ["구독 해제", () => unsubscribe(1)],
  ["시간표 강의 삭제", () => removeCourse(1, "과목:01")],
  ["로그아웃", logout],
] as const)("%s 요청은 빈 응답 본문을 반환하지 않는다", async (_, mutate) => {
  await expect(mutate()).resolves.toBeUndefined();
});

it("찜 해제는 인코딩한 강의 경로에 DELETE를 보내고 캐시에서 제거할 값으로 null을 반환한다", async () => {
  await expect(setWishlist("과목:01", false)).resolves.toBeNull();
  expect(api.delete).toHaveBeenCalledExactlyOnceWith("/api/v1/wishlist/%EA%B3%BC%EB%AA%A9%3A01");
});

it("빈 응답을 사용하는 요청도 실패는 호출자에게 전달한다", async () => {
  const failure = new Error("삭제 실패");
  vi.mocked(api.delete).mockRejectedValueOnce(failure);
  await expect(removeCourse(1, "과목:01")).rejects.toBe(failure);
});
