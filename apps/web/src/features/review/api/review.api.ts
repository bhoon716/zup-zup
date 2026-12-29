import api from "@/shared/api/client";
import { normalizePage } from "@/shared/api/pagination";
import type {
  EmojiReviewResponse,
  ReviewCreateRequest,
  ReviewResponse,
  ReviewUpdateRequest,
  PageResponse,
  PagedModelResponse,
} from "@/shared/types/api";

export const getReviews = async (
  courseKey: string,
  page: number = 0,
  sort: string = "createdAt,desc",
): Promise<PageResponse<ReviewResponse>> => {
  const { data } = await api.get<PagedModelResponse<ReviewResponse> | PageResponse<ReviewResponse>>(
    `/api/v1/courses/${encodeURIComponent(courseKey)}/reviews`,
    {
      params: { page, sort },
    },
  );
  return normalizePage(data);
};

export const createReview = async (
  courseKey: string,
  request: ReviewCreateRequest,
): Promise<ReviewResponse> => {
  const { data } = await api.post<ReviewResponse>(
    `/api/v1/courses/${encodeURIComponent(courseKey)}/reviews`,
    request,
  );
  return data;
};

export const updateReview = async (
  reviewId: number,
  request: ReviewUpdateRequest,
): Promise<ReviewResponse> => {
  const { data } = await api.put<ReviewResponse>(`/api/v1/courses/reviews/${reviewId}`, request);
  return data;
};

export const getCourseEmojis = async (courseKey: string): Promise<EmojiReviewResponse[]> => {
  const { data } = await api.get<EmojiReviewResponse[]>(
    `/api/v1/courses/${encodeURIComponent(courseKey)}/emojis`,
  );
  return data;
};

export const toggleCourseEmoji = async (courseKey: string, emoji: string): Promise<void> => {
  const { data } = await api.post<void>(
    `/api/v1/courses/${encodeURIComponent(courseKey)}/emojis/toggle`,
    null,
    { params: { emoji } },
  );
  return data;
};
