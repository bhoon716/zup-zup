import { fireEvent, render, screen } from "@testing-library/react";
import { expect, it, vi } from "vitest";
import { ScheduleEditorForm } from "./schedule-editor-form";

it("종료가 시작보다 이르면 저장을 막고 종료 시간이 없으면 같은 날 저장을 허용한다", () => {
  const onSave = vi.fn();
  render(
    <ScheduleEditorForm
      id="schedule"
      schedule={{
        id: 1,
        scheduleType: "종강",
        startDate: "2027-06-10",
        endDate: "2027-06-10",
        startTime: "12:00",
        endTime: "11:00",
        dDay: "D-Day",
        ddayEnabled: false,
        deletedAt: null,
      }}
      isSaving={false}
      isMutating={false}
      error=""
      onSave={onSave}
      onCancel={vi.fn()}
    />,
  );
  const save = screen.getByRole("button", { name: "저장" });
  expect(save).toBeDisabled();
  fireEvent.submit(screen.getByRole("form"));
  expect(onSave).not.toHaveBeenCalled();

  fireEvent.change(screen.getByLabelText("종료 시간"), { target: { value: "" } });
  fireEvent.change(screen.getByLabelText("종료일"), { target: { value: "2027-06-09" } });
  expect(save).toBeDisabled();

  fireEvent.change(screen.getByLabelText("종료일"), { target: { value: "2027-06-10" } });
  fireEvent.click(save);
  expect(onSave).toHaveBeenCalledWith(expect.objectContaining({ endTime: undefined }));
});
