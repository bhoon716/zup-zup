import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "@/shared/api/client";
import { setWishlist } from "./wishlist.api";

vi.mock("@/shared/api/client", () => ({
  default: { put: vi.fn(), delete: vi.fn() },
}));

describe("setWishlist", () => {
  beforeEach(() => vi.clearAllMocks());

  it("좋아요 추가는 인코딩한 강의 키로 PUT을 보내고 저장된 값을 받는다", async () => {
    const saved = { id: 31, courseKey: "강의 /+?" };
    vi.mocked(api.put).mockResolvedValue({ status: 200, data: saved });
    await expect(setWishlist("강의 /+?", true)).resolves.toEqual(saved);
    expect(api.put).toHaveBeenCalledWith("/api/v1/wishlist/%EA%B0%95%EC%9D%98%20%2F%2B%3F");
    expect(api.delete).not.toHaveBeenCalled();
  });

  it("좋아요 해제는 인코딩한 강의 키로 DELETE를 보내고 빈 응답을 받는다", async () => {
    vi.mocked(api.delete).mockResolvedValue({ status: 204 });
    await expect(setWishlist("강의 /+?", false)).resolves.toBeNull();
    expect(api.delete).toHaveBeenCalledWith("/api/v1/wishlist/%EA%B0%95%EC%9D%98%20%2F%2B%3F");
    expect(api.put).not.toHaveBeenCalled();
  });
});
