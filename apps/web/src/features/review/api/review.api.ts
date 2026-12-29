import { coursePath, coursesPath } from "@/shared/api/course-path";
import api from "@/shared/api/client";
import { getPage } from "@/shared/api/pagination";
import type {
  EmojiReviewResponse,
  ReviewCreateRequest,
  ReviewResponse,
  ReviewSort,
  ReviewUpdateRequest,
  PageResponse,
} from "@/shared/types/api";

export const getReviews = async (
  courseKey: string,
  page = 0,
  sort: ReviewSort = "createdAt,desc",
): Promise<PageResponse<ReviewResponse>> => {
  return getPage<ReviewResponse>(`${coursePath(courseKey)}/reviews`, { page, sort });
};

export const createReview = async (
  courseKey: string,
  request: ReviewCreateRequest,
): Promise<ReviewResponse> => {
  const { data } = await api.post<ReviewResponse>(`${coursePath(courseKey)}/reviews`, request);
  return data;
};

export const updateReview = async (
  reviewId: number,
  request: ReviewUpdateRequest,
): Promise<ReviewResponse> => {
  const { data } = await api.put<ReviewResponse>(`${coursesPath}/reviews/${reviewId}`, request);
  return data;
};

export const getCourseEmojis = async (courseKey: string): Promise<EmojiReviewResponse[]> => {
  const { data } = await api.get<EmojiReviewResponse[]>(`${coursePath(courseKey)}/emojis`);
  return data;
};

export const toggleCourseEmoji = async (courseKey: string, emoji: string): Promise<void> => {
  await api.post<void>(`${coursePath(courseKey)}/emojis/toggle`, null, {
    params: { emoji },
  });
};
