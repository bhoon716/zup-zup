import { adminDashboardKey } from "@/shared/api/query-keys";
import { useQuery } from "@tanstack/react-query";
import type { AdminTrafficRange } from "@/shared/types/api";
import * as adminApi from "@/features/admin/api/admin.api";

export const useAdminDashboardSnapshot = () => {
  return useQuery({
    queryKey: adminDashboardKey,
    queryFn: adminApi.getDashboardSnapshot,
  });
};

export const useAdminNotificationTraffic = (range: AdminTrafficRange) => {
  return useQuery({
    queryKey: ["admin", "notification-traffic", range],
    queryFn: () => adminApi.getNotificationTraffic(range),
  });
};
