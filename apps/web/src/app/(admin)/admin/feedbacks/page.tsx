"use client";

import { Button } from "@/shared/ui/button";
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/shared/ui/dialog";

import { FeedbackListPane } from "./feedback-list-pane";
import { FeedbackDetailPane } from "./feedback-detail-pane";
import { useAdminFeedbackPage } from "./useAdminFeedbackPage";
export default function AdminFeedbackPage() {
  const { attachmentPreview, setAttachmentPreview, list, detail } = useAdminFeedbackPage();
  return (
    <main className="mx-auto flex max-w-7xl flex-col gap-3 px-3 py-4 sm:px-5 md:h-[calc(100dvh-4rem)] md:min-h-[32rem]">
      <Dialog open={attachmentPreview !== null} onOpenChange={(open) => !open && setAttachmentPreview(null)}>
        <DialogContent className="max-h-[90vh] max-w-4xl overflow-y-auto">
          <DialogHeader>
            <DialogTitle>첨부파일 미리보기</DialogTitle>
            <DialogDescription>인증된 요청으로 받은 정규화 첨부파일입니다.</DialogDescription>
          </DialogHeader>
          {attachmentPreview && (
            <div className="space-y-4">
              {/* eslint-disable-next-line @next/next/no-img-element */}
              <img
                src={attachmentPreview.objectUrl}
                alt={`첨부파일 ${attachmentPreview.label} 미리보기`}
                className="max-h-[65vh] w-full rounded-lg border border-gray-200 object-contain dark:border-gray-800"
              />
              <Button asChild className="w-full sm:w-auto">
                <a href={attachmentPreview.objectUrl} download={attachmentPreview.filename}>
                  다운로드
                </a>
              </Button>
            </div>
          )}
        </DialogContent>
      </Dialog>
      <h1 className="text-xl font-semibold tracking-tight text-slate-900">문의 관리</h1>

      <div className="grid min-h-0 flex-1 md:grid-cols-[minmax(17rem,1fr)_minmax(0,2fr)] md:gap-3">
        <FeedbackListPane {...list} />
        <FeedbackDetailPane {...detail} />
      </div>
    </main>
  );
}
