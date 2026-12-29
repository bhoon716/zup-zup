import api from "@/shared/api/client";
import { getPage } from "@/shared/api/pagination";
import type {
  AdminFeedbackDeletionFilter,
  AdminFeedbackDetailResponse,
  AdminFeedbackOrder,
  AdminFeedbackResponse,
  AdminFeedbackSearch,
  FeedbackCreateRequest,
  FeedbackDetailResponse,
  FeedbackReplyCreateRequest,
  FeedbackReplyUpdateRequest,
  FeedbackResponse,
  FeedbackStatusUpdateRequest,
  PageResponse,
} from "@/shared/types/api";

const feedbacksPath = "/api/v1/feedbacks";
const adminFeedbacksPath = "/api/v1/admin/feedbacks";

export const createFeedback = async (request: FeedbackCreateRequest, files: File[]): Promise<number> => {
  const formData = new FormData();

  formData.append("feedback", new Blob([JSON.stringify(request)], { type: "application/json" }));

  files.forEach((file) => {
    formData.append("files", file);
  });

  const { data } = await api.post<number>(feedbacksPath, formData, {
    headers: {
      "Content-Type": "multipart/form-data",
    },
  });
  return data;
};

export const getMyFeedbacks = async (page = 0): Promise<PageResponse<FeedbackResponse>> => {
  return getPage<FeedbackResponse>(`${feedbacksPath}/me`, { page });
};

export const getMyFeedbackDetail = async (feedbackId: number): Promise<FeedbackDetailResponse> => {
  const { data } = await api.get<FeedbackDetailResponse>(`${feedbacksPath}/${feedbackId}`);
  return data;
};

export const deleteFeedback = async (feedbackId: number): Promise<void> => {
  await api.delete<void>(`${feedbacksPath}/${feedbackId}`);
};

export const getFeedbacksForAdmin = async (
  page = 0,
  deletion: AdminFeedbackDeletionFilter = "ALL",
  order: AdminFeedbackOrder = "NEWEST",
  search?: AdminFeedbackSearch,
): Promise<PageResponse<AdminFeedbackResponse>> => {
  return getPage<AdminFeedbackResponse>(adminFeedbacksPath, { page, deletion, order, ...search });
};

export const getFeedbackDetailForAdmin = async (feedbackId: number): Promise<AdminFeedbackDetailResponse> => {
  const { data } = await api.get<AdminFeedbackDetailResponse>(`${adminFeedbacksPath}/${feedbackId}`);
  return data;
};

export const downloadFeedbackAttachmentForAdmin = async (
  feedbackId: number,
  attachmentId: number,
): Promise<Blob> => {
  const { data } = await api.post<Blob>(
    `${adminFeedbacksPath}/${feedbackId}/attachments/${attachmentId}/download`,
    { confirmed: true },
    { responseType: "blob" },
  );
  return data;
};

export const updateFeedbackStatus = async (
  feedbackId: number,
  request: FeedbackStatusUpdateRequest,
): Promise<void> => {
  await api.patch<void>(`${adminFeedbacksPath}/${feedbackId}/status`, request);
};

export const createFeedbackReply = async (
  feedbackId: number,
  request: FeedbackReplyCreateRequest,
): Promise<number> => {
  const { data } = await api.post<number>(`${adminFeedbacksPath}/${feedbackId}/reply`, request);
  return data;
};

export const updateFeedbackReply = async (
  replyId: number,
  request: FeedbackReplyUpdateRequest,
): Promise<void> => {
  await api.patch<void>(`${adminFeedbacksPath}/reply/${replyId}`, request);
};

export const deleteFeedbackReply = async (replyId: number): Promise<void> => {
  await api.delete<void>(`${adminFeedbacksPath}/reply/${replyId}`);
};
