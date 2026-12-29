import api from "@/shared/api/client";
import { getPage } from "@/shared/api/pagination";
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
} from "@/shared/types/api";

const adminPath = "/api/v1/admin";

export const getDashboardSnapshot = async (): Promise<AdminDashboardSnapshotResponse> => {
  const { data } = await api.get<AdminDashboardSnapshotResponse>(`${adminPath}/dashboard`);
  return data;
};

export const getNotificationTraffic = async (
  range: AdminTrafficRange,
): Promise<AdminTrafficPointResponse[]> => {
  const { data } = await api.get<AdminTrafficPointResponse[]>(`${adminPath}/notifications/traffic`, {
    params: { range },
  });
  return data;
};

export const crawlCourses = async (): Promise<string> => {
  const { data } = await api.post<string>(`${adminPath}/courses/crawl`);
  return data;
};

export const crawlCoursesByTarget = async (request: AdminCrawlTargetRequest): Promise<string> => {
  const { data } = await api.post<string>(`${adminPath}/courses/crawl/target`, request);
  return data;
};

export const updateCrawlTarget = async (
  request: AdminCrawlTargetRequest,
): Promise<AdminCrawlTargetResponse> => {
  const { data } = await api.put<AdminCrawlTargetResponse>(`${adminPath}/courses/crawl-target`, request);
  return data;
};

export const sendTestNotification = async (): Promise<void> => {
  await api.post<void>(`${adminPath}/notifications/test`);
};

export const getAdminDlqNotificationDeliveries = async (
  page = 0,
): Promise<PageResponse<AdminNotificationDeliveryResponse>> => {
  return getPage<AdminNotificationDeliveryResponse>(`${adminPath}/notification-deliveries/dlq`, { page });
};

export const getAdminNotificationDelivery = async (
  deliveryId: number,
): Promise<AdminNotificationDeliveryResponse> => {
  const { data } = await api.get<AdminNotificationDeliveryResponse>(
    `${adminPath}/notification-deliveries/${deliveryId}`,
  );
  return data;
};

export const replayAdminNotificationDelivery = async (
  deliveryId: number,
  request: NotificationDeliveryReplayRequest = {},
): Promise<AdminNotificationDeliveryResponse> => {
  const { data } = await api.post<AdminNotificationDeliveryResponse>(
    `${adminPath}/notification-deliveries/${deliveryId}/replay`,
    request,
  );
  return data;
};

export const getAdminAnnouncements = async (page = 0): Promise<PageResponse<AnnouncementDetailResponse>> => {
  return getPage<AnnouncementDetailResponse>(`${adminPath}/announcements`, { page });
};

export const createAdminAnnouncement = async (
  request: AnnouncementRequest,
): Promise<AnnouncementDetailResponse> => {
  const { data } = await api.post<AnnouncementDetailResponse>(`${adminPath}/announcements`, request);
  return data;
};

export const updateAdminAnnouncement = async (
  id: number,
  request: AnnouncementRequest,
): Promise<AnnouncementDetailResponse> => {
  const { data } = await api.put<AnnouncementDetailResponse>(`${adminPath}/announcements/${id}`, request);
  return data;
};

export const deleteAdminAnnouncement = async (id: number): Promise<void> => {
  await api.delete<void>(`${adminPath}/announcements/${id}`);
};

export const restoreAdminAnnouncement = async (id: number): Promise<AnnouncementDetailResponse> => {
  const { data } = await api.patch<AnnouncementDetailResponse>(`${adminPath}/announcements/${id}/restore`);
  return data;
};
