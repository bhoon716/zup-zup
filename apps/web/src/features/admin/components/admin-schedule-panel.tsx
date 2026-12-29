import { ScheduleEditorForm } from "./schedule-editor-form";
import { useId, useRef, useState } from "react";
import { isAxiosError } from "axios";
import { Calendar, Plus, Trash2, Edit2, Loader2, RotateCcw } from "lucide-react";
import Link from "next/link";

import {
  useAdminSchedules,
  useCreateSchedule,
  useDeleteSchedule,
  useUpdateSchedule,
  useRestoreSchedule,
} from "@/features/schedule/hooks/useSchedules";
import { localizedErrorMessage } from "@/shared/lib/error-message";
import { cn } from "@/shared/lib/utils";
import { Button } from "@/shared/ui/button";
import type { ScheduleResponse, ScheduleRequest } from "@/shared/types/api";

type ScheduleEditor = { kind: "create" } | { kind: "edit"; id: ScheduleResponse["id"] };

export function AdminSchedulePanel({ upcomingOnly = false }: { upcomingOnly?: boolean }) {
  const { data: schedules, isLoading } = useAdminSchedules();
  const { mutate: createSchedule, isPending: isCreating } = useCreateSchedule();
  const { mutate: updateSchedule, isPending: isUpdating } = useUpdateSchedule();
  const { mutate: deleteSchedule, isPending: isDeleting } = useDeleteSchedule();
  const { mutate: restoreSchedule, isPending: isRestoring } = useRestoreSchedule();

  const [editor, setEditor] = useState<ScheduleEditor | null>(null);
  const [saveError, setSaveError] = useState("");
  const [actionError, setActionError] = useState("");
  const addButton = useRef<HTMLButtonElement>(null);
  const editorTrigger = useRef<HTMLButtonElement | null>(null);
  const editorId = useId();

  const openEditor = (next: ScheduleEditor, trigger: HTMLButtonElement) => {
    editorTrigger.current = trigger;
    setSaveError("");
    setEditor(next);
  };

  const closeEditor = () => {
    setEditor(null);
    setSaveError("");
    const trigger = editorTrigger.current;
    requestAnimationFrame(() => {
      const target = trigger?.isConnected && !trigger.disabled ? trigger : addButton.current;
      target?.focus();
    });
  };

  const handleSave = (request: ScheduleRequest) => {
    if (!editor) return;

    setSaveError("");
    const options = {
      onSuccess: closeEditor,
      onError: (error: unknown) => setSaveError(scheduleSaveError(error)),
    };
    if (editor.kind === "edit") {
      updateSchedule({ id: editor.id, request }, options);
    } else {
      createSchedule(request, options);
    }
  };

  const handleDelete = (id: number) => {
    if (!window.confirm("이 일정을 삭제하시겠습니까? 관리자 목록에서 다시 복원할 수 있습니다.")) return;
    setActionError("");
    deleteSchedule(id, {
      onSuccess: () => {
        if (editor?.kind === "edit" && editor.id === id) closeEditor();
      },
      onError: () => setActionError("일정을 삭제하지 못했습니다. 다시 시도해 주세요."),
    });
  };

  const handleRestore = (id: number) => {
    setActionError("");
    restoreSchedule(id, {
      onError: () => setActionError("일정을 복원하지 못했습니다. 다시 시도해 주세요."),
    });
  };

  const isSaving = isCreating || isUpdating;
  const isMutating = isSaving || isDeleting || isRestoring;
  const visibleSchedules = upcomingOnly ? filterActiveUpcomingSchedules(schedules) : schedules;
  const fontClassName = upcomingOnly ? "font-schedule" : undefined;
  const editorProps = {
    id: editorId,
    isSaving,
    isMutating,
    error: saveError,
    onSave: handleSave,
    onCancel: closeEditor,
    fontClassName,
  };

  return (
    <section
      aria-labelledby="admin-schedule-heading"
      className={cn("rounded-2xl border border-slate-200 bg-white p-4 shadow-sm sm:p-6", fontClassName)}
    >
      <div className="mb-4 flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2
            id="admin-schedule-heading"
            className="flex items-center gap-2 text-lg font-bold text-slate-900"
          >
            <Calendar className="size-5 text-primary" />
            수강 신청 일정 관리
          </h2>
          <p className="mt-1 text-sm text-slate-500">
            {upcomingOnly
              ? "진행 중이거나 예정된 일정입니다. 지난 일정과 삭제된 일정은 전체 일정에서 확인할 수 있습니다."
              : "삭제된 일정을 복원할 수 있습니다."}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {upcomingOnly && (
            <Button asChild variant="outline">
              <Link href="/admin/schedules">전체 일정 관리</Link>
            </Button>
          )}
          <Button
            ref={addButton}
            type="button"
            onClick={(event) => openEditor({ kind: "create" }, event.currentTarget)}
            disabled={isMutating}
            aria-expanded={editor?.kind === "create"}
            aria-controls={editor?.kind === "create" ? editorId : undefined}
          >
            <Plus className="size-4" />
            일정 추가
          </Button>
        </div>
      </div>

      {actionError && (
        <p role="alert" className="mb-3 text-sm text-red-700">
          {actionError}
        </p>
      )}
      {editor?.kind === "create" && (
        <div className="mb-4">
          <ScheduleEditorForm {...editorProps} />
        </div>
      )}

      {isLoading ? (
        <div className="flex h-24 items-center justify-center">
          <Loader2 className="size-6 animate-spin text-slate-400" aria-label="일정 불러오는 중" />
        </div>
      ) : visibleSchedules?.length === 0 ? (
        <p className="rounded-xl border border-dashed border-slate-200 bg-slate-50 p-5 text-center text-sm text-slate-500">
          {upcomingOnly ? "진행 중이거나 예정된 일정이 없습니다." : "등록된 일정이 없습니다."}
        </p>
      ) : (
        <ul className="divide-y divide-slate-200 rounded-xl border border-slate-200">
          {visibleSchedules?.map((schedule) => {
            const isEditing = !schedule.deletedAt && editor?.kind === "edit" && editor.id === schedule.id;
            return (
              <li key={schedule.id} className="p-3 sm:px-4">
                <div className="flex items-center justify-between gap-2">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <span className="break-words text-sm font-semibold text-slate-900">
                        {schedule.scheduleType}
                      </span>
                      {schedule.ddayEnabled && (
                        <span className="rounded-md bg-indigo-50 px-2 py-0.5 text-xs font-medium text-indigo-700">
                          대표 D-day
                        </span>
                      )}
                      {schedule.deletedAt && (
                        <span className="rounded-md bg-red-50 px-2 py-0.5 text-xs font-medium text-red-700">
                          삭제됨
                        </span>
                      )}
                      <span className="rounded-md bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600">
                        {schedule.dDay}
                      </span>
                    </div>
                    <p className="mt-1 flex flex-wrap gap-x-1 text-sm tabular-nums text-slate-600">
                      <span>
                        {schedule.startDate} {schedule.startTime} ~
                      </span>
                      <span>
                        {schedule.endDate} {schedule.endTime}
                      </span>
                    </p>
                    {schedule.deletedAt && schedule.ddayEnabled && (
                      <p className="mt-1 text-xs text-slate-500">
                        복원하면 이전 대표 D-day 지정도 함께 복원됩니다.
                      </p>
                    )}
                  </div>
                  <div className="flex shrink-0 items-center gap-1">
                    {schedule.deletedAt ? (
                      <Button
                        type="button"
                        variant="outline"
                        onClick={() => handleRestore(schedule.id)}
                        disabled={isMutating}
                        aria-label={`${schedule.scheduleType} 복원`}
                      >
                        <RotateCcw className="size-4" /> 복원
                      </Button>
                    ) : (
                      <>
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon"
                          onClick={(event) =>
                            openEditor({ kind: "edit", id: schedule.id }, event.currentTarget)
                          }
                          disabled={isMutating}
                          className="text-slate-600 aria-expanded:bg-primary/10 aria-expanded:text-primary"
                          aria-label={`${schedule.scheduleType} 수정`}
                          title={`${schedule.scheduleType} 수정`}
                          aria-expanded={isEditing}
                          aria-controls={isEditing ? editorId : undefined}
                        >
                          <Edit2 className="size-4" />
                        </Button>
                        <Button
                          type="button"
                          variant="ghost"
                          size="icon"
                          onClick={() => handleDelete(schedule.id)}
                          disabled={isMutating}
                          className="text-slate-600 hover:bg-red-50 hover:text-red-700"
                          aria-label={`${schedule.scheduleType} 삭제`}
                          title={`${schedule.scheduleType} 삭제`}
                        >
                          <Trash2 className="size-4" />
                        </Button>
                      </>
                    )}
                  </div>
                </div>
                {isEditing && (
                  <div className="mt-3">
                    <ScheduleEditorForm {...editorProps} schedule={schedule} />
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}
    </section>
  );
}

function filterActiveUpcomingSchedules(schedules: ScheduleResponse[] | undefined) {
  const now = Date.now();
  return schedules?.filter(({ deletedAt, endDate, endTime }) => {
    if (deletedAt) return false;
    const endsAt = Date.parse(`${endDate}T${endTime ?? "24:00"}+09:00`);
    return now < endsAt;
  });
}

function scheduleSaveError(error: unknown) {
  const fallback = "일정을 저장하지 못했습니다. 잠시 후 다시 시도해 주세요.";
  if (!isAxiosError<unknown>(error)) return fallback;

  const response = error.response;
  if (!response || response.status < 400 || response.status >= 500) return fallback;

  const { data } = response;
  if (typeof data !== "object" || !data || !("message" in data)) return fallback;
  return localizedErrorMessage(data.message, fallback);
}
