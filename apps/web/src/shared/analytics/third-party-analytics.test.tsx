import { StrictMode } from "react";
import { render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ThirdPartyAnalytics } from "./third-party-analytics";
import * as onboardingEvents from "./onboarding-events";

const navigation = vi.hoisted(() => ({ pathname: "/feedbacks" }));

vi.mock("next/navigation", () => ({
  usePathname: () => navigation.pathname,
}));

vi.mock("next/script", () => ({
  default: ({ strategy, ...props }: React.ComponentProps<"script"> & { strategy?: string }) => {
    void strategy;
    return <script {...props} />;
  },
}));

describe("ThirdPartyAnalytics", () => {
  beforeEach(() => {
    navigation.pathname = "/feedbacks";
    vi.spyOn(onboardingEvents, "initializeOnboardingAnalytics");
    window.history.replaceState({}, "", "/feedbacks?token=secret&message=private");
    delete window.gtag;
    Reflect.deleteProperty(window, "clarity");
    window.dataLayer = [];
  });
  afterEach(() => vi.restoreAllMocks());

  it("production에서 설정된 Clarity와 GA4만 한 번 초기화한다", () => {
    const { rerender } = render(
      <ThirdPartyAnalytics
        environment="production"
        clarityProjectId="clarity123"
        gaMeasurementId="G-ABC123"
      />,
    );

    expect(screen.getAllByTestId("clarity-script")).toHaveLength(1);
    expect(screen.getAllByTestId("ga-loader")).toHaveLength(1);
    expect(screen.getByTestId("clarity-script")).toHaveAttribute(
      "src",
      "https://www.clarity.ms/tag/clarity123",
    );
    expect(document.querySelector("script:not([src])")).toBeNull();
    expect(onboardingEvents.initializeOnboardingAnalytics).toHaveBeenCalledWith("G-ABC123");
    expect(screen.getByTestId("ga-loader")).toHaveAttribute(
      "src",
      "https://www.googletagmanager.com/gtag/js?id=G-ABC123",
    );

    rerender(
      <ThirdPartyAnalytics
        environment="production"
        clarityProjectId="clarity123"
        gaMeasurementId="G-ABC123"
      />,
    );

    expect(screen.getAllByTestId("clarity-script")).toHaveLength(1);
    expect(screen.getAllByTestId("ga-loader")).toHaveLength(1);
  });

  it.each(["development", "test", "preview"])("%s 환경에서는 외부 분석 스크립트를 렌더링하지 않는다", (environment) => {
    render(
      <ThirdPartyAnalytics
        environment={environment}
        clarityProjectId="clarity123"
        gaMeasurementId="G-ABC123"
      />,
    );

    expect(screen.queryByTestId("clarity-script")).not.toBeInTheDocument();
    expect(screen.queryByTestId("ga-loader")).not.toBeInTheDocument();
    expect(onboardingEvents.initializeOnboardingAnalytics).not.toHaveBeenCalled();
  });

  it("production이어도 ID가 없거나 형식이 잘못되면 해당 공급자를 초기화하지 않는다", () => {
    render(
      <ThirdPartyAnalytics
        environment="production"
        clarityProjectId=""
        gaMeasurementId="not-a-ga-id"
      />,
    );

    expect(screen.queryByTestId("clarity-script")).not.toBeInTheDocument();
    expect(screen.queryByTestId("ga-loader")).not.toBeInTheDocument();
  });

  it("GA4 page_view에는 query나 사용자 식별값 없이 경로만 전송한다", async () => {
    render(
      <ThirdPartyAnalytics
        environment="production"
        clarityProjectId=""
        gaMeasurementId="G-ABC123"
      />,
    );

    await waitFor(() => expect(window.dataLayer.length).toBeGreaterThan(0));
    const pageView = window.dataLayer
      .map((entry) => Array.from(entry))
      .find((entry) => entry[0] === "event" && entry[1] === "page_view");

    expect(pageView?.[2]).toEqual({
      page_location: "http://localhost:3000/feedbacks",
      page_path: "/feedbacks",
      send_to: "G-ABC123",
    });
    expect(JSON.stringify(pageView)).not.toContain("token");
    expect(JSON.stringify(pageView)).not.toContain("private");
  });

  it("GA4는 개인정보 옵션을 적용한 뒤 페이지 조회를 전송하고 경로가 바뀔 때만 다시 전송한다", () => {
    const analytics = (
      <ThirdPartyAnalytics
        environment="production"
        gaMeasurementId="G-ABC123"
      />
    );
    const { rerender } = render(analytics);
    const commands = () => window.dataLayer.map((entry) => Array.from(entry));

    expect(window.dataLayer.map((entry) => Object.prototype.toString.call(entry))).toEqual([
      "[object Arguments]", "[object Arguments]", "[object Arguments]",
    ]);
    expect(commands().map(([command]) => command)).toEqual(["js", "config", "event"]);
    expect(commands()[1]).toEqual([
      "config",
      "G-ABC123",
      {
        allow_google_signals: false,
        allow_ad_personalization_signals: false,
        send_page_view: false,
      },
    ]);

    rerender(<ThirdPartyAnalytics environment="production" gaMeasurementId="G-ABC123" />);
    expect(commands()).toHaveLength(3);

    navigation.pathname = "/courses";
    rerender(<ThirdPartyAnalytics environment="production" gaMeasurementId="G-ABC123" />);
    expect(commands().map(([command]) => command)).toEqual(["js", "config", "event", "event"]);
    expect(commands()[3][2]).toMatchObject({ page_path: "/courses" });
    expect(onboardingEvents.initializeOnboardingAnalytics).toHaveBeenCalledTimes(1);
  });

  it("외부 스크립트 실행 전 Clarity 이벤트를 보관하고 StrictMode 재실행에서도 초기화는 한 번만 한다", () => {
    render(
      <StrictMode>
        <ThirdPartyAnalytics environment="production" clarityProjectId="clarity123" gaMeasurementId="G-ABC123" />
      </StrictMode>,
    );

    type ClarityQueue = ((...args: unknown[]) => void) & { q?: IArguments[] };
    const clarity = Reflect.get(window, "clarity") as ClarityQueue | undefined;
    expect(typeof clarity).toBe("function");
    clarity?.("event", "client_error");
    expect(clarity?.q?.map((entry) => Array.from(entry))).toEqual([["event", "client_error"]]);
    expect(Object.prototype.toString.call(clarity?.q?.[0])).toBe("[object Arguments]");
    expect(window.dataLayer.map((entry) => entry[0])).toEqual(["js", "config", "event"]);
    expect(onboardingEvents.initializeOnboardingAnalytics).toHaveBeenCalledTimes(1);
  });

  it("허용 형식 밖의 구분 문자가 포함된 분석 ID로 스크립트를 만들지 않는다", () => {
    render(
      <ThirdPartyAnalytics
        environment="production"
        clarityProjectId="clarity123/other"
        gaMeasurementId="G-ABC123&extra"
      />,
    );

    expect(document.querySelector("script")).toBeNull();
    expect(window.dataLayer).toHaveLength(0);
    expect(Reflect.get(window, "clarity")).toBeUndefined();
  });
});
