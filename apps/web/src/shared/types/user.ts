export interface User {
  id: number;
  email: string;
  name: string;
  role: string;
  notificationEmail?: string;
  emailEnabled: boolean;
  webPushEnabled: boolean;
  discordEnabled: boolean;
  discordId?: string;
  onboardingCompleted: boolean;
}

export interface OnboardingRequest {
  notificationEmail: string;
  emailEnabled: boolean;
  webPushEnabled: boolean;
  discordEnabled?: boolean;
}

export interface UserSettingsRequest {
  notificationEmail?: string;
  emailEnabled: boolean;
  webPushEnabled: boolean;
  discordEnabled: boolean;
}

export interface EmailRequest {
  email: string;
}

export interface EmailVerificationRequest {
  email: string;
  code: string;
}

export interface NotificationHistory {
  id: number;
  courseKey: string;
  title: string;
  message: string;
  channel?: "EMAIL" | "WEB" | "DISCORD";
  sentAt?: string;
  createdAt?: string;
}

export interface UserDeviceRequest {
  token: string;
  p256dh?: string;
  auth?: string;
  alias?: string;
}

export interface UserDeviceResponse {
  id: number;
  alias?: string;
  maskedToken: string;
  registeredAt: string;
}
