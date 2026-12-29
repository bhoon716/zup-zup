import { describe, it, expect, vi, beforeEach } from "vitest";
import { AxiosError } from "axios";
import { useAuthStore } from "./useAuthStore";
import * as userApi from "@/features/user/api/user.api";
import type { User } from "@/shared/types/api";
import { resetSessionState } from "@/shared/api/client";

vi.mock("@/shared/api/client", () => ({ resetSessionState: vi.fn() }));

vi.mock("@/features/user/api/user.api", () => ({
  getMyProfile: vi.fn(),
}));

describe("useAuthStore", () => {
  beforeEach(() => {
    useAuthStore.getState().logout();
    vi.clearAllMocks();
    useAuthStore.persist.clearStorage();

    useAuthStore.setState({
      user: null,
      isAuthenticated: false,
      isLoading: true,
      isLoginModalOpen: false,
      hasCheckedSession: false,
      lastProfileCheckAt: 0,
    });
  });

  it("persisted 사용자를 복원해도 서버 검증 전에는 인증 완료로 취급하지 않는다", async () => {
    const restoredUser: User = {
      id: 1,
      email: "restored@test.com",
      name: "복원 사용자",
      role: "ADMIN",
      emailEnabled: false,
      webPushEnabled: false,
      discordEnabled: false,
      onboardingCompleted: false,
    };
    await useAuthStore.persist.getOptions().storage?.setItem("auth-storage", {
      state: { user: restoredUser },
      version: 0,
    });

    await useAuthStore.persist.rehydrate();

    expect(useAuthStore.getState()).toMatchObject({
      user: restoredUser,
      isAuthenticated: false,
      isLoading: false,
      hasCheckedSession: false,
      lastProfileCheckAt: 0,
    });
  });

  it("setUser를 호출하면 사용자 정보와 인증 상태가 업데이트된다", () => {
    const user: User = {
      id: 1,
      email: "test@test.com",
      name: "홍길동",
      role: "USER",
      emailEnabled: false,
      webPushEnabled: false,
      discordEnabled: false,
      onboardingCompleted: true,
    };
    useAuthStore.getState().setUser(user);

    const state = useAuthStore.getState();
    expect(state.user).toEqual(user);
    expect(state.isAuthenticated).toBe(true);
    expect(state.isLoading).toBe(false);
    expect(resetSessionState).toHaveBeenCalledTimes(1);
    useAuthStore.getState().setUser({ ...user, name: "수정된 이름" });
    expect(resetSessionState).toHaveBeenCalledTimes(1);
    useAuthStore.getState().setUser(null);
    expect(resetSessionState).toHaveBeenCalledTimes(2);
  });

  it("checkSession 성공 시 사용자 정보를 저장하고 인증 상태를 true로 설정한다", async () => {
    const user: User = {
      id: 1,
      email: "test@test.com",
      name: "홍길동",
      role: "USER",
      emailEnabled: false,
      webPushEnabled: false,
      discordEnabled: false,
      onboardingCompleted: true,
    };
    vi.mocked(userApi.getMyProfile).mockResolvedValue(user as User);

    await useAuthStore.getState().checkSession();

    expect(userApi.getMyProfile).toHaveBeenCalledWith({ silentAuthFailure: true });
    const state = useAuthStore.getState();
    expect(state.user).toEqual(user);
    expect(state.isAuthenticated).toBe(true);
    expect(state.isLoading).toBe(false);
  });

  it("로컬 인증 상태가 남아 있어도 서버 세션을 다시 검증한다", async () => {
    const staleUser: User = {
      id: 1,
      email: "stale@test.com",
      name: "이전 사용자",
      role: "USER",
      emailEnabled: false,
      webPushEnabled: false,
      discordEnabled: false,
      onboardingCompleted: true,
    };
    useAuthStore.setState({
      user: staleUser,
      isAuthenticated: true,
      isLoading: false,
    });
    vi.mocked(userApi.getMyProfile).mockRejectedValue(
      new AxiosError("Unauthorized", undefined, undefined, undefined, {
        status: 401,
        statusText: "Unauthorized",
        headers: {},
        config: { headers: {} } as never,
        data: { message: "인증이 필요합니다." },
      }),
    );

    await useAuthStore.getState().checkSession();

    expect(userApi.getMyProfile).toHaveBeenCalledTimes(1);
    expect(useAuthStore.getState()).toMatchObject({
      user: null,
      isAuthenticated: false,
      isLoading: false,
    });
  });

  it("checkSession이 동시에 여러 번 호출되어도 프로필 요청은 한 번만 보낸다", async () => {
    let resolveProfile!: (value: User) => void;
    const profilePromise = new Promise<User>((resolve) => {
      resolveProfile = resolve;
    });

    vi.mocked(userApi.getMyProfile).mockReturnValue(profilePromise);

    const firstCall = useAuthStore.getState().checkSession();
    const secondCall = useAuthStore.getState().checkSession();

    resolveProfile({
      id: 1,
      email: "test@test.com",
      name: "홍길동",
      role: "USER",
      emailEnabled: false,
      webPushEnabled: false,
      discordEnabled: false,
      onboardingCompleted: true,
    });

    await Promise.all([firstCall, secondCall]);

    const state = useAuthStore.getState();
    expect(userApi.getMyProfile).toHaveBeenCalledTimes(1);
    expect(state.isAuthenticated).toBe(true);
    expect(state.isLoading).toBe(false);
  });

  it.each(["logout", "account-change"])(
    "상태 변경 후 늦게 도착한 세션 응답은 현재 사용자를 덮어쓰지 않는다 (%s)",
    async (action) => {
      let resolveProfile!: (value: User) => void;
      const profilePromise = new Promise<User>((resolve) => {
        resolveProfile = resolve;
      });

      vi.mocked(userApi.getMyProfile).mockReturnValue(profilePromise);

      const pendingSessionCheck = useAuthStore.getState().checkSession();
      const previousUser: User = {
        id: 1,
        email: "test@test.com",
        name: "홍길동",
        role: "USER",
        emailEnabled: false,
        webPushEnabled: false,
        discordEnabled: false,
        onboardingCompleted: true,
      };
      const currentUser =
        action === "account-change" ? { ...previousUser, id: 2, email: "next@test.com" } : null;
      if (action === "logout") useAuthStore.getState().logout();
      else useAuthStore.getState().setUser(currentUser);
      resolveProfile(previousUser);

      await pendingSessionCheck;

      const state = useAuthStore.getState();
      expect(state.user).toEqual(currentUser);
      expect(state.isAuthenticated).toBe(currentUser !== null);
      expect(state.isLoading).toBe(false);
    },
  );

  it("checkSession 실패 시 인증 상태를 false로 설정한다", async () => {
    vi.mocked(userApi.getMyProfile).mockRejectedValue(
      new AxiosError("Unauthorized", undefined, undefined, undefined, {
        status: 401,
        statusText: "Unauthorized",
        headers: {},
        config: { headers: {} } as never,
        data: { message: "인증이 필요합니다." },
      }),
    );

    await useAuthStore.getState().checkSession();

    const state = useAuthStore.getState();
    expect(state.user).toBeNull();
    expect(state.isAuthenticated).toBe(false);
    expect(state.isLoading).toBe(false);
  });

  it.each([403, 503])(
    "401이 아닌 오류에서는 복원된 사용자를 보존하되 인증 완료로 승격하지 않는다 (%s)",
    async (status) => {
      vi.useFakeTimers();
      try {
        const user: User = {
          id: 1,
          email: "test@test.com",
          name: "홍길동",
          role: "USER",
          emailEnabled: false,
          webPushEnabled: false,
          discordEnabled: false,
          onboardingCompleted: true,
        };
        useAuthStore.setState({ user, isAuthenticated: false, isLoading: false });
        vi.mocked(userApi.getMyProfile).mockRejectedValue(
          new AxiosError("Server Error", undefined, undefined, undefined, {
            status,
            statusText: "Service Unavailable",
            headers: {},
            config: { headers: {} } as never,
            data: { message: "잠시 후 다시 시도해 주세요." },
          }),
        );

        const sessionCheck = useAuthStore.getState().checkSession();
        await vi.advanceTimersByTimeAsync(1_000);
        await sessionCheck;

        expect(userApi.getMyProfile).toHaveBeenCalledTimes(3);
        expect(useAuthStore.getState()).toMatchObject({
          user,
          isAuthenticated: false,
          isLoading: false,
        });
      } finally {
        vi.useRealTimers();
      }
    },
  );

  it("일시적인 서버 오류 후 자동 재시도에서 성공하면 인증 상태를 복구한다", async () => {
    vi.useFakeTimers();
    try {
      const user: User = {
        id: 1,
        email: "test@test.com",
        name: "홍길동",
        role: "USER",
        emailEnabled: false,
        webPushEnabled: false,
        discordEnabled: false,
        onboardingCompleted: true,
      };
      useAuthStore.setState({ user, isAuthenticated: false, isLoading: false });
      vi.mocked(userApi.getMyProfile)
        .mockRejectedValueOnce(
          new AxiosError("Server Error", undefined, undefined, undefined, {
            status: 503,
            statusText: "Service Unavailable",
            headers: {},
            config: { headers: {} } as never,
            data: { message: "잠시 후 다시 시도해 주세요." },
          }),
        )
        .mockResolvedValueOnce(user as User);

      const sessionCheck = useAuthStore.getState().checkSession();
      await vi.advanceTimersByTimeAsync(1_000);
      await sessionCheck;

      expect(userApi.getMyProfile).toHaveBeenCalledTimes(2);
      expect(useAuthStore.getState()).toMatchObject({
        user,
        isAuthenticated: true,
        isLoading: false,
      });
    } finally {
      vi.useRealTimers();
    }
  });

  it("로그아웃하면 예약된 세션 재시도를 취소한다", async () => {
    vi.useFakeTimers();
    try {
      const user: User = {
        id: 1,
        email: "test@test.com",
        name: "홍길동",
        role: "USER",
        emailEnabled: false,
        webPushEnabled: false,
        discordEnabled: false,
        onboardingCompleted: true,
      };
      useAuthStore.setState({ user, isAuthenticated: false, isLoading: false });
      vi.mocked(userApi.getMyProfile)
        .mockRejectedValueOnce(
          new AxiosError("Server Error", undefined, undefined, undefined, {
            status: 503,
            statusText: "Service Unavailable",
            headers: {},
            config: { headers: {} } as never,
            data: { message: "잠시 후 다시 시도해 주세요." },
          }),
        )
        .mockResolvedValueOnce(user as User);

      const sessionCheck = useAuthStore.getState().checkSession();
      await vi.advanceTimersByTimeAsync(0);
      expect(userApi.getMyProfile).toHaveBeenCalledTimes(1);

      useAuthStore.getState().logout();
      await vi.advanceTimersByTimeAsync(1_000);
      await sessionCheck;

      expect(userApi.getMyProfile).toHaveBeenCalledTimes(1);
      expect(useAuthStore.getState()).toMatchObject({
        user: null,
        isAuthenticated: false,
        isLoading: false,
      });
    } finally {
      vi.useRealTimers();
    }
  });

  it("logout 호출 시 상태가 초기화된다", () => {
    const user: User = {
      id: 1,
      email: "test@test.com",
      name: "홍길동",
      role: "USER",
      emailEnabled: false,
      webPushEnabled: false,
      discordEnabled: false,
      onboardingCompleted: true,
    };
    useAuthStore.setState({ user, isAuthenticated: true });

    useAuthStore.getState().logout();

    const state = useAuthStore.getState();
    expect(state.user).toBeNull();
    expect(state.isAuthenticated).toBe(false);
    expect(resetSessionState).toHaveBeenCalledTimes(1);
  });
});

