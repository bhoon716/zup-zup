import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "@/shared/api/client";
import { searchCourses } from "@/features/course/api/course.api";
import { getReviews } from "@/features/review/api/review.api";
import { getAnnouncements } from "@/features/announcement/api/announcement.api";
import { getMyFeedbacks, getFeedbacksForAdmin } from "@/features/feedback/api/feedback.api";
import { getInbox } from "@/features/notification/api/inbox.api";
import { getAdminAnnouncements, getAdminDlqNotificationDeliveries } from "@/features/admin/api/admin.api";

vi.mock("@/shared/api/client", () => ({ default: { get: vi.fn(), post: vi.fn() } }));

const response = { content: [], number: 2, size: 30, totalElements: 91, totalPages: 4, last: false };

beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(api.get).mockResolvedValue({ data: response });
  vi.mocked(api.post).mockResolvedValue({ data: response });
});

describe("서버 고정 페이지 크기를 사용하는 API", () => {
  it.each([
    {
      name: "강의 검색",
      read: () => searchCourses({ name: "자료" }, 2),
      method: "post",
      path: "/api/v1/courses/search",
      params: { page: 2 },
      body: { name: "자료" },
    },
    {
      name: "리뷰 정렬",
      read: () => getReviews("course:1", 2, "rating,desc"),
      method: "get",
      path: "/api/v1/courses/course%3A1/reviews",
      params: { page: 2, sort: "rating,desc" },
    },
    {
      name: "공지 검색",
      read: () => getAnnouncements({ keyword: " 점검 ", searchType: "TITLE", page: 2 }),
      method: "get",
      path: "/api/v1/announcements",
      params: { keyword: "점검", searchType: "TITLE", page: 2 },
    },
    {
      name: "내 문의",
      read: () => getMyFeedbacks(2),
      method: "get",
      path: "/api/v1/feedbacks/me",
      params: { page: 2 },
    },
    {
      name: "관리자 문의 필터",
      read: () => getFeedbacksForAdmin(2, "DELETED", "OLDEST"),
      method: "get",
      path: "/api/v1/admin/feedbacks",
      params: { page: 2, deletion: "DELETED", order: "OLDEST" },
    },
    {
      name: "관리자 문의 검색",
      read: () =>
        getFeedbacksForAdmin(2, "DELETED", "OLDEST", { keyword: "수강", searchType: "TITLE_CONTENT_REPLY" }),
      method: "get",
      path: "/api/v1/admin/feedbacks",
      params: {
        page: 2,
        deletion: "DELETED",
        order: "OLDEST",
        keyword: "수강",
        searchType: "TITLE_CONTENT_REPLY",
      },
    },
    {
      name: "관리자 공지",
      read: () => getAdminAnnouncements(2),
      method: "get",
      path: "/api/v1/admin/announcements",
      params: { page: 2 },
    },
    {
      name: "관리자 DLQ",
      read: () => getAdminDlqNotificationDeliveries(2),
      method: "get",
      path: "/api/v1/admin/notification-deliveries/dlq",
      params: { page: 2 },
    },
  ])(
    "$name: 크기를 전달하지 않고 page·정렬·필터와 응답 메타데이터를 유지한다",
    async ({ read, method, path, params, ...entry }) => {
      expect(await read()).toEqual(response);
      if (method === "post") {
        expect(api.post).toHaveBeenCalledExactlyOnceWith(path, "body" in entry ? entry.body : undefined, {
          params,
        });
      } else {
        expect(api.get).toHaveBeenCalledExactlyOnceWith(path, { params });
      }
    },
  );

  it("공지 검색 객체에 남은 size도 전달하지 않는다", async () => {
    const params = { page: 1, size: 100 };
    await getAnnouncements(params);
    expect(api.get).toHaveBeenCalledExactlyOnceWith("/api/v1/announcements", {
      params: { keyword: undefined, searchType: "TITLE_CONTENT", page: 1 },
    });
  });

  it.each([
    () => getReviews("course:1", 2),
    () => getAnnouncements({ page: 2 }),
    () => getMyFeedbacks(2),
    () => getFeedbacksForAdmin(2),
    () => getAdminAnnouncements(2),
    () => getAdminDlqNotificationDeliveries(2),
  ])("PagedModel 응답을 기존 UI 페이지 정보로 변환한다", async (read) => {
    vi.mocked(api.get).mockResolvedValue({
      data: { content: [], page: { number: 2, size: 30, totalElements: 91, totalPages: 4 } },
    });
    expect(await read()).toEqual(response);
  });

  it("알림함도 PagedModel의 페이지 정보를 파싱한다", async () => {
    vi.mocked(api.get).mockResolvedValue({
      data: { content: [], page: { number: 2, size: 30, totalElements: 91, totalPages: 4 } },
    });
    expect(
      await getInbox(
        { view: "INBOX", page: 2, read: "ALL", type: "ALL", keyword: "", sort: "NEWEST" },
        new AbortController().signal,
      ),
    ).toEqual({ content: [], number: 2, totalElements: 91, totalPages: 4 });
  });
});
