import { dashboardKey } from "@/shared/api/query-keys";
import { isUnauthenticated } from "@/shared/api/auth-error";
import { useQuery } from "@tanstack/react-query";
import * as dashboardApi from "@/features/dashboard/api/dashboard.api";
import type { DashboardSnapshotResponse } from "@/shared/types/api";

export const useDashboardSnapshot = (options?: { enabled?: boolean }) => {
  return useQuery<DashboardSnapshotResponse | null>({
    queryKey: dashboardKey,
    enabled: options?.enabled ?? true,
    queryFn: async () => {
      try {
        const response = await dashboardApi.getDashboardSnapshot();
        return response.user ? response : null;
      } catch (error) {
        if (isUnauthenticated(error)) return null;
        throw error;
      }
    },
  });
};
