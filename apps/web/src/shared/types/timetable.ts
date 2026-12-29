import type { CourseDayOfWeek } from "./course";

export interface TimetableEntryResponse {
  courseKey: string;
  name: string;
  professor: string;
  classTime: string;
  credits: string;
  classification: string;
  classroom: string;
  schedules: {
    dayOfWeek: CourseDayOfWeek;
    startTime: string;
    endTime: string;
  }[];
}

export interface CustomScheduleTimeResponse {
  id: number;
  dayOfWeek: string;
  startTime: string;
  endTime: string;
  classroom?: string;
}

export interface CustomScheduleResponse {
  id: number;
  title: string;
  professor?: string;
  schedules: CustomScheduleTimeResponse[];
}

export interface TimetableResponse {
  id: number;
  name: string;
  primary: boolean;
  courses: TimetableEntryResponse[];
  customSchedules: CustomScheduleResponse[];
}

export interface TimetableDetailResponse extends TimetableResponse {
  totalCredits: string;
}

export interface TimetableListResponse {
  id: number;
  name: string;
  primary: boolean;
  courseCount?: number;
}

export interface TimetableRequest {
  name: string;
  isPrimary?: boolean;
  primary?: boolean;
}

export interface CustomScheduleTimeRequest {
  dayOfWeek: string;
  startTime: string;
  endTime: string;
  classroom?: string;
}

export interface CustomScheduleRequest {
  title: string;
  professor?: string;
  schedules: CustomScheduleTimeRequest[];
}
