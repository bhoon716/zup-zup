import { expect, test } from "@playwright/test";

const GA_TEST_ID = "G-LOCALTEST";
const CLARITY_TEST_ID = "localtest";

test("분석 스크립트 요청이 지연되어도 태그 설정과 초기 이벤트를 큐에 보관한다", async ({
  page,
  context,
  baseURL,
}) => {
  test.skip(
    process.env.NEXT_PUBLIC_GA_MEASUREMENT_ID !== GA_TEST_ID ||
      process.env.NEXT_PUBLIC_CLARITY_PROJECT_ID !== CLARITY_TEST_ID,
    "빌드·테스트 환경에 분석 공급사의 가짜 ID를 지정해야 합니다.",
  );

  const origin = new URL(baseURL!).origin;
  const requests = new Set<string>();
  let release!: () => void;
  const loaderGate = new Promise<void>((resolve) => {
    release = resolve;
  });

  await context.route("**/*", async (route) => {
    const url = new URL(route.request().url());
    if (url.origin === origin) {
      if (url.pathname.startsWith("/api/")) return route.fulfill({ status: 401, json: {} });
      return route.continue();
    }

    if (url.href === `https://www.googletagmanager.com/gtag/js?id=${GA_TEST_ID}`) {
      requests.add("ga");
      await loaderGate;
      return route.fulfill({
        contentType: "application/javascript",
        body: "window.__localGaQueue = window.dataLayer.map((entry) => [Object.prototype.toString.call(entry), ...entry]);",
      });
    }
    if (url.href === `https://www.clarity.ms/tag/${CLARITY_TEST_ID}`) {
      requests.add("clarity");
      await loaderGate;
      return route.fulfill({
        contentType: "application/javascript",
        body: "window.__localClarityQueue = (window.clarity.q || []).map((entry) => [Object.prototype.toString.call(entry), ...entry]);",
      });
    }
    return route.abort();
  });

  try {
    await page.goto("/login?token=local-test-only", { waitUntil: "domcontentloaded" });
    await expect.poll(() => [...requests].sort()).toEqual(["clarity", "ga"]);
    await expect
      .poll(() =>
        page.evaluate(() =>
          window.dataLayer?.some((entry) => entry[0] === "event" && entry[1] === "page_view"),
        ),
      )
      .toBe(true);

    await page.evaluate(() => {
      if (!window.clarity) throw new Error("Clarity 대기열이 초기화되지 않았습니다.");
      window.clarity("event", "client_error");
    });
    expect(
      await page.evaluate(() =>
        Boolean(Reflect.get(window, "__localGaQueue") || Reflect.get(window, "__localClarityQueue")),
      ),
    ).toBe(false);
  } finally {
    release();
  }

  await expect
    .poll(() => page.evaluate(() => Reflect.get(window, "__localClarityQueue")))
    .toEqual([["[object Arguments]", "event", "client_error"]]);
  await expect
    .poll(() =>
      page.evaluate(() => {
        const queue = Reflect.get(window, "__localGaQueue") as unknown[][] | undefined;
        return queue?.filter(
          ([, command, name]) =>
            command === "js" || command === "config" || (command === "event" && name === "page_view"),
        );
      }),
    )
    .toEqual([
      ["[object Arguments]", "js", expect.anything()],
      [
        "[object Arguments]",
        "config",
        GA_TEST_ID,
        {
          allow_google_signals: false,
          allow_ad_personalization_signals: false,
          send_page_view: false,
          page_title: "줍줍",
          page_referrer: "",
          page_location: `${origin}/login`,
        },
      ],
      [
        "[object Arguments]",
        "event",
        "page_view",
        {
          page_location: `${origin}/login`,
          page_path: "/login",
          send_to: GA_TEST_ID,
        },
      ],
    ]);
});
