import api from "@/shared/api/client";
import { normalizePage } from "@/shared/api/pagination";
import type {
  AdminDashboardSnapshotResponse,
  AdminTrafficPointResponse,
  AdminTrafficRange,
  AdminCrawlTargetRequest,
  AdminCrawlTargetResponse,
  AdminNotificationDeliveryResponse,
  AnnouncementRequest,
  AnnouncementDetailResponse,
  NotificationDeliveryReplayRequest,
  PageResponse,
  PagedModelResponse,
} from "@/shared/types/api";

export const getDashboardSnapshot = async (): Promise<AdminDashboardSnapshotResponse> => {
  const { data } = await api.get<AdminDashboardSnapshotResponse>("/api/v1/admin/dashboard");
  return data;
};

export const getNotificationTraffic = async (
  range: AdminTrafficRange,
): Promise<AdminTrafficPointResponse[]> => {
  const { data } = await api.get<AdminTrafficPointResponse[]>("/api/v1/admin/notifications/traffic", {
    params: { range },
  });
  return data;
};

export const crawlCourses = async (): Promise<string> => {
  const { data } = await api.post<string>("/api/v1/admin/courses/crawl");
  return data;
};

export const crawlCoursesByTarget = async (request: AdminCrawlTargetRequest): Promise<string> => {
  const { data } = await api.post<string>("/api/v1/admin/courses/crawl/target", request);
  return data;
};

export const updateCrawlTarget = async (
  request: AdminCrawlTargetRequest,
): Promise<AdminCrawlTargetResponse> => {
  const { data } = await api.put<AdminCrawlTargetResponse>("/api/v1/admin/courses/crawl-target", request);
  return data;
};

export const sendTestNotification = async (): Promise<void> => {
  const { data } = await api.post<void>("/api/v1/admin/notifications/test");
  return data;
};

export const getAdminDlqNotificationDeliveries = async (
  page: number = 0,
): Promise<PageResponse<AdminNotificationDeliveryResponse>> => {
  const { data } = await api.get<
    PagedModelResponse<AdminNotificationDeliveryResponse> | PageResponse<AdminNotificationDeliveryResponse>
  >("/api/v1/admin/notification-deliveries/dlq", { params: { page } });
  return normalizePage(data);
};

export const getAdminNotificationDelivery = async (
  deliveryId: number,
): Promise<AdminNotificationDeliveryResponse> => {
  const { data } = await api.get<AdminNotificationDeliveryResponse>(
    `/api/v1/admin/notification-deliveries/${deliveryId}`,
  );
  return data;
};

export const replayAdminNotificationDelivery = async (
  deliveryId: number,
  request: NotificationDeliveryReplayRequest = {},
): Promise<AdminNotificationDeliveryResponse> => {
  const { data } = await api.post<AdminNotificationDeliveryResponse>(
    `/api/v1/admin/notification-deliveries/${deliveryId}/replay`,
    request,
  );
  return data;
};

export const getAdminAnnouncements = async (
  page: number = 0,
): Promise<PageResponse<AnnouncementDetailResponse>> => {
  const { data } = await api.get<
    PagedModelResponse<AnnouncementDetailResponse> | PageResponse<AnnouncementDetailResponse>
  >("/api/v1/admin/announcements", {
    params: { page },
  });
  return normalizePage(data);
};

export const createAdminAnnouncement = async (
  request: AnnouncementRequest,
): Promise<AnnouncementDetailResponse> => {
  const { data } = await api.post<AnnouncementDetailResponse>("/api/v1/admin/announcements", request);
  return data;
};

export const updateAdminAnnouncement = async (
  id: number,
  request: AnnouncementRequest,
): Promise<AnnouncementDetailResponse> => {
  const { data } = await api.put<AnnouncementDetailResponse>(`/api/v1/admin/announcements/${id}`, request);
  return data;
};

export const deleteAdminAnnouncement = async (id: number): Promise<void> => {
  const { data } = await api.delete<void>(`/api/v1/admin/announcements/${id}`);
  return data;
};

export const restoreAdminAnnouncement = async (id: number): Promise<AnnouncementDetailResponse> => {
  const { data } = await api.patch<AnnouncementDetailResponse>(`/api/v1/admin/announcements/${id}/restore`);
  return data;
};
