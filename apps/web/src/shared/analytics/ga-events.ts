const pages = new Set([
  "/",
  "/search",
  "/courses",
  "/announcements",
  "/notifications",
  "/timetable",
  "/profile",
  "/profile/subscriptions",
  "/feedback",
  "/feedbacks",
  "/feedback/write",
  "/settings",
  "/login",
  "/onboarding",
  "/privacy",
  "/terms",
  "/admin",
  "/admin/feedbacks",
  "/admin/notification-deliveries",
  "/admin/schedules",
  "/admin/announcements",
  "/admin/settings",
]);

function safePath(pathname: string) {
  if (pages.has(pathname)) return pathname;
  for (const prefix of ["/courses", "/announcements", "/feedback"]) {
    if (pathname.startsWith(prefix + "/")) return prefix + "/detail";
  }
  return "/other";
}

export function buildSanitizedPageView(pathname: string, origin: string, measurementId: string) {
  const path = safePath(pathname);
  return { page_location: origin + path, page_path: path, send_to: measurementId };
}

export type SearchSurface = "search" | "wishlist" | "popular";
export type DetailSurface = SearchSurface | "subscriptions" | "notifications" | "timetable" | "link";

type EventName =
  | "onboarding_started"
  | "onboarding_completed"
  | "onboarding_failed"
  | "course_search_submit"
  | "course_detail_open"
  | "wishlist_add_success"
  | "wishlist_remove_success"
  | "seat_alert_subscription_success"
  | "seat_alert_subscription_remove"
  | "seat_alert_open"
  | "timetable_create_success";
type Event = {
  name: EventName;
  path: string;
  params: {
    filter_count?: number;
    has_free_time_filter?: boolean;
    surface?: DetailSurface;
    channel?: "email" | "discord" | "web_push";
    failure_reason?: "network" | "auth" | "rejected" | "server" | "unknown";
  };
};
const pending: Event[] = [];
let destination: string | undefined;

function send(event: Event) {
  if (!destination) {
    if (pending.length < 20) pending.push(event);
    return;
  }
  if (Reflect.get(window, `ga-disable-${destination}`) === true) return;
  const payload = {
    ...buildSanitizedPageView(event.path, window.location.origin, destination),
    ...event.params,
  };
  try {
    if (window.gtag) window.gtag("event", event.name, payload);
    else (window.dataLayer ??= []).push(["event", event.name, payload]);
  } catch {}
}

export function initializeAnalytics(measurementId: string) {
  destination = measurementId;
  pending.splice(0).forEach(send);
}

export function sendEvent(name: EventName, params: Event["params"] = {}, path?: string) {
  if (typeof window === "undefined") return;
  send({ name, path: safePath(path ?? window.location.pathname), params });
}
