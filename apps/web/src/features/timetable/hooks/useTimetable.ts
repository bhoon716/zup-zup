import { timetableKeys } from "@/shared/api/query-keys";
import { localizedErrorMessage } from "@/shared/lib/error-message";
import { queryOptions, useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { timetableApi } from "@/features/timetable/api/timetable.api";
import { toast } from "sonner";
import { isAxiosError, type AxiosError } from "axios";
import type { CustomScheduleRequest, User } from "@/shared/types/api";

import { useAuthStore } from "@/features/auth/store/useAuthStore";

function useCanFetchTimetable(initialUser?: User | null) {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  return initialUser === undefined ? isAuthenticated : Boolean(initialUser);
}

export const useTimetables = (enabled = true, initialUser?: User | null) => {
  const canFetch = useCanFetchTimetable(initialUser);
  return useQuery({
    queryKey: timetableKeys.list,
    queryFn: async () => {
      const response = await timetableApi.getTimetables();
      return response ?? null;
    },
    enabled: enabled && canFetch,
  });
};

export const timetableDetailOptions = (id: number | null) =>
  queryOptions({
    queryKey: timetableKeys.detail(id),
    queryFn: async () => {
      if (!id) return null;
      const response = await timetableApi.getTimetable(id);
      return response ?? null;
    },
    staleTime: 60_000,
  });

export const useTimetableDetail = (id: number | null, enabled = true, initialUser?: User | null) => {
  const canFetch = useCanFetchTimetable(initialUser);
  return useQuery({
    ...timetableDetailOptions(id),
    enabled: !!id && enabled && canFetch,
  });
};

function useTimetableMutation<Input extends { timetableId: number }>(
  mutationFn: (input: Input) => Promise<void>,
  success: string,
  failure: string,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    onSuccess: (_, { timetableId }) => {
      void queryClient.invalidateQueries({ queryKey: timetableKeys.detail(timetableId) });
      toast.success(success);
    },
    onError: (error: AxiosError<{ message: string }>) => {
      toast.error(localizedErrorMessage(error.response?.data?.message, failure));
    },
  });
}

export const useAddCourseToTimetable = () =>
  useTimetableMutation(
    ({ timetableId, courseKey }: { timetableId: number; courseKey: string }) =>
      timetableApi.addCourse(timetableId, courseKey),
    "시간표에 강의가 추가되었습니다.",
    "강의 추가에 실패했습니다.",
  );

export const useRemoveCourseFromTimetable = () => {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ timetableId, courseKey }: { timetableId: number; courseKey: string }) =>
      timetableApi.removeCourse(timetableId, courseKey),

    onSuccess: async (_, { timetableId, courseKey }) => {
      const { queryKey } = timetableDetailOptions(timetableId);
      await queryClient.cancelQueries({ queryKey, exact: true });
      queryClient.setQueryData(queryKey, (detail) => {
        if (!detail) return detail;

        const courses = detail.courses.filter((course) => course.courseKey !== courseKey);
        const totalCredits = courses.reduce((sum, course) => {
          const credits = Number(course.credits);
          return sum + (Number.isFinite(credits) ? credits : 0);
        }, 0);
        return { ...detail, courses, totalCredits: String(totalCredits) };
      });
      void queryClient.invalidateQueries({ queryKey, exact: true });
      toast.success("시간표에서 강의가 삭제되었습니다.");
    },

    onError: (error) => {
      const message = isAxiosError<{ message?: unknown }>(error) ? error.response?.data?.message : undefined;
      toast.error(localizedErrorMessage(message, "강의 삭제에 실패했습니다. 다시 시도해 주세요."));
    },
  });
};

export const useAddCustomSchedule = () =>
  useTimetableMutation(
    ({ timetableId, data }: { timetableId: number; data: CustomScheduleRequest }) =>
      timetableApi.addCustomSchedule(timetableId, data),
    "시간표에 일정이 추가되었습니다.",
    "일정 추가에 실패했습니다.",
  );

export const useRemoveCustomSchedule = () =>
  useTimetableMutation(
    ({ timetableId, scheduleId }: { timetableId: number; scheduleId: number }) =>
      timetableApi.removeCustomSchedule(timetableId, scheduleId),
    "시간표에서 일정이 삭제되었습니다.",
    "일정 삭제에 실패했습니다.",
  );
