import { trackTimetableCreate } from "@/shared/analytics/course-events";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { timetableKeys } from "@/shared/api/query-keys";
import * as timetableApi from "../api/timetable.api";

export function useTimetableActions(isFirst: boolean, selectTimetable: (id: number | null) => void) {
  const queryClient = useQueryClient();
  const refreshList = () => {
    void queryClient.invalidateQueries({ queryKey: timetableKeys.list });
  };

  const createMutation = useMutation({
    mutationFn: (name: string) => timetableApi.createTimetable({ name, isPrimary: isFirst }),

    onSuccess: (response) => {
      trackTimetableCreate();
      refreshList();
      selectTimetable(response.id);
      toast.success("시간표가 생성되었습니다.");
    },

    onError: () => toast.error("시간표 생성에 실패했습니다."),
  });

  const deleteMutation = useMutation({
    mutationFn: (id: number) => timetableApi.deleteTimetable(id),

    onSuccess: () => {
      refreshList();
      selectTimetable(null);
      toast.success("시간표가 삭제되었습니다.");
    },

    onError: () => toast.error("시간표 삭제에 실패했습니다."),
  });

  const setPrimaryMutation = useMutation({
    mutationFn: (id: number) => timetableApi.setPrimary(id),

    onSuccess: () => {
      refreshList();
      toast.success("대표 시간표로 설정되었습니다.");
    },

    onError: () => toast.error("대표 시간표 설정에 실패했습니다."),
  });

  return {
    onCreateTimetable: (name: string) => createMutation.mutate(name),
    onDeleteTimetable: (id: number) => deleteMutation.mutate(id),
    onSetPrimaryTimetable: (id: number) => setPrimaryMutation.mutate(id),
    isCreatingTimetable: createMutation.isPending,
  };
}
