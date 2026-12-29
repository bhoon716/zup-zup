import { localizedErrorMessage } from "@/shared/lib/error-message";
import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import * as subscriptionApi from "@/features/subscription/api/subscription.api";
import { toast } from "sonner";
import { type AxiosError } from "axios";

import { useUser } from "@/features/user/hooks/useUser";
import type { User } from "@/shared/types/api";

const subscriptionKey = ["subscriptions"] as const;

export const useSubscriptions = (enabled = true, initialUser?: User | null) => {
  const { data: user } = useUser({ enabled: enabled && initialUser === undefined });
  const resolvedUser = initialUser !== undefined ? initialUser : user;

  return useQuery({
    queryKey: subscriptionKey,
    queryFn: async () => {
      const response = await subscriptionApi.getMySubscriptions();
      return response ?? null;
    },
    enabled: enabled && !!resolvedUser,
  });
};

function useSubscriptionMutation<Input, Result>(
  mutationFn: (input: Input) => Promise<Result>,
  success: string,
  failure: string,
) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: subscriptionKey });
      toast.success(success);
    },
    onError: (error: AxiosError<{ message: string }>) => {
      toast.error(localizedErrorMessage(error.response?.data?.message, failure));
    },
  });
}

export const useSubscribe = () =>
  useSubscriptionMutation(subscriptionApi.subscribe, "구독이 완료되었습니다", "구독 신청에 실패했습니다");
export const useUnsubscribe = () =>
  useSubscriptionMutation(subscriptionApi.unsubscribe, "구독이 취소되었습니다", "구독 취소에 실패했습니다");
export const useUnsubscribeAll = () =>
  useSubscriptionMutation<void, void>(
    () => subscriptionApi.unsubscribeAll(),
    "모든 구독이 취소되었습니다",
    "모든 구독 취소에 실패했습니다",
  );
