"use client";

import { getApiErrorMessage } from "@/shared/api/error-message";
import { useEffect, useState, useRef } from "react";
import { History, Loader2 } from "lucide-react";
import { useRouter } from "next/navigation";
import Link from "next/link";
import { toast } from "sonner";
import { Suspense } from "react";

import { compressImage, isSupportedImageType } from "@/shared/lib/image";
import { MAX_FEEDBACK_ATTACHMENTS, MAX_FEEDBACK_UPLOAD_BYTES } from "@/features/feedback/feedback-limits";
import { buildFeedbackMetadata } from "@/features/feedback/feedback-metadata";
import { useCreateFeedback } from "@/features/feedback/hooks/useFeedback";
import { FeedbackCreateForm } from "@/features/feedback/components/feedback-create-form";

function FeedbackWritePageContent() {
  const router = useRouter();

  const files = useRef<File[]>([]);
  const [previews, setPreviews] = useState<string[]>([]);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const previewsRef = useRef<string[]>([]);
  const isMountedRef = useRef(true);

  const revokePreviewUrls = (urls: string[]) => {
    urls.forEach((url) => URL.revokeObjectURL(url));
  };

  useEffect(() => {
    isMountedRef.current = true;
    return () => {
      isMountedRef.current = false;
      revokePreviewUrls(previewsRef.current);
      previewsRef.current = [];
    };
  }, []);

  const createFeedbackMutation = useCreateFeedback();

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const selectedFiles = Array.from(e.target.files || []);
    e.target.value = "";
    if (selectedFiles.some((file) => !isSupportedImageType(file))) {
      toast.error("JPEG 또는 PNG 이미지만 첨부할 수 있습니다.");
      return;
    }
    if (files.current.length + selectedFiles.length > MAX_FEEDBACK_ATTACHMENTS) {
      toast.error(`최대 ${MAX_FEEDBACK_ATTACHMENTS}장까지만 첨부할 수 있습니다.`);
      return;
    }

    try {
      const compressedFiles = await Promise.all(selectedFiles.map((file) => compressImage(file)));
      if (!isMountedRef.current) return;
      const nextFiles = [...files.current, ...compressedFiles];
      if (nextFiles.length > MAX_FEEDBACK_ATTACHMENTS) {
        toast.error(`최대 ${MAX_FEEDBACK_ATTACHMENTS}장까지만 첨부할 수 있습니다.`);
        return;
      }
      if (nextFiles.reduce((sum, file) => sum + file.size, 0) > MAX_FEEDBACK_UPLOAD_BYTES) {
        toast.error("압축 후 첨부 이미지의 총 용량은 10MB 이하여야 합니다.");
        return;
      }
      const newPreviews = compressedFiles.map((file) => URL.createObjectURL(file));
      files.current = nextFiles;
      const nextPreviews = [...previewsRef.current, ...newPreviews];
      previewsRef.current = nextPreviews;
      setPreviews(nextPreviews);
    } catch {
      toast.error("이미지 처리 중 오류가 발생했습니다.");
    }
  };

  const removeFile = (index: number) => {
    const preview = previewsRef.current[index];
    if (preview) {
      URL.revokeObjectURL(preview);
    }
    const nextPreviews = previewsRef.current.filter((_, i) => i !== index);
    previewsRef.current = nextPreviews;
    files.current = files.current.filter((_, i) => i !== index);
    setPreviews(nextPreviews);
  };

  const handleFormSubmit = async (values: {
    type: "BUG" | "SUGGESTION" | "OTHER";
    title: string;
    content: string;
  }) => {
    try {
      const metaInfo = buildFeedbackMetadata(navigator.platform, navigator.language);

      await createFeedbackMutation.mutateAsync({ request: { ...values, metaInfo }, files: files.current });

      toast.success("소중한 의견 감사합니다!");
      revokePreviewUrls(previewsRef.current);
      previewsRef.current = [];
      files.current = [];
      setPreviews([]);
      router.push("/feedback");
    } catch (error: unknown) {
      const errorMessage = getApiErrorMessage(error, "피드백 전송에 실패했습니다.");
      toast.error(errorMessage);
    }
  };

  return (
    <div className="min-h-screen bg-white dark:bg-[#0F0F0F] py-12 px-4 md:px-8">
      <div className="container max-w-4xl mx-auto space-y-10">
        <div className="border-b border-gray-100 dark:border-gray-800 pb-8 mt-4">
          <h1 className="text-3xl font-extrabold tracking-tight text-gray-900 dark:text-white mb-2">
            문의 및 건의 작성
          </h1>
          <p className="text-[15px] font-medium text-gray-400">
            버그 제보부터 서비스 건의까지, 여러분의 소중한 의견을 들려주세요.
          </p>
        </div>

        <div className="flex justify-start mb-6">
          <Link
            href="/feedback"
            className="flex items-center gap-1.5 text-sm font-bold text-gray-500 hover:text-gray-900 dark:hover:text-gray-100 transition-colors"
          >
            <History className="w-4 h-4" /> 목록으로 돌아가기
          </Link>
        </div>

        <div className="bg-white dark:bg-black/10">
          <FeedbackCreateForm
            onSubmit={handleFormSubmit}
            isPending={createFeedbackMutation.isPending}
            previews={previews}
            onFileChange={handleFileChange}
            onRemoveFile={removeFile}
            fileInputRef={fileInputRef}
          />
        </div>
      </div>
    </div>
  );
}

export default function FeedbackWritePage() {
  return (
    <Suspense
      fallback={
        <div className="p-20 flex justify-center">
          <Loader2 className="w-8 h-8 animate-spin text-primary/30" />
        </div>
      }
    >
      <FeedbackWritePageContent />
    </Suspense>
  );
}
