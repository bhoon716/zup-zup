import { useEffect, useRef, useState } from "react";
import { Loader2, Save, X } from "lucide-react";

import { Button } from "@/shared/ui/button";
import { Input } from "@/shared/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/shared/ui/select";
import type { ScheduleResponse, ScheduleRequest } from "@/shared/types/api";

const SCHEDULE_TYPE_OPTIONS = [
  "장바구니(예비)",
  "학부 2~4학년 전공",
  "학부 2~4학년 일반선택",
  "학부 1학년",
  "학부 전체",
  "일반대학원, 특수대학원",
  "수강 정정 기간",
  "수강 취소 기간",
  "종강",
  "기타",
];

export function ScheduleEditorForm({
  id,
  schedule,
  isSaving,
  isMutating,
  error,
  onSave,
  onCancel,
  fontClassName,
}: {
  id: string;
  schedule?: ScheduleResponse;
  isSaving: boolean;
  isMutating: boolean;
  error: string;
  onSave: (request: ScheduleRequest) => void;
  onCancel: () => void;
  fontClassName?: string;
}) {
  const [draft, setDraft] = useState<Required<ScheduleRequest>>(() => ({
    scheduleType: schedule?.scheduleType ?? "",
    startDate: schedule?.startDate ?? "",
    endDate: schedule?.endDate ?? "",
    startTime: schedule?.startTime ?? "",
    endTime: schedule?.endTime ?? "",
    ddayEnabled: schedule?.ddayEnabled ?? false,
  }));
  const [isCustomType, setIsCustomType] = useState(
    () => !!schedule && !SCHEDULE_TYPE_OPTIONS.includes(schedule.scheduleType),
  );
  const typeSelect = useRef<HTMLButtonElement>(null);
  const typeInput = useRef<HTMLInputElement>(null);
  const typeId = `${id}-type`;
  const invalidPeriod = Boolean(
    draft.startDate &&
      draft.endDate &&
      (draft.endDate < draft.startDate ||
        (draft.endDate === draft.startDate && draft.endTime && draft.endTime < draft.startTime)),
  );
  const validationError = invalidPeriod ? "종료 일시는 시작 일시보다 빠를 수 없습니다." : error;
  const errorId = `${id}-error`;

  useEffect(() => {
    const field = isCustomType ? typeInput.current : typeSelect.current;
    field?.focus();
  }, [isCustomType]);

  return (
    <form
      id={id}
      aria-label={schedule ? `${schedule.scheduleType} 수정` : "새 일정 추가"}
      aria-describedby={validationError ? errorId : undefined}
      className="rounded-xl border border-indigo-100 bg-slate-50 p-3 sm:p-4"
      onSubmit={(event) => {
        event.preventDefault();
        if (invalidPeriod) return;
        onSave({ ...draft, startTime: draft.startTime || undefined, endTime: draft.endTime || undefined });
      }}
    >
      <fieldset disabled={isMutating} className="min-w-0 space-y-3">
        <div className="grid gap-3 lg:grid-cols-[minmax(9rem,1fr)_minmax(0,4fr)]">
          <div className="min-w-0 space-y-1">
            <label htmlFor={typeId} className="block text-sm font-medium text-slate-700">
              일정 구분
            </label>
            {isCustomType ? (
              <div className="flex gap-1">
                <Input
                  id={typeId}
                  ref={typeInput}
                  value={draft.scheduleType}
                  onChange={(event) => setDraft({ ...draft, scheduleType: event.target.value })}
                  placeholder="입력"
                  maxLength={255}
                  required
                  className="bg-white"
                />
                <Button
                  type="button"
                  variant="outline"
                  size="icon"
                  aria-label="수강 일정 직접 입력 취소"
                  onClick={() => {
                    setIsCustomType(false);
                    setDraft({ ...draft, scheduleType: "" });
                  }}
                >
                  <X className="size-4" />
                </Button>
              </div>
            ) : (
              <Select
                value={draft.scheduleType}
                onValueChange={(value) => {
                  setIsCustomType(value === "기타");
                  setDraft({ ...draft, scheduleType: value === "기타" ? "" : value });
                }}
              >
                <SelectTrigger ref={typeSelect} id={typeId} className="w-full bg-white">
                  <SelectValue placeholder="구분 선택" />
                </SelectTrigger>
                <SelectContent className={fontClassName}>
                  {SCHEDULE_TYPE_OPTIONS.map((option) => (
                    <SelectItem key={option} value={option}>
                      {option}
                    </SelectItem>
                  ))}
                </SelectContent>
              </Select>
            )}
          </div>

          <div className="grid gap-3 sm:grid-cols-2">
            <ScheduleDateTimeFields
              label="시작"
              id={`${id}-start`}
              date={draft.startDate}
              time={draft.startTime}
              onDateChange={(startDate) => setDraft({ ...draft, startDate })}
              onTimeChange={(startTime) => setDraft({ ...draft, startTime })}
            />
            <ScheduleDateTimeFields
              label="종료"
              id={`${id}-end`}
              date={draft.endDate}
              time={draft.endTime}
              onDateChange={(endDate) => setDraft({ ...draft, endDate })}
              onTimeChange={(endTime) => setDraft({ ...draft, endTime })}
            />
          </div>
        </div>

        <label className="flex items-center gap-2 text-sm font-medium text-slate-700">
          <input
            type="checkbox"
            checked={draft.ddayEnabled}
            onChange={(event) => setDraft({ ...draft, ddayEnabled: event.target.checked })}
            aria-describedby={`${id}-dday`}
            className="size-4 accent-indigo-600"
          />
          대표 D-day로 표시
        </label>
        <p id={`${id}-dday`} className="text-xs text-slate-600">
          여러 일정을 지정하면 진행 중인 일정, 시작이 가까운 일정 순서로 표시합니다.
        </p>
      </fieldset>
      {validationError && (
        <p id={errorId} role="alert" className="mt-3 text-sm text-red-700">
          {validationError}
        </p>
      )}
      <div className="mt-3 flex justify-end gap-2">
        <Button type="button" variant="outline" onClick={onCancel} disabled={isMutating}>
          취소
        </Button>
        <Button
          type="submit"
          disabled={
            isMutating || invalidPeriod || !draft.scheduleType.trim() || !draft.startDate || !draft.endDate
          }
        >
          {isSaving ? <Loader2 className="size-4 animate-spin" /> : <Save className="size-4" />}
          저장
        </Button>
      </div>
    </form>
  );
}