describe("중앙 프로필 갱신", () => {
  const user: User = {
    id: 1,
    email: "user@example.invalid",
    name: "사용자",
    role: "USER",
    emailEnabled: true,
    webPushEnabled: false,
    discordEnabled: false,
    onboardingCompleted: true,
  };

  beforeEach(() => {
    useAuthStore.getState().logout();
    vi.resetAllMocks();
  });

  it("같은 정책의 진행 중 요청은 공유하고 완료된 요청은 보관하지 않는다", async () => {
    let finish!: (value: User) => void;
    vi.mocked(userApi.getMyProfile).mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    const first = useAuthStore.getState().refreshUser();
    const second = useAuthStore.getState().refreshUser();
    expect(userApi.getMyProfile).toHaveBeenCalledTimes(1);
    finish(user);
    await Promise.all([first, second]);
    vi.mocked(userApi.getMyProfile).mockResolvedValueOnce(user);
    await useAuthStore.getState().refreshUser();
    expect(userApi.getMyProfile).toHaveBeenCalledTimes(2);
  });

  it("silent bootstrap과 일반 요청은 실패 정책을 분리하되 같은 사용자 상태를 갱신한다", async () => {
    let finishSilent!: (value: User) => void;
    let finishRegular!: (value: User) => void;
    vi.mocked(userApi.getMyProfile)
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finishSilent = resolve;
        }),
      )
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finishRegular = resolve;
        }),
      );
    const silent = useAuthStore.getState().refreshUser({ silentAuthFailure: true });
    const regular = useAuthStore.getState().refreshUser();
    expect(userApi.getMyProfile).toHaveBeenNthCalledWith(1, { silentAuthFailure: true });
    expect(userApi.getMyProfile).toHaveBeenNthCalledWith(2, {});
    finishSilent(user);
    await silent;
    finishRegular({ ...user, name: "최신 사용자" });
    await regular;
    expect(useAuthStore.getState().user).toEqual(user);
  });

  it.each(["logout", "account-change", "profile-update"])(
    "상태 변경 전 시작한 조회는 늦게 성공해도 현재 사용자를 덮지 않는다 (%s)",
    async (action) => {
      useAuthStore.getState().setUser(user);
      let finish!: (value: User) => void;
      vi.mocked(userApi.getMyProfile).mockReturnValueOnce(
        new Promise((resolve) => {
          finish = resolve;
        }),
      );
      const request = useAuthStore.getState().refreshUser();
      const expected =
        action === "logout"
          ? null
          : { ...user, id: action === "account-change" ? 2 : 1, name: "현재 사용자" };
      if (action === "logout") useAuthStore.getState().logout();
      else useAuthStore.getState().setUser(expected);
      finish(user);
      if (action === "profile-update") await expect(request).resolves.toEqual(expected);
      else await expect(request).rejects.toHaveProperty("code", "ERR_CANCELED");
      expect(useAuthStore.getState().user).toEqual(expected);
    },
  );
  it("다른 계정의 프로필이 먼저 확인되면 이전 계정 조회는 현재 계정을 덮지 않는다", async () => {
    useAuthStore.getState().setUser(user);
    let finishOld!: (value: User) => void;
    const nextUser = { ...user, id: 2, name: "새 계정" };
    vi.mocked(userApi.getMyProfile)
      .mockReturnValueOnce(
        new Promise((resolve) => {
          finishOld = resolve;
        }),
      )
      .mockResolvedValueOnce(nextUser);
    const oldRequest = useAuthStore.getState().refreshUser({ silentAuthFailure: true });
    await useAuthStore.getState().refreshUser();
    finishOld(user);
    await expect(oldRequest).rejects.toHaveProperty("code", "ERR_CANCELED");
    expect(useAuthStore.getState().user).toEqual(nextUser);
  });
});
