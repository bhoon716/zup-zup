import { EyeOff, Pin, Trash2 } from "lucide-react";
import type { AnnouncementDetailResponse } from "@/shared/types/api";

import { cn } from "@/shared/lib/utils";

const formatDateTime = (value: string) => {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return "-";
  return new Intl.DateTimeFormat("ko-KR", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
  }).format(date);
};

const extractPreview = (content: string) => {
  const plainText = content
    .replace(/\*\*([^*]+)\*\*/g, "$1")
    .replace(/\*([^*]+)\*/g, "$1")
    .replace(/`([^`]+)`/g, "$1")
    .replace(/\[([^\]]+)]\(([^)]+)\)/g, "$1")
    .replace(/#{1,6}\s*/g, "")
    .replace(/>\s*/g, "")
    .replace(/\r\n/g, " ")
    .replace(/\n/g, " ")
    .trim();

  return plainText.length <= 90 ? plainText : `${plainText.substring(0, 90)}...`;
};

export function AnnouncementItem({
  announcement,
  isActive,
  disabled,
  onClick,
}: {
  announcement: AnnouncementDetailResponse;
  isActive: boolean;
  disabled: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      disabled={disabled}
      className={cn(
        "w-full rounded-xl border px-3 py-2.5 text-left transition",
        isActive ? "border-primary/40 bg-primary/5" : "border-slate-200 bg-white hover:border-primary/30",
      )}
    >
      <div className="mb-1 flex items-center gap-1.5">
        {announcement.pinned && (
          <span className="inline-flex items-center rounded-md bg-primary/10 px-1.5 py-0.5 text-[10px] font-bold text-primary">
            <Pin className="mr-1 h-3 w-3" />
            고정
          </span>
        )}
        {announcement.deletedAt ? (
          <span className="inline-flex items-center rounded-md bg-red-50 px-1.5 py-0.5 text-[10px] font-bold text-red-700">
            <Trash2 className="mr-1 h-3 w-3" />
            삭제됨
          </span>
        ) : (
          !announcement.published && (
            <span className="inline-flex items-center rounded-md bg-slate-200 px-1.5 py-0.5 text-[10px] font-bold text-slate-600">
              <EyeOff className="mr-1 h-3 w-3" />
              비공개
            </span>
          )
        )}
      </div>
      <p className="truncate text-sm font-bold text-slate-900">{announcement.title}</p>
      <p className="mt-1 overflow-hidden text-ellipsis whitespace-nowrap text-xs text-slate-500">
        {extractPreview(announcement.content) || "-"}
      </p>
      <p className="mt-1.5 text-[11px] text-slate-400">{formatDateTime(announcement.createdAt)}</p>
    </button>
  );
}
