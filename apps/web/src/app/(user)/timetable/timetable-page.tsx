"use client";

import { CourseDetailDialog } from "@/features/course/components/course-detail-dialog";
import { CustomScheduleDialog } from "@/features/timetable/components/custom-schedule-dialog";
import type { TimetablePageModel } from "./useTimetablePage";
import { TimetableMainSection } from "./timetable-main-section";
import { TimetableSidebarSection } from "./timetable-sidebar-section";

export function TimetablePage({ model }: { model: TimetablePageModel }) {
  return (
    <div className="min-h-[calc(100vh-4rem)] bg-background">
      <main className="mx-auto flex w-full max-w-[1600px] flex-col gap-3 px-3 py-3 sm:gap-4 sm:px-4 sm:py-4 lg:flex-row lg:items-start">
        <TimetableMainSection {...model.main} />
        <TimetableSidebarSection {...model.sidebar} />
      </main>
      <CustomScheduleDialog {...model.customDialog} />
      <CourseDetailDialog {...model.courseDialog} />
    </div>
  );
}
