import { render, screen } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";

import { HomeSession } from "./home-session";

const { mockAuthState, mockUseDashboardSnapshot } = vi.hoisted(() => ({
  mockAuthState: {
    user: null as null | { id: number; email: string; name: string; role: string },
    isAuthenticated: false,
    isLoading: false,
  },
  mockUseDashboardSnapshot: vi.fn(),
}));

vi.mock("@/features/dashboard/hooks/useDashboard", () => ({
  useDashboardSnapshot: (options: unknown) => mockUseDashboardSnapshot(options),
}));

vi.mock("@/widgets/home/dashboard", () => ({
  Dashboard: () => <div data-testid="dashboard" />,
}));

vi.mock("lucide-react", () => ({
  Loader2: () => <div data-testid="auth-loader" />,
}));

vi.mock("@/features/auth/store/useAuthStore", () => ({
  useAuthStore: (selector: (state: typeof mockAuthState) => unknown) => selector(mockAuthState),
}));

function renderHome(hasSessionCookie = false) {
  return render(
    <HomeSession hasSessionCookie={hasSessionCookie}>
      <div data-testid="home-landing" />
    </HomeSession>,
  );
}

describe("HomeSession", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockAuthState.user = null;
    mockAuthState.isAuthenticated = false;
    mockAuthState.isLoading = false;
    mockUseDashboardSnapshot.mockReturnValue({
      data: null,
      isLoading: false,
      isError: false,
    });
  });

  it("게스트 상태에서는 인증 대시보드 요청을 비활성화한다", () => {
    mockAuthState.isLoading = true;

    renderHome();

    expect(mockUseDashboardSnapshot).toHaveBeenCalledWith({ enabled: false });
    expect(screen.getByTestId("home-landing")).toBeInTheDocument();
  });

  it("세션 쿠키가 있으면 인증 결과가 오기 전까지 대시보드를 조회하지 않는다", () => {
    mockAuthState.isLoading = true;

    renderHome(true);

    expect(mockUseDashboardSnapshot).toHaveBeenCalledWith({ enabled: false });
    expect(screen.getByRole("status")).toBeInTheDocument();
    expect(screen.queryByTestId("home-landing")).not.toBeInTheDocument();
  });

  it("복원된 미검증 사용자의 세션 확인 중에는 게스트 화면을 노출하지 않는다", () => {
    mockAuthState.user = {
      id: 1,
      email: "restored@test.com",
      name: "복원 사용자",
      role: "USER",
    };

    renderHome();

    expect(mockUseDashboardSnapshot).toHaveBeenCalledWith({ enabled: false });
    expect(screen.getByTestId("auth-loader")).toBeInTheDocument();
    expect(screen.queryByTestId("home-landing")).not.toBeInTheDocument();
    expect(screen.queryByTestId("dashboard")).not.toBeInTheDocument();
  });

  it("서버 검증된 사용자에게는 인증 대시보드 요청을 활성화한다", () => {
    mockAuthState.user = {
      id: 1,
      email: "verified@test.com",
      name: "검증 사용자",
      role: "USER",
    };
    mockAuthState.isAuthenticated = true;
    mockUseDashboardSnapshot.mockReturnValue({
      data: {},
      isLoading: false,
      isError: false,
    });

    renderHome();

    expect(mockUseDashboardSnapshot).toHaveBeenCalledWith({ enabled: true });
    expect(screen.getByTestId("dashboard")).toBeInTheDocument();
  });
});
