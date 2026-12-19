"use client";

import { useEffect, useLayoutEffect, useRef } from "react";
import { usePathname } from "next/navigation";
import Script from "next/script";
import { initializeOnboardingAnalytics } from "./onboarding-events";

const CLARITY_PROJECT_ID_PATTERN = /^[a-z0-9]+$/i;
const GA_MEASUREMENT_ID_PATTERN = /^G-[a-z0-9]+$/i;

type DataLayerEntry = IArguments | unknown[];
type ClarityCommand = ((...args: unknown[]) => void) & { q?: IArguments[] };

declare global {
  interface Window {
    dataLayer: DataLayerEntry[];
    gtag?: (...args: unknown[]) => void;
    clarity?: ClarityCommand;
  }
}

interface ThirdPartyAnalyticsProps {
  environment: string;
  clarityProjectId?: string;
  gaMeasurementId?: string;
}

function validId(value: string | undefined, pattern: RegExp) {
  const normalized = value?.trim();
  return normalized && pattern.test(normalized) ? normalized : undefined;
}

export function buildSanitizedPageView(pathname: string, origin: string, measurementId: string) {
  return {
    page_location: `${origin}${pathname}`,
    page_path: pathname,
    send_to: measurementId,
  };
}

function GooglePageViews({ measurementId }: { measurementId: string }) {
  const pathname = usePathname();
  const configuredId = useRef<string>(undefined);
  const lastPageView = useRef<string>(undefined);

  useEffect(() => {
    window.dataLayer = window.dataLayer || [];
    window.gtag ??= function () {
      // eslint-disable-next-line prefer-rest-params -- Google 태그는 공식 스니펫에서 arguments를 큐에 넣는다.
      window.dataLayer.push(arguments);
    };
    if (configuredId.current !== measurementId) {
      window.gtag("js", new Date());
      window.gtag("config", measurementId, {
        allow_ad_personalization_signals: false,
        allow_google_signals: false,
        send_page_view: false,
      });
      initializeOnboardingAnalytics(measurementId);
      configuredId.current = measurementId;
      lastPageView.current = undefined;
    }

    if (lastPageView.current === pathname) return;
    lastPageView.current = pathname;
    window.gtag(
      "event",
      "page_view",
      buildSanitizedPageView(pathname, window.location.origin, measurementId),
    );
  }, [measurementId, pathname]);

  return null;
}

function ClarityLoader({ projectId }: { projectId: string }) {
  useLayoutEffect(() => {
    if (window.clarity) return;

    // 외부 스크립트 실행 전 호출도 공급사 대기열에 쌓는다.
    const queue: ClarityCommand = function () {
      // eslint-disable-next-line prefer-rest-params -- Clarity 스니펫과 동일한 명령 형태를 유지한다.
      (queue.q ??= []).push(arguments);
    };
    window.clarity = queue;
  }, []);

  return (
    <Script
      id="microsoft-clarity"
      data-testid="clarity-script"
      strategy="afterInteractive"
      src={`https://www.clarity.ms/tag/${encodeURIComponent(projectId)}`}
    />
  );
}

export function ThirdPartyAnalytics({
  environment,
  clarityProjectId,
  gaMeasurementId,
}: ThirdPartyAnalyticsProps) {
  if (environment !== "production") {
    return null;
  }

  const clarityId = validId(clarityProjectId, CLARITY_PROJECT_ID_PATTERN);
  const gaId = validId(gaMeasurementId, GA_MEASUREMENT_ID_PATTERN);

  return (
    <>
      {clarityId ? <ClarityLoader projectId={clarityId} /> : null}
      {gaId ? (
        <>
          <Script
            data-testid="ga-loader"
            src={`https://www.googletagmanager.com/gtag/js?id=${encodeURIComponent(gaId)}`}
            strategy="afterInteractive"
          />
          <GooglePageViews measurementId={gaId} />
        </>
      ) : null}
    </>
  );
}
