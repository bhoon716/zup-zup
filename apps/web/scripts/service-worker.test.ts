import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import vm from "node:vm";
import { describe, expect, it, vi } from "vitest";

type WorkerEvent = {
  notification?: { data: { url: string }; close: () => void };
  data?: { json: () => Record<string, unknown> };
  waitUntil: (work: Promise<unknown>) => void;
};
type ServiceWorkerEventHandler = (event: WorkerEvent) => void;

const serviceWorkerSource = readFileSync(resolve(process.cwd(), "public/sw.js"), "utf8");

function loadServiceWorker() {
  const listeners = new Map<string, ServiceWorkerEventHandler>();
  const showNotification = vi.fn().mockResolvedValue(undefined);
  const openWindow = vi.fn().mockResolvedValue(undefined);

  const workerScope = {
    addEventListener: (type: string, listener: ServiceWorkerEventHandler) => listeners.set(type, listener),
    skipWaiting: vi.fn(),
    clients: {
      claim: vi.fn(),
      matchAll: vi.fn().mockResolvedValue([]),
      openWindow,
    },
    registration: { showNotification },
    location: { origin: "https://zup-zup.example" },
  };

  vm.runInNewContext(serviceWorkerSource, {
    self: workerScope,
    clients: workerScope.clients,
    fetch: vi.fn(),
    URL,
  });

  const push = (payload: Record<string, unknown>) =>
    dispatch(listeners.get("push")!, { data: { json: () => payload } });
  const click = (url: string, close: () => void) =>
    dispatch(listeners.get("notificationclick")!, { notification: { data: { url }, close } });
  return { push, click, showNotification, openWindow };
}

async function dispatch(listener: ServiceWorkerEventHandler, event: Omit<WorkerEvent, "waitUntil">) {
  const waitUntil = vi.fn();
  listener({ ...event, waitUntil });
  expect(waitUntil).toHaveBeenCalledOnce();
  await waitUntil.mock.calls[0][0];
}

describe("service worker push notification", () => {
  it("uses the delivery idempotency key as a stable notification tag without renotifying", async () => {
    const { push, showNotification } = loadServiceWorker();
    const idempotencyKey = "0b6dceb7-35ae-42d5-bc79-9185240b23c1";

    await push({
      title: "여석 발생",
      body: "알고리즘 수강 가능",
      idempotencyKey,
      url: "/courses/CS-101",
    });

    expect(showNotification).toHaveBeenCalledWith(
      "여석 발생",
      expect.objectContaining({
        tag: idempotencyKey,
        renotify: false,
      }),
    );
  });

  it("keeps legacy payloads independent when they do not contain an idempotency key", async () => {
    const { push, showNotification } = loadServiceWorker();

    await push({
      title: "여석 발생",
      body: "알고리즘 수강 가능",
    });

    const notificationOptions = showNotification.mock.calls[0][1];
    expect(notificationOptions).not.toHaveProperty("tag");
    expect(notificationOptions).not.toHaveProperty("renotify");
  });

  it("외부 주소가 든 알림을 클릭하면 알림을 닫고 서비스 홈을 연다", async () => {
    const { click, openWindow } = loadServiceWorker();
    const close = vi.fn();

    await click("https://evil.example/", close);

    expect(close).toHaveBeenCalledOnce();
    expect(openWindow).toHaveBeenCalledExactlyOnceWith("https://zup-zup.example/");
  });
});
