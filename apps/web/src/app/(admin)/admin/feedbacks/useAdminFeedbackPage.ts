"use client";

import { DELETION_OPTIONS, ORDER_OPTIONS, STATUS_OPTIONS } from "./feedback-options";
import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";

import {
  useFeedbacksForAdmin,
  useAdminFeedbackDetail,
  useUpdateFeedbackStatus,
  useCreateFeedbackReply,
  useUpdateFeedbackReply,
  useDeleteFeedbackReply,
  useAdminFeedbackAttachmentDownload,
} from "@/features/feedback/hooks/useFeedback";
import type {
  AdminFeedbackDeletionFilter,
  AdminFeedbackOrder,
  AdminFeedbackSearch,
} from "@/shared/types/api";
import { isCsrfFailure } from "@/shared/api/auth-error";

const PREVIEW_FILE_EXTENSIONS: Record<string, string> = {
  "image/jpeg": "jpg",
  "image/png": "png",
};

type AttachmentPreview = {
  label: number;
  objectUrl: string;
  filename: string;
};

export function useAdminFeedbackPage() {
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [deletionFilter, setDeletionFilter] = useState<AdminFeedbackDeletionFilter>("ACTIVE");
  const [order, setOrder] = useState<AdminFeedbackOrder>("PENDING_FIRST");
  const [page, setPage] = useState(0);
  const [keywordDraft, setKeywordDraft] = useState("");
  const [search, setSearch] = useState<AdminFeedbackSearch>({ keyword: "", searchType: "TITLE_CONTENT" });
  const [replyContent, setReplyContent] = useState("");
  const [isReplySubmitting, setIsReplySubmitting] = useState(false);
  const [editingReplyId, setEditingReplyId] = useState<number | null>(null);
  const [attachmentPreview, setAttachmentPreview] = useState<AttachmentPreview | null>(null);
  const selectedFeedbackIdRef = useRef<number | null>(null);
  const isMountedRef = useRef(true);
  const listHeadingRef = useRef<HTMLHeadingElement>(null);
  const detailPaneRef = useRef<HTMLElement>(null);
  const selectionTriggerRef = useRef<HTMLButtonElement>(null);
  const keywordInputRef = useRef<HTMLInputElement>(null);

  const listQuery = useFeedbacksForAdmin(page, deletionFilter, order, search.keyword ? search : undefined);
  const detailQuery = useAdminFeedbackDetail(selectedId ?? 0, selectedId !== null);
  const listData = listQuery.data;
  const detailData = detailQuery.data;
  const totalPages = listData?.totalPages ?? 0;

  if (listData && !listQuery.isFetching && !listQuery.isError) {
    const lastPage = Math.max(0, totalPages - 1);
    if (page > lastPage) setPage(lastPage);
  }

  const updateStatusMutation = useUpdateFeedbackStatus();
  const createReplyMutation = useCreateFeedbackReply();
  const updateReplyMutation = useUpdateFeedbackReply();
  const deleteReplyMutation = useDeleteFeedbackReply();
  const downloadAttachmentMutation = useAdminFeedbackAttachmentDownload();

  useEffect(() => {
    return () => {
      if (attachmentPreview) {
        URL.revokeObjectURL(attachmentPreview.objectUrl);
      }
    };
  }, [attachmentPreview]);

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
    };
  }, []);

  useEffect(() => {
    if (!window.matchMedia?.("(width < 768px)").matches) return;
    if (selectedId !== null) {
      detailPaneRef.current?.focus();
    } else {
      selectionTriggerRef.current?.focus();
    }
  }, [selectedId]);

  const resetReplyDraft = () => {
    setEditingReplyId(null);
    setReplyContent("");
  };

  const handleFeedbackSelection = (feedbackId: number | null) => {
    selectedFeedbackIdRef.current = feedbackId;
    setSelectedId(feedbackId);
    setAttachmentPreview(null);
    resetReplyDraft();
  };

  const handleDeletionFilterChange = (value: string) => {
    const option = DELETION_OPTIONS.find(({ value: optionValue }) => optionValue === value);
    if (!option) return;
    setDeletionFilter(option.value);
    setPage(0);
    handleFeedbackSelection(null);
  };

  const handleOrderChange = (value: string) => {
    const option = ORDER_OPTIONS.find(({ value: optionValue }) => optionValue === value);
    if (!option) return;
    setOrder(option.value);
    setPage(0);
    handleFeedbackSelection(null);
  };

  const handlePageChange = (nextPage: number) => {
    if (nextPage === page) return;
    setPage(nextPage);
    handleFeedbackSelection(null);
    listHeadingRef.current?.focus();
  };

  const applySearch = (nextSearch: AdminFeedbackSearch) => {
    if (nextSearch.keyword === search.keyword && nextSearch.searchType === search.searchType) return;
    setSearch(nextSearch);
    setPage(0);
    handleFeedbackSelection(null);
  };

  const handleStatusChange = async (value: string) => {
    const option = STATUS_OPTIONS.find(({ value: status }) => status === value);
    if (!selectedId || !option) return;
    try {
      await updateStatusMutation.mutateAsync({ id: selectedId, request: { status: option.value } });
      toast.success("상태가 변경되었습니다.");
    } catch {
      toast.error("변경에 실패했습니다.");
    }
  };

  const handleReplySubmit = async () => {
    if (!selectedId || !replyContent.trim()) return;
    setIsReplySubmitting(true);
    try {
      if (editingReplyId) {
        await updateReplyMutation.mutateAsync({
          replyId: editingReplyId,
          feedbackId: selectedId,
          request: { content: replyContent },
        });
        toast.success("답변 수정 완료");
      } else {
        await createReplyMutation.mutateAsync({
          id: selectedId,
          request: { content: replyContent },
        });
        toast.success("답변 등록 완료");
      }
      if (selectedFeedbackIdRef.current === selectedId) {
        resetReplyDraft();
      }
    } catch {
      toast.error("답변 처리 실패");
    } finally {
      setIsReplySubmitting(false);
    }
  };

  const handleReplyDelete = async (replyId: number) => {
    if (!selectedId || !window.confirm("정말 이 답변을 삭제하시겠습니까?")) return;
    try {
      await deleteReplyMutation.mutateAsync({ replyId, feedbackId: selectedId });
      toast.success("답변이 삭제되었습니다.");
    } catch {
      toast.error("답변 삭제 실패");
    }
  };

  const startEditReply = (id: number, content: string) => {
    setEditingReplyId(id);
    setReplyContent(content);
  };

  const handleAttachmentDownload = async (attachmentId: number, label: number) => {
    const feedbackId = selectedId;
    if (!feedbackId || !window.confirm("보존된 첨부파일을 열람하시겠습니까? 접근 기록이 남습니다.")) return;
    try {
      const blob = await downloadAttachmentMutation.mutateAsync({ feedbackId, attachmentId });
      if (!isMountedRef.current || selectedFeedbackIdRef.current !== feedbackId) {
        return;
      }
      const objectUrl = URL.createObjectURL(blob);
      const contentType = blob.type.split(";", 1)[0].toLowerCase();
      const extension = PREVIEW_FILE_EXTENSIONS[contentType];
      const filename = `feedback-attachment-${attachmentId}${extension ? `.${extension}` : ""}`;
      if (extension) {
        setAttachmentPreview({ label, objectUrl, filename });
        return;
      }

      const link = document.createElement("a");
      link.href = objectUrl;
      link.download = filename;
      document.body.appendChild(link);
      link.click();
      link.remove();
      window.setTimeout(() => URL.revokeObjectURL(objectUrl), 1_000);
    } catch (error) {
      toast.error(
        isCsrfFailure(error)
          ? "로그인 상태가 변경되었습니다. 다시 시도해 주세요."
          : "첨부파일을 열람할 수 없습니다.",
      );
    }
  };

  const canResetSearch = Boolean(keywordDraft || search.keyword);

  return {
    attachmentPreview,
    setAttachmentPreview,
    list: {
      selectedId,
      deletionFilter,
      order,
      page,
      keywordDraft,
      setKeywordDraft,
      search,
      listHeadingRef,
      selectionTriggerRef,
      keywordInputRef,
      listQuery,
      listData,
      totalPages,
      handleFeedbackSelection,
      handleDeletionFilterChange,
      handleOrderChange,
      handlePageChange,
      applySearch,
      canResetSearch,
    },
    detail: {
      selectedId,
      replyContent,
      setReplyContent,
      isReplySubmitting,
      editingReplyId,
      detailPaneRef,
      detailQuery,
      detailData,
      updateStatusMutation,
      downloadAttachmentMutation,
      resetReplyDraft,
      handleFeedbackSelection,
      handleStatusChange,
      handleReplySubmit,
      handleReplyDelete,
      startEditReply,
      handleAttachmentDownload,
    },
  };
}
