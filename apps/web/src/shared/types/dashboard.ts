import type { User, NotificationHistory } from "./user";
import type { TimetableDetailResponse } from "./timetable";
import type { ScheduleResponse } from "./schedule";
import type { AnnouncementListItemResponse } from "./announcement";

export type DashboardTimetableResponse = Omit<TimetableDetailResponse, "primary"> & { isPrimary: boolean };
export type DashboardScheduleResponse = Omit<ScheduleResponse, "ddayEnabled" | "deletedAt">;

export interface DashboardSnapshotResponse {
  user: User | null;
  notifications: NotificationHistory[];
  primaryTimetable: DashboardTimetableResponse | null;
  upcomingSchedules: DashboardScheduleResponse[];
  announcements: AnnouncementListItemResponse[];
  failedSections?: ("UPCOMING_SCHEDULES" | "ANNOUNCEMENTS")[];
}
