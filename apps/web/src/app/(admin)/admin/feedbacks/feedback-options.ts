import type {
  AdminFeedbackDeletionFilter,
  AdminFeedbackOrder,
  AdminFeedbackSearchType,
  FeedbackStatus,
  FeedbackType,
} from "@/shared/types/api";

export const DELETION_OPTIONS = [
  { value: "ACTIVE", label: "삭제 제외" },
  { value: "ALL", label: "전체" },
  { value: "DELETED", label: "삭제된 문의" },
] satisfies { value: AdminFeedbackDeletionFilter; label: string }[];

export const ORDER_OPTIONS = [
  { value: "PENDING_FIRST", label: "처리 대기 우선" },
  { value: "NEWEST", label: "최신순" },
  { value: "OLDEST", label: "오래된순" },
] satisfies { value: AdminFeedbackOrder; label: string }[];

export const SEARCH_OPTIONS = [
  { value: "TITLE", label: "제목" },
  { value: "TITLE_CONTENT", label: "제목 + 본문" },
  { value: "TITLE_CONTENT_REPLY", label: "제목 + 본문 + 답변" },
] satisfies { value: AdminFeedbackSearchType; label: string }[];

export const STATUS_OPTIONS = [
  { value: "PENDING", label: "처리 대기", textColor: "text-amber-800" },
  { value: "IN_PROGRESS", label: "처리 중", textColor: "text-slate-600" },
  { value: "COMPLETED", label: "처리 완료", textColor: "text-slate-600" },
  { value: "REJECTED", label: "반려", textColor: "text-slate-600" },
] satisfies { value: FeedbackStatus; label: string; textColor: string }[];

export const TYPE_LABELS: Record<FeedbackType, string> = {
  BUG: "버그",
  SUGGESTION: "건의",
  OTHER: "기타",
};
