export type FeedbackType = "BUG" | "SUGGESTION" | "OTHER";
export type FeedbackStatus = "PENDING" | "IN_PROGRESS" | "COMPLETED" | "REJECTED";

export interface FeedbackResponse {
  id: number;
  type: FeedbackType;
  title: string;
  status: FeedbackStatus;
  createdAt: string;
  hasReplies: boolean;
}

export interface FeedbackDetailResponse {
  id: number;
  type: FeedbackType;
  title: string;
  content: string;
  status: FeedbackStatus;
  metaInfo: string | null;
  createdAt: string;
  imageUrls: string[];
  replies: FeedbackReplyResponse[];
}

export interface FeedbackReplyResponse {
  id: number;
  adminName: string;
  content: string;
  createdAt: string;
  updatedAt: string;
}

export type AdminFeedbackDeletionFilter = "ALL" | "ACTIVE" | "DELETED";
export type AdminFeedbackOrder = "PENDING_FIRST" | "NEWEST" | "OLDEST";
export type AdminFeedbackSearchType = "TITLE" | "TITLE_CONTENT" | "TITLE_CONTENT_REPLY";

export interface AdminFeedbackSearch {
  keyword: string;
  searchType: AdminFeedbackSearchType;
}

export interface AdminFeedbackResponse {
  id: number;
  type: FeedbackType;
  title: string;
  status: FeedbackStatus;
  createdAt: string;
  hasReplies: boolean;
  deleted: boolean;
  deletedAt: string | null;
  authorLabel: string;
}

export interface AdminFeedbackAttachmentResponse {
  id: number;
}

export interface AdminFeedbackReplyResponse {
  id: number;
  authorLabel: string;
  content: string;
  createdAt: string;
  updatedAt: string;
  deleted: boolean;
  deletedAt: string | null;
}

export interface AdminFeedbackDetailResponse {
  id: number;
  type: FeedbackType;
  title: string;
  content: string;
  status: FeedbackStatus;
  createdAt: string;
  deleted: boolean;
  deletedAt: string | null;
  authorLabel: string;
  attachments: AdminFeedbackAttachmentResponse[];
  replies: AdminFeedbackReplyResponse[];
}

export interface FeedbackCreateRequest {
  type: FeedbackType;
  title: string;
  content: string;
  metaInfo: string;
}

export interface FeedbackStatusUpdateRequest {
  status: FeedbackStatus;
}

export interface FeedbackReplyCreateRequest {
  content: string;
}

export interface FeedbackReplyUpdateRequest {
  content: string;
}
