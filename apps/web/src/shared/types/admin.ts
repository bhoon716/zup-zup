export type AdminTrafficRange = "LAST_24_HOURS" | "LAST_7_DAYS";

export interface AdminTrafficPointResponse {
  label: string;
  bucketStart: string;
  seatOpened: number;
  seatCancelled?: number;
  feedbackReply: number;
  announcement: number;
}

export interface AdminOverviewResponse {
  totalUsers: number;
  totalActiveSubscriptions: number;
  crawlingStatus: string;
  lastCrawledAt: string | null;
  serverTime: string;
}

export interface AdminDashboardSnapshotResponse {
  overview: AdminOverviewResponse;
  crawlTarget: AdminCrawlTargetResponse;
}

export type NotificationDeliveryChannel = "EMAIL" | "WEB" | "DISCORD";
export type NotificationDeliveryStatus = "PENDING" | "PROCESSING" | "SENT" | "DLQ" | "CANCELLED";

export interface AdminNotificationDeliveryResponse {
  id: number;
  outboxId: number;
  courseKey: string;
  courseName: string;
  channel: NotificationDeliveryChannel;
  status: NotificationDeliveryStatus;
  attempts: number;
  lastError: string | null;
  lastErrorReason: string | null;
  deadLetteredAt: string | null;
  idempotencyKeyRetained: boolean;
}

export interface NotificationDeliveryReplayRequest {
  forceSentReplay?: boolean;
}

export interface AdminCrawlTargetRequest {
  year: string;
  semester: string;
}

export interface AdminCrawlTargetResponse {
  year: string;
  semester: string;
}
