import api from "@/shared/api/client";
import type { WishlistResponse } from "@/shared/types/api";

const wishlistPath = "/api/v1/wishlist";

export const getMyWishlist = async (signal?: AbortSignal): Promise<WishlistResponse[]> => {
  const { data } = await api.get<WishlistResponse[]>(wishlistPath, { signal });
  return data;
};

export const setWishlist = async (courseKey: string, wished: boolean): Promise<WishlistResponse | null> => {
  const path = `${wishlistPath}/${encodeURIComponent(courseKey)}`;
  if (wished) {
    const { data } = await api.put<WishlistResponse>(path);
    return data;
  }
  await api.delete<void>(path);
  return null;
};
