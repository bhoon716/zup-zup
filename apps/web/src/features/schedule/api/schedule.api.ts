import { isUnauthenticated } from "@/shared/api/auth-error";
import api from "@/shared/api/client";
import type { ScheduleRequest, ScheduleResponse } from "@/shared/types/api";

const schedulesPath = "/api/v1/schedules";
const adminSchedulesPath = "/api/v1/admin/schedules";

export const getUpcomingSchedules = async (): Promise<ScheduleResponse[]> => {
  const { data } = await api.get<ScheduleResponse[]>(schedulesPath);
  return data;
};

export const getAdminSchedules = async (): Promise<ScheduleResponse[]> => {
  const { data } = await api.get<ScheduleResponse[]>(adminSchedulesPath);
  return data;
};

export const createSchedule = async (request: ScheduleRequest): Promise<ScheduleResponse> => {
  const { data } = await api.post<ScheduleResponse>(adminSchedulesPath, request);
  return data;
};

export const updateSchedule = async (id: number, request: ScheduleRequest): Promise<ScheduleResponse> => {
  const { data } = await api.put<ScheduleResponse>(`${adminSchedulesPath}/${id}`, request);
  return data;
};

export const deleteSchedule = async (id: number): Promise<void> => {
  await api.delete<void>(`${adminSchedulesPath}/${id}`);
};

export const getDdaySchedules = async (): Promise<ScheduleResponse[]> => {
  try {
    const { data } = await api.get<ScheduleResponse[]>(`${schedulesPath}/ddays`, {
      silentAuthFailure: true,
    });
    return data;
  } catch (error) {
    if (isUnauthenticated(error)) return [];
    throw error;
  }
};

export const restoreSchedule = async (id: number): Promise<ScheduleResponse> => {
  const { data } = await api.patch<ScheduleResponse>(`${adminSchedulesPath}/${id}/restore`);
  return data;
};
