import type { User, NotificationHistory } from "./user";
import type { TimetableDetailResponse } from "./timetable";
import type { ScheduleResponse } from "./schedule";
import type { AnnouncementListItemResponse } from "./announcement";

export interface DashboardSnapshotResponse {
  user: User | null;
  notifications: NotificationHistory[];
  primaryTimetable: TimetableDetailResponse | null;
  upcomingSchedules: ScheduleResponse[];
  announcements: AnnouncementListItemResponse[];
  failedSections?: ("UPCOMING_SCHEDULES" | "ANNOUNCEMENTS")[];
}
