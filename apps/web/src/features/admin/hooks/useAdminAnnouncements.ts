import { announcementsKey } from "@/shared/api/query-keys";
import { localizedErrorMessage } from "@/shared/lib/error-message";
import {
  type QueryClient,
  keepPreviousData,
  useMutation,
  useQuery,
  useQueryClient,
} from "@tanstack/react-query";
import { type AxiosError } from "axios";
import { toast } from "sonner";
import * as adminApi from "@/features/admin/api/admin.api";
import type { AnnouncementDetailResponse, AnnouncementRequest, PageResponse } from "@/shared/types/api";

const adminAnnouncementsKey = ["admin", "announcements"];

export const useAdminAnnouncements = (page: number) => {
  return useQuery({
    queryKey: [...adminAnnouncementsKey, page],
    queryFn: () => adminApi.getAdminAnnouncements(page),
    placeholderData: keepPreviousData,
  });
};

function useAnnouncementMutation<Input, Result>(
  mutationFn: (input: Input) => Promise<Result>,
  action: "등록" | "수정" | "삭제" | "복원",
  afterSave?: (client: QueryClient, result: Result) => void,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    onSuccess: (result) => {
      afterSave?.(queryClient, result);
      void queryClient.invalidateQueries({ queryKey: adminAnnouncementsKey });
      void queryClient.invalidateQueries({ queryKey: announcementsKey });
      toast.success(`공지사항을 ${action}했습니다.`);
    },
    onError: (error: AxiosError<{ message: string }>) => {
      toast.error(
        localizedErrorMessage(error.response?.data?.message, `공지사항 ${action} 중 오류가 발생했습니다.`),
      );
    },
  });
}

export const useCreateAdminAnnouncement = () =>
  useAnnouncementMutation(adminApi.createAdminAnnouncement, "등록");
export const useUpdateAdminAnnouncement = () =>
  useAnnouncementMutation(
    ({ id, request }: { id: number; request: AnnouncementRequest }) =>
      adminApi.updateAdminAnnouncement(id, request),
    "수정",
  );
export const useDeleteAdminAnnouncement = () =>
  useAnnouncementMutation(adminApi.deleteAdminAnnouncement, "삭제");
export const useRestoreAdminAnnouncement = () =>
  useAnnouncementMutation(adminApi.restoreAdminAnnouncement, "복원", (queryClient, restored) => {
    queryClient.setQueriesData<PageResponse<AnnouncementDetailResponse>>(
      { queryKey: adminAnnouncementsKey },
      (page) =>
        page && {
          ...page,
          content: page.content.map((announcement) =>
            announcement.id === restored.id ? restored : announcement,
          ),
        },
    );
  });
