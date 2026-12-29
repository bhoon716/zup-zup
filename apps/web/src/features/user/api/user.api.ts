import api from "@/shared/api/client";
import type {
  User,
  UserDeviceRequest,
  UserSettingsRequest,
  OnboardingRequest,
  EmailRequest,
  EmailVerificationRequest,
  UserDeviceResponse,
} from "@/shared/types/api";

const usersPath = "/api/v1/users";

export const completeOnboarding = async (request: OnboardingRequest): Promise<User> => {
  const { data } = await api.post<User>(`${usersPath}/onboard`, request);
  return data;
};

export const sendVerificationCode = async (request: EmailRequest): Promise<void> => {
  await api.post<void>(`${usersPath}/email/code`, request);
};

export const verifyEmail = async (request: EmailVerificationRequest): Promise<void> => {
  await api.post<void>(`${usersPath}/email/verify`, request);
};

interface MyProfileRequestOptions {
  silentAuthFailure?: boolean;
}

export const getMyProfile = async (options: MyProfileRequestOptions = {}): Promise<User> => {
  const { data } = options.silentAuthFailure
    ? await api.get<User>(`${usersPath}/me`, { silentAuthFailure: true })
    : await api.get<User>(`${usersPath}/me`);
  return data;
};

export const logout = async (): Promise<void> => {
  await api.post<void>("/api/auth/logout");
};

export const withdraw = async (): Promise<void> => {
  await api.delete<void>(`${usersPath}/me`);
};

export const getDevices = async (): Promise<UserDeviceResponse[]> => {
  const { data } = await api.get<UserDeviceResponse[]>(`${usersPath}/devices`);
  return data;
};

export const registerDevice = async (request: UserDeviceRequest): Promise<void> => {
  await api.post<void>(`${usersPath}/devices`, request);
};

export const deleteDevice = async (id: number): Promise<void> => {
  await api.delete<void>(`${usersPath}/devices/${id}`);
};

export const unregisterDevice = async (token: string): Promise<void> => {
  await api.delete<void>(`${usersPath}/devices`, { data: { token } });
};

export const updateSettings = async (request: UserSettingsRequest): Promise<User> => {
  const { data } = await api.patch<User>(`${usersPath}/settings`, request);
  return data;
};

export const unlinkDiscord = async (): Promise<void> => {
  await api.delete<void>(`${usersPath}/me/discord`);
};

export const sendTestNotification = async (): Promise<void> => {
  await api.post<void>("/api/v1/notifications/test");
};

export const sendOnboardingTestNotification = async (request: OnboardingRequest): Promise<void> => {
  await api.post<void>(`${usersPath}/notifications/test/onboarding`, request);
};
