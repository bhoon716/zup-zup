"use client";

import { useEffect, useLayoutEffect, useRef } from "react";
import { usePathname } from "next/navigation";
import Script from "next/script";
import { initializeAnalytics, buildSanitizedPageView } from "./ga-events";
import { captureSeatAlert } from "./course-events";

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

function GooglePageViews({ measurementId }: { measurementId: string }) {
  const pathname = usePathname();
  const configuredId = useRef<string>(undefined);
  const lastPageView = useRef<string>(undefined);

  useEffect(() => {
    if (Reflect.get(window, `ga-disable-${measurementId}`) === true) return;
    window.dataLayer = window.dataLayer || [];
    window.gtag ??= function () {
      // eslint-disable-next-line prefer-rest-params
      window.dataLayer.push(arguments);
    };
    if (configuredId.current !== measurementId) {
      window.gtag("js", new Date());
      window.gtag("config", measurementId, {
        allow_ad_personalization_signals: false,
        allow_google_signals: false,
        send_page_view: false,
        page_title: "줍줍",
        page_referrer: "",
        page_location: buildSanitizedPageView(pathname, window.location.origin, measurementId).page_location,
      });
      initializeAnalytics(measurementId);
      configuredId.current = measurementId;
      lastPageView.current = undefined;
    }

    captureSeatAlert();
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

    const queue: ClarityCommand = function () {
      // eslint-disable-next-line prefer-rest-params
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
