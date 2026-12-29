import { type SearchSurface, trackWishlist } from "@/shared/analytics/course-events";
import { getApiErrorMessage } from "@/shared/api/error-message";
import { useQuery, useMutation, useMutationState, useQueryClient } from "@tanstack/react-query";
import * as wishlistApi from "@/features/wishlist/api/wishlist.api";
import { toast } from "sonner";
import { CanceledError } from "axios";
import { useAuthStore } from "@/features/auth/store/useAuthStore";
import type { User, WishlistResponse } from "@/shared/types/api";

const wishlistKey = (sessionVersion: number) => ["wishlist", sessionVersion] as const;
const wishlistMutationKey = ["wishlist", "set"] as const;

type WishlistIntent = { courseKey: string; wished: boolean };
type SessionWishlistIntent = WishlistIntent & { sessionVersion: number };

const isCurrentSession = ({ sessionVersion }: SessionWishlistIntent) =>
  useAuthStore.getState().sessionVersion === sessionVersion;

export const useWishlist = (
  enabled = true,
  initialUser?: User | null,
  initialWishlist?: WishlistResponse[],
) => {
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const sessionVersion = useAuthStore((state) => state.sessionVersion);
  const canFetch = initialUser !== undefined ? !!initialUser : isAuthenticated;

  return useQuery({
    queryKey: wishlistKey(sessionVersion),
    queryFn: ({ signal }) => wishlistApi.getMyWishlist(signal),
    initialData: canFetch ? initialWishlist : undefined,
    enabled: enabled && canFetch,
  });
};

export const useSetWishlist = (surface: SearchSurface = "search") => {
  const queryClient = useQueryClient();
  const sessionVersion = useAuthStore((state) => state.sessionVersion);
  const mutation = useMutation({
    mutationKey: wishlistMutationKey,
    mutationFn: (intent: SessionWishlistIntent) => {
      if (!isCurrentSession(intent)) throw new CanceledError();
      return wishlistApi.setWishlist(intent.courseKey, intent.wished);
    },
    onError: (err, intent) => {
      if (!isCurrentSession(intent)) return;
      const message = getApiErrorMessage(err, "좋아요 상태 변경에 실패했습니다");
      toast.error(message);
    },
    onSuccess: async (saved, intent) => {
      if (!isCurrentSession(intent)) return;
      trackWishlist(intent.wished, surface);
      const key = wishlistKey(intent.sessionVersion);
      await queryClient.cancelQueries({ queryKey: key, exact: true });
      if (!isCurrentSession(intent)) return;
      queryClient.setQueryData<WishlistResponse[]>(key, (current) => {
        if (!current) return current;
        const matches = (item: WishlistResponse) =>
          item.courseKey === intent.courseKey ||
          (saved !== null && (item.id === saved.id || item.courseKey === saved.courseKey));
        if (saved === null) return current.filter((item) => !matches(item));
        const existingIndex = current.findIndex(matches);
        if (existingIndex === -1) return [saved, ...current];
        return current.flatMap((item, index) =>
          index === existingIndex ? [saved] : matches(item) ? [] : [item],
        );
      });
      toast.success("좋아요 목록이 업데이트되었습니다.");
    },
    onSettled: (_data, _error, intent) => {
      if (isCurrentSession(intent)) {
        void queryClient.invalidateQueries({ queryKey: wishlistKey(intent.sessionVersion), exact: true });
      }
    },
  });

  const pendingIntents = useMutationState({
    filters: { mutationKey: wishlistMutationKey, status: "pending", exact: true },
    select: (entry) => entry.state.variables as SessionWishlistIntent,
  });

  const mutate = (intent: WishlistIntent) => {
    if (sessionVersion !== useAuthStore.getState().sessionVersion) return;
    const pending = queryClient.isMutating({
      mutationKey: wishlistMutationKey,
      exact: true,
      predicate: (entry) => {
        const active = entry.state.variables as SessionWishlistIntent;
        return active.sessionVersion === sessionVersion && active.courseKey === intent.courseKey;
      },
    });
    if (!pending) mutation.mutate({ ...intent, sessionVersion });
  };

  const pendingWishlist = new Map(
    pendingIntents
      .filter((intent) => intent.sessionVersion === sessionVersion)
      .map(({ courseKey, wished }) => [courseKey, wished]),
  );
  return { ...mutation, mutate, pendingWishlist };
};