function ScheduleDateTimeFields({
  id,
  label,
  date,
  time,
  onDateChange,
  onTimeChange,
}: {
  id: string;
  label: string;
  date: string;
  time: string;
  onDateChange: (value: string) => void;
  onTimeChange: (value: string) => void;
}) {
  return (
    <div className="grid gap-2 min-[380px]:grid-cols-[minmax(0,1fr)_minmax(0,1.1fr)]">
      <div className="min-w-0 space-y-1">
        <label htmlFor={`${id}-date`} className="block text-sm font-medium text-slate-700">
          {label}일
        </label>
        <Input
          id={`${id}-date`}
          type="date"
          value={date}
          required
          className="bg-white px-2 text-sm"
          onChange={(event) => onDateChange(event.target.value)}
        />
      </div>
      <div className="min-w-0 space-y-1">
        <label htmlFor={`${id}-time`} className="block text-sm font-medium text-slate-700">
          {label} 시간
        </label>
        <div className="flex items-center gap-1">
          <Input
            id={`${id}-time`}
            type="time"
            step={60}
            value={time}
            className="bg-white px-2 text-sm"
            onChange={(event) => onTimeChange(event.target.value)}
          />
          {time && (
            <Button
              type="button"
              variant="ghost"
              size="icon-xs"
              aria-label={`${label} 시간 초기화`}
              className="text-slate-500 hover:text-red-700"
              onClick={() => onTimeChange("")}
            >
              <X className="size-4" />
            </Button>
          )}
        </div>
      </div>
    </div>
  );
}
