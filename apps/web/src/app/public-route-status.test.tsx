import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import AnnouncementPage from "@/app/(main)/announcements/[id]/page";
import CoursePage from "@/app/(main)/courses/[courseKey]/page";

const { notFound } = vi.hoisted(() => ({
  notFound: vi.fn(() => {
    throw new Error("NEXT_NOT_FOUND");
  }),
}));

vi.mock("next/navigation", () => ({ notFound }));
vi.mock("@/app/(main)/announcements/[id]/announcement-detail-page", () => ({
  default: () => null,
}));
vi.mock("@/app/(main)/courses/[courseKey]/course-detail-page", () => ({
  default: () => null,
}));

describe("공개 상세 경로 응답", () => {
  beforeEach(() => {
    vi.stubEnv("API_URL", "http://metadata.test");
    notFound.mockClear();
  });

  afterEach(() => {
    vi.unstubAllEnvs();
    vi.unstubAllGlobals();
  });

  it("서버에서 확인한 비공개 공지는 notFound로 전달한다", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: false, status: 404 }));

    await expect(AnnouncementPage({ params: Promise.resolve({ id: "4" }) })).rejects.toThrow(
      "NEXT_NOT_FOUND",
    );
    expect(notFound).toHaveBeenCalledOnce();
  });

  it("서버에서 확인한 없는 강의는 notFound로 전달한다", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: false, status: 404 }));

    await expect(CoursePage({ params: Promise.resolve({ courseKey: "CS101" }) })).rejects.toThrow(
      "NEXT_NOT_FOUND",
    );
    expect(notFound).toHaveBeenCalledOnce();
  });

  it("일시적인 API 장애는 404로 잘못 처리하지 않는다", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: false, status: 503 }));

    await expect(AnnouncementPage({ params: Promise.resolve({ id: "4" }) })).resolves.toBeTruthy();
    await expect(CoursePage({ params: Promise.resolve({ courseKey: "CS101" }) })).resolves.toBeTruthy();
    expect(notFound).not.toHaveBeenCalled();
  });
});
