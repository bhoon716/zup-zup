type ReviewSortField =
  | "createdAt"
  | "updatedAt"
  | "rating"
  | "likeCount"
  | "dislikeCount"
  | "id"
  | "courseKey";
export type ReviewSort = `${ReviewSortField},${"asc" | "desc"}`;

export interface ReviewResponse {
  id: number;
  courseKey: string;
  rating: number;
  likeCount: number;
  dislikeCount: number;
  isMine: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface ReviewCreateRequest {
  rating: number;
}

export interface ReviewUpdateRequest {
  rating: number;
}

export interface EmojiReviewResponse {
  emoji: string;
  count: number;
  isMine: boolean;
}
