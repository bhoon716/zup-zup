import { describe, expect, it, vi } from "vitest";

import api from "@/shared/api/client";
import { getMyProfile, unregisterDevice } from "./user.api";

vi.mock("@/shared/api/client", () => ({
  default: { get: vi.fn(), delete: vi.fn() },
}));

describe("user.api", () => {
  it("동시 프로필 요청은 bootstrap에만 인증 실패 후속 처리를 억제한다", async () => {
    const user = { id: 1, name: "테스터" };
    vi.mocked(api.get).mockResolvedValue({ data: user });

    const results = await Promise.all([getMyProfile({ silentAuthFailure: true }), getMyProfile()]);

    expect(api.get).toHaveBeenCalledTimes(2);
    expect(api.get).toHaveBeenNthCalledWith(1, "/api/v1/users/me", { silentAuthFailure: true });
    expect(api.get).toHaveBeenNthCalledWith(2, "/api/v1/users/me");
    expect(results).toEqual([user, user]);
  });

  it("unregisterDevice는 토큰을 URL이 아닌 요청 본문으로 삭제 요청을 보낸다", async () => {
    vi.mocked(api.delete).mockResolvedValue({ data: undefined });
    await unregisterDevice("token/with?unsafe=value");

    expect(api.delete).toHaveBeenCalledWith("/api/v1/users/devices", {
      data: { token: "token/with?unsafe=value" },
    });
  });
});
