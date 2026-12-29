import api from "@/shared/api/client";
import type { WishlistResponse } from "@/shared/types/api";

export const getMyWishlist = async (signal?: AbortSignal): Promise<WishlistResponse[]> => {
  const { data } = await api.get<WishlistResponse[]>("/api/v1/wishlist", { signal });
  return data;
};

export const setWishlist = async (courseKey: string, wished: boolean): Promise<WishlistResponse | null> => {
  const path = `/api/v1/wishlist/${encodeURIComponent(courseKey)}`;
  if (wished) {
    const { data } = await api.put<WishlistResponse>(path);
    return data;
  }
  await api.delete<WishlistResponse | null>(path);
  return null;
};
