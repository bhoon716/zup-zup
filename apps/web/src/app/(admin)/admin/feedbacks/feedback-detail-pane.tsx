import { ArrowLeft, Download, Loader2, MessageSquare } from "lucide-react";
import { format } from "date-fns";

import { Button } from "@/shared/ui/button";
import { Badge } from "@/shared/ui/badge";
import { Textarea } from "@/shared/ui/textarea";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/shared/ui/select";

import { STATUS_OPTIONS, TYPE_LABELS } from "./feedback-options";

import type { useAdminFeedbackPage } from "./useAdminFeedbackPage";

export function FeedbackDetailPane({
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
}: ReturnType<typeof useAdminFeedbackPage>["detail"]) {
  return (
    <section
      ref={detailPaneRef}
      aria-label="문의 상세"
      tabIndex={-1}
      className={`min-h-0 min-w-0 flex-col overflow-hidden rounded-xl border border-slate-200 bg-white ${selectedId === null ? "hidden md:flex" : "flex"}`}
    >
      {selectedId !== null && (
        <div className="border-b border-slate-100 px-2 py-1 md:hidden">
          <Button variant="ghost" size="sm" onClick={() => handleFeedbackSelection(null)}>
            <ArrowLeft className="size-4" /> 문의 목록
          </Button>
        </div>
      )}
      {selectedId === null ? (
        <div className="flex flex-1 flex-col items-center justify-center gap-2 p-4 text-center text-sm text-slate-500">
          <MessageSquare className="size-6" />
          <p>목록에서 문의를 선택해 주세요.</p>
        </div>
      ) : detailQuery.isLoading ? (
        <div
          role="status"
          className="flex flex-1 items-center justify-center gap-2 p-5 text-sm text-slate-600"
        >
          <Loader2 className="size-4 animate-spin" /> 문의를 불러오는 중
        </div>
      ) : detailQuery.isError ? (
        <div className="p-4 text-center text-sm text-slate-600">
          <p>문의 상세를 불러오지 못했습니다.</p>
          <Button variant="outline" size="sm" className="mt-2" onClick={() => void detailQuery.refetch()}>
            다시 시도
          </Button>
        </div>
      ) : (
        detailData && (
          <>
            <header className="flex flex-wrap items-start justify-between gap-x-4 gap-y-2 border-b border-slate-200 px-4 py-3">
              <div className="min-w-0 flex-1">
                <div className="mb-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-slate-600">
                  <span>{TYPE_LABELS[detailData.type]}</span>
                  <span>{detailData.authorLabel}</span>
                  <time dateTime={detailData.createdAt}>
                    {format(new Date(detailData.createdAt), "yyyy.MM.dd HH:mm")}
                  </time>
                  {detailData.deleted && <Badge variant="secondary">삭제됨</Badge>}
                </div>
                <h2 className="text-lg leading-snug font-semibold break-words text-slate-900">
                  {detailData.title}
                </h2>
              </div>
              <Select
                value={detailData.status}
                onValueChange={handleStatusChange}
                disabled={detailData.deleted || updateStatusMutation.isPending}
              >
                <SelectTrigger aria-label="처리 상태" size="sm" className="shrink-0 text-xs">
                  <SelectValue />
                </SelectTrigger>
                <SelectContent>
                  {STATUS_OPTIONS.map(({ value, label }) => (
                    <SelectItem key={value} value={value}>
                      {label}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            </header>

            <div key={selectedId} className="min-h-0 flex-1 md:overflow-y-auto">
              <div className="px-4 py-3">
                <p className="text-sm leading-relaxed break-words whitespace-pre-wrap text-slate-700">
                  {detailData.content}
                </p>
                {detailData.attachments.length > 0 && (
                  <div className="mt-3 flex flex-wrap gap-2">
                    {detailData.attachments.map((attachment, index) => (
                      <Button
                        key={attachment.id}
                        variant="outline"
                        size="sm"
                        className="text-xs"
                        disabled={downloadAttachmentMutation.isPending}
                        onClick={() => handleAttachmentDownload(attachment.id, index + 1)}
                      >
                        <Download className="size-3.5" /> 첨부파일 {index + 1}
                      </Button>
                    ))}
                  </div>
                )}
              </div>

              <section aria-label="답변 기록" className="border-t border-slate-100 px-4 py-3">
                <h3 className="mb-2 text-sm font-semibold text-slate-900">답변 기록</h3>
                {detailData.replies.length === 0 ? (
                  <p className="text-sm text-slate-500">등록된 답변이 없습니다.</p>
                ) : (
                  <ul className="space-y-2">
                    {detailData.replies.map((reply) => (
                      <li key={reply.id} className="rounded-lg bg-slate-50 px-3 py-2">
                        <div className="mb-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-slate-600">
                          <span className="font-semibold text-slate-900">{reply.authorLabel}</span>
                          {reply.deleted && <Badge variant="secondary">삭제됨</Badge>}
                          <time dateTime={reply.createdAt}>
                            {format(new Date(reply.createdAt), "yyyy.MM.dd HH:mm")}
                          </time>
                          {!detailData.deleted && !reply.deleted && (
                            <div className="ml-auto flex items-center">
                              <Button
                                variant="ghost"
                                size="sm"
                                className="h-7 px-2 text-xs"
                                onClick={() => startEditReply(reply.id, reply.content)}
                              >
                                수정
                              </Button>
                              <Button
                                variant="ghost"
                                size="sm"
                                className="h-7 px-2 text-xs text-red-700"
                                onClick={() => handleReplyDelete(reply.id)}
                              >
                                삭제
                              </Button>
                            </div>
                          )}
                        </div>
                        <p className="text-sm leading-relaxed break-words whitespace-pre-wrap text-slate-700">
                          {reply.content}
                        </p>
                      </li>
                    ))}
                  </ul>
                )}
              </section>
            </div>

            {!detailData.deleted && (
              <form
                className="space-y-2 border-t border-slate-200 px-4 py-3"
                onSubmit={(event) => {
                  event.preventDefault();
                  void handleReplySubmit();
                }}
              >
                <label htmlFor="feedback-reply" className="sr-only">
                  답변
                </label>
                <Textarea
                  id="feedback-reply"
                  placeholder="답변을 입력하세요..."
                  value={replyContent}
                  onChange={(event) => setReplyContent(event.target.value)}
                  className="min-h-16 resize-none text-base md:text-[13px]"
                />
                <div className="flex justify-end gap-2">
                  {editingReplyId !== null && (
                    <Button type="button" size="sm" variant="ghost" onClick={resetReplyDraft}>
                      수정 취소
                    </Button>
                  )}
                  <Button type="submit" size="sm" disabled={isReplySubmitting || !replyContent.trim()}>
                    {isReplySubmitting && <Loader2 className="size-4 animate-spin" />}
                    {editingReplyId !== null ? "수정 저장" : "답변 등록"}
                  </Button>
                </div>
              </form>
            )}
          </>
        )
      )}
    </section>
  );
}
