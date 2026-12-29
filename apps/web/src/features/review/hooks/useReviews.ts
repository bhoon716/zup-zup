import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import * as reviewApi from "@/features/review/api/review.api";
import { toggleEmojiStats } from "../lib/emoji-stats";
import { reviewKey, saveReviewToCache } from "../lib/review-cache";
import type {
  EmojiReviewResponse,
  ReviewCreateRequest,
  ReviewResponse,
  ReviewUpdateRequest,
} from "@/shared/types/api";

const emojiKey = (scope: string) => ["course-emojis", scope] as const;

export const useReviews = (reviewScopeKey: string, courseKey: string, enabled = true) => {
  return useQuery<ReviewResponse | null>({
    queryKey: reviewKey(reviewScopeKey),
    queryFn: async () => {
      const response = await reviewApi.getReviews(courseKey, 0);
      const review = response.content[0];
      return review?.isMine ? review : null;
    },
    enabled: enabled && !!reviewScopeKey && !!courseKey,
  });
};

export const useCreateReview = (reviewScopeKey: string, courseKey: string) => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (request: ReviewCreateRequest) => reviewApi.createReview(courseKey, request),

    onSuccess: (response) => saveReviewToCache(queryClient, reviewScopeKey, courseKey, response),
  });
};

export const useUpdateReview = (reviewScopeKey: string, courseKey: string) => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ reviewId, request }: { reviewId: number; request: ReviewUpdateRequest }) =>
      reviewApi.updateReview(reviewId, request),

    onSuccess: (response) => saveReviewToCache(queryClient, reviewScopeKey, courseKey, response),
  });
};

export const useCourseEmojis = (reviewScopeKey: string, courseKey: string) => {
  return useQuery({
    queryKey: emojiKey(reviewScopeKey),
    queryFn: () => reviewApi.getCourseEmojis(courseKey),
    enabled: !!reviewScopeKey && !!courseKey,
  });
};

export const useToggleCourseEmoji = (reviewScopeKey: string, courseKey: string) => {
  const queryClient = useQueryClient();
  const queryKey = emojiKey(reviewScopeKey);
  return useMutation({
    mutationFn: (emoji: string) => reviewApi.toggleCourseEmoji(courseKey, emoji),

    onMutate: async (emoji: string) => {
      await queryClient.cancelQueries({ queryKey });

      const previousEmojis = queryClient.getQueryData<EmojiReviewResponse[]>(queryKey);

      queryClient.setQueryData<EmojiReviewResponse[]>(queryKey, (current = []) =>
        toggleEmojiStats(current, emoji),
      );

      return { previousEmojis };
    },

    onError: (_error, _emoji, context) => {
      if (!context) return;

      queryClient.setQueryData(queryKey, context.previousEmojis);
    },

    onSettled: () => queryClient.invalidateQueries({ queryKey }),
  });
};
