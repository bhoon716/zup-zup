import api from "@/shared/api/client";
import type {
  TimetableResponse,
  TimetableDetailResponse,
  TimetableRequest,
  CustomScheduleRequest,
} from "@/shared/types/api";

const timetablesPath = "/api/v1/timetables";

export const getTimetables = async (): Promise<TimetableResponse[]> => {
  const { data } = await api.get<TimetableResponse[]>(timetablesPath);
  return data;
};

export const getTimetable = async (id: number): Promise<TimetableDetailResponse> => {
  const { data } = await api.get<TimetableDetailResponse>(`${timetablesPath}/${id}`);
  return data;
};

export const createTimetable = async (request: TimetableRequest): Promise<TimetableResponse> => {
  const { data } = await api.post<TimetableResponse>(timetablesPath, request);
  return data;
};

export const setPrimary = async (id: number): Promise<void> => {
  await api.patch<void>(`${timetablesPath}/${id}/primary`);
};

export const deleteTimetable = async (id: number): Promise<void> => {
  await api.delete<void>(`${timetablesPath}/${id}`);
};

export const addCourse = async (timetableId: number, courseKey: string): Promise<void> => {
  await api.post<void>(`${timetablesPath}/${timetableId}/courses`, { courseKey });
};

export const removeCourse = async (timetableId: number, courseKey: string): Promise<void> => {
  await api.delete<void>(`${timetablesPath}/${timetableId}/courses/${encodeURIComponent(courseKey)}`);
};

export const addCustomSchedule = async (
  timetableId: number,
  request: CustomScheduleRequest,
): Promise<void> => {
  await api.post<void>(`${timetablesPath}/${timetableId}/custom-schedules`, request);
};

export const removeCustomSchedule = async (timetableId: number, scheduleId: number): Promise<void> => {
  await api.delete<void>(`${timetablesPath}/${timetableId}/custom-schedules/${scheduleId}`);
};
