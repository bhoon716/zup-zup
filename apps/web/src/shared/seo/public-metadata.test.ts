import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

import {
  getAnnouncementMetadata,
  getCourseMetadata,
  getPublicAnnouncementResult,
  getPublicCourseResult,
} from "../lib/public-metadata";

describe("public metadata branding", () => {
  beforeEach(() => {
    vi.stubEnv("API_URL", "");
    vi.stubEnv("NEXT_PUBLIC_API_URL", "");
  });

  afterEach(() => {
    vi.unstubAllEnvs();
    vi.unstubAllGlobals();
  });

  it("직접 반환된 공지 DTO를 서버 메타데이터에서 읽는다", async () => {
    vi.stubEnv("API_URL", "http://metadata.test");
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: true,
        json: async () => ({ id: 7, title: "점검 안내", content: "안내 내용" }),
      }),
    );
    const metadata = await getAnnouncementMetadata(7);
    expect(metadata.title).toBe("점검 안내 | 줍줍");
    expect(metadata.description).toBe("안내 내용");
  });

  it("비공개 또는 없는 공지와 강좌는 색인을 차단한다", async () => {
    vi.stubEnv("API_URL", "http://metadata.test");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: false, status: 404 }));

    expect(await getPublicAnnouncementResult(4)).toEqual({ status: "not_found" });
    expect(await getPublicCourseResult("invalid")).toEqual({ status: "not_found" });
    expect((await getAnnouncementMetadata(4)).robots).toEqual({
      index: false,
      follow: false,
      googleBot: { index: false, follow: false },
    });
    expect((await getCourseMetadata("invalid")).robots).toMatchObject({ index: false });
  });

  it("일시적인 서버 장애는 없는 페이지와 구분한다", async () => {
    vi.stubEnv("API_URL", "http://metadata.test");
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue({ ok: false, status: 503 }));

    expect(await getPublicAnnouncementResult(4)).toEqual({ status: "unavailable" });
    expect(await getPublicCourseResult("CS101")).toEqual({ status: "unavailable" });
    expect((await getAnnouncementMetadata(4)).robots).toBeUndefined();
  });

  it("강의·공지 fallback metadata에도 공유 이미지를 유지한다", async () => {
    const courseMetadata = await getCourseMetadata("CS101");
    const announcementMetadata = await getAnnouncementMetadata(1);

    expect(courseMetadata.openGraph).toEqual(
      expect.objectContaining({
        images: [
          {
            url: "/icons/zup-zup-512.png",
            width: 512,
            height: 512,
            alt: "줍줍 로고",
          },
        ],
      }),
    );
    expect(courseMetadata.twitter).toEqual(
      expect.objectContaining({
        images: ["/icons/zup-zup-512.png"],
      }),
    );
    expect(announcementMetadata.openGraph).toEqual(
      expect.objectContaining({
        images: [
          {
            url: "/icons/zup-zup-512.png",
            width: 512,
            height: 512,
            alt: "줍줍 로고",
          },
        ],
      }),
    );
    expect(announcementMetadata.twitter).toEqual(
      expect.objectContaining({
        images: ["/icons/zup-zup-512.png"],
      }),
    );
  });
});
