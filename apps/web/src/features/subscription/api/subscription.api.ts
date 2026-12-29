import api from "@/shared/api/client";
import type { Subscription, SubscriptionRequest } from "@/shared/types/api";

const subscriptionsPath = "/api/v1/subscriptions";

export const getMySubscriptions = async (): Promise<Subscription[]> => {
  const { data } = await api.get<Subscription[]>(subscriptionsPath);
  return data;
};

export const subscribe = async (request: SubscriptionRequest): Promise<Subscription> => {
  const { data } = await api.post<Subscription>(subscriptionsPath, request);
  return data;
};

export const unsubscribe = async (id: number): Promise<void> => {
  await api.delete<void>(`${subscriptionsPath}/${id}`);
};

export const unsubscribeAll = async (): Promise<void> => {
  await api.delete<void>(subscriptionsPath);
};
