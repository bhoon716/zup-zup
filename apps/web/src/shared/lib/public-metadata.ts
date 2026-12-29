import { coursePath } from "@/shared/api/course-path";
import type { Metadata } from "next";
import { cache } from "react";
import type { AnnouncementDetailResponse, Course } from "@/shared/types/api";
import { BRAND_ICON_512_PATH, BRAND_OG_IMAGE, SITE_URL } from "@/shared/seo/branding";

const getApiUrl = () => process.env.API_URL || process.env.NEXT_PUBLIC_API_URL;
const PUBLIC_PAGE_FETCH_TIMEOUT_MS = 3_000;

export interface PublicPageData<T> {
  data: T;
  updatedAt: number;
}

const stripMarkup = (value: string) =>
  value
    .replace(/[#*_>`~-]/g, "")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 160);

export type PublicFetchResult<T> =
  | { status: "ok"; value: PublicPageData<T> }
  | { status: "not_found" | "unavailable" };

export const fetchPublicDataResult = async <T>(
  path: string,
  options: RequestInit,
): Promise<PublicFetchResult<T>> => {
  const apiUrl = getApiUrl();
  if (!apiUrl) {
    return { status: "unavailable" };
  }

  try {
    const response = await fetch(new URL(path, apiUrl), {
      ...options,
      signal: AbortSignal.timeout(PUBLIC_PAGE_FETCH_TIMEOUT_MS),
    });
    if (!response.ok) {
      return { status: response.status === 404 ? "not_found" : "unavailable" };
    }

    const data = (await response.json()) as T | null;
    if (!data) return { status: "unavailable" };

    const now = Date.now();
    const responseDate = Date.parse(response.headers?.get("date") ?? "");
    return {
      status: "ok",
      value: { data, updatedAt: Number.isFinite(responseDate) ? Math.min(responseDate, now) : now },
    };
  } catch {
    return { status: "unavailable" };
  }
};

export const getPublicAnnouncementResult = cache(
  (id: number): Promise<PublicFetchResult<AnnouncementDetailResponse>> =>
    id > 0 && Number.isInteger(id)
      ? fetchPublicDataResult<AnnouncementDetailResponse>(`/api/v1/announcements/${id}`, {
          cache: "no-store",
        })
      : Promise.resolve({ status: "not_found" }),
);

export const getPublicCourseResult = cache((courseKey: string) =>
  fetchPublicDataResult<Course>(coursePath(courseKey), {
    next: { revalidate: 60 },
  }),
);

const notFoundRobots: Metadata["robots"] = {
  index: false,
  follow: false,
  googleBot: { index: false, follow: false },
};

export const getAnnouncementMetadata = async (id: number): Promise<Metadata> => {
  const fallbackTitle = "공지사항 | 줍줍";
  const result = await getPublicAnnouncementResult(id);
  const announcement = result.status === "ok" ? result.value.data : undefined;

  if (!announcement) {
    return {
      title: fallbackTitle,
      description: "줍줍 공지사항을 확인하세요.",
      alternates: { canonical: `${SITE_URL}/announcements/${id}` },
      ...(result.status === "not_found" ? { robots: notFoundRobots } : {}),
      openGraph: {
        title: fallbackTitle,
        description: "줍줍 공지사항을 확인하세요.",
        images: [BRAND_OG_IMAGE],
      },
      twitter: {
        card: "summary_large_image",
        title: fallbackTitle,
        description: "줍줍 공지사항을 확인하세요.",
        images: [BRAND_ICON_512_PATH],
      },
    };
  }

  const description = stripMarkup(announcement.content) || "줍줍 공지사항을 확인하세요.";
  const url = `${SITE_URL}/announcements/${id}`;
  return {
    title: `${announcement.title} | 줍줍`,
    description,
    keywords: ["전북대", "줍줍", "공지사항", announcement.title],
    alternates: { canonical: url },
    openGraph: {
      title: announcement.title,
      description,
      url,
      siteName: "줍줍",
      locale: "ko_KR",
      type: "article",
      images: [BRAND_OG_IMAGE],
    },
    twitter: {
      card: "summary_large_image",
      title: announcement.title,
      description,
      images: [BRAND_ICON_512_PATH],
    },
  };
};

export const getCourseMetadata = async (courseKey: string): Promise<Metadata> => {
  const result = await getPublicCourseResult(courseKey);
  const course = result.status === "ok" ? result.value.data : undefined;
  const fallbackTitle = `${courseKey} 강의 상세 | 줍줍`;

  if (!course) {
    return {
      title: fallbackTitle,
      description: "전북대학교 강의 상세 정보를 확인하세요.",
      alternates: { canonical: `${SITE_URL}/courses/${encodeURIComponent(courseKey)}` },
      ...(result.status === "not_found" ? { robots: notFoundRobots } : {}),
      openGraph: {
        title: fallbackTitle,
        description: "전북대학교 강의 상세 정보를 확인하세요.",
        images: [BRAND_OG_IMAGE],
      },
      twitter: {
        card: "summary_large_image",
        title: fallbackTitle,
        description: "전북대학교 강의 상세 정보를 확인하세요.",
        images: [BRAND_ICON_512_PATH],
      },
    };
  }

  const description =
    stripMarkup(
      [
        course.professor && `담당교수 ${course.professor}`,
        course.department,
        course.credits && `${course.credits}학점`,
      ]
        .filter(Boolean)
        .join(" · "),
    ) || "전북대학교 강의 상세 정보를 확인하세요.";
  const url = `${SITE_URL}/courses/${encodeURIComponent(courseKey)}`;
  const title = `${course.name} (${course.classNumber}) | 줍줍`;

  return {
    title,
    description,
    keywords: [
      "전북대",
      "전북대학교",
      course.name,
      course.department,
      course.professor,
      "수강신청",
      "강의상세",
    ].filter(Boolean) as string[],
    alternates: { canonical: url },
    openGraph: {
      title: `${course.name} (${course.classNumber})`,
      description,
      url,
      siteName: "줍줍",
      locale: "ko_KR",
      type: "website",
      images: [BRAND_OG_IMAGE],
    },
    twitter: {
      card: "summary_large_image",
      title,
      description,
      images: [BRAND_ICON_512_PATH],
    },
  };
};
