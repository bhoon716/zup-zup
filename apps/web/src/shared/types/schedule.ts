export interface ScheduleResponse {
  id: number;
  scheduleType: string;
  startDate: string;
  endDate: string;
  startTime?: string | null;
  endTime?: string | null;
  dDay: string;
  ddayEnabled: boolean;
  deletedAt: string | null;
}

export interface ScheduleRequest {
  scheduleType: string;
  startDate: string;
  endDate: string;
  startTime?: string;
  endTime?: string;
  ddayEnabled?: boolean;
}
