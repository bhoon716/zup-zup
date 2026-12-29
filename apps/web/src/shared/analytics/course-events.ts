import { useEffect, useRef } from "react";
import { type DetailSurface, type SearchSurface, sendEvent } from "./ga-events";

export type { DetailSurface, SearchSurface } from "./ga-events";

export function useCourseDetailOpen(open: boolean, surface: DetailSurface, key?: string) {
  const previous = useRef<string | undefined>(undefined);
  useEffect(() => {
    if (surface === "link" && !open) return;
    const current = open ? (key ?? "modal") : undefined;
    if (current !== undefined && previous.current !== current) {
      sendEvent("course_detail_open", { surface });
    }
    previous.current = current;
  }, [open, surface, key]);
}

export function trackSearch(count: number, hasFreeTime: boolean) {
  sendEvent("course_search_submit", { filter_count: count, has_free_time_filter: hasFreeTime });
}

export function trackWishlist(wished: boolean, surface: SearchSurface) {
  sendEvent(wished ? "wishlist_add_success" : "wishlist_remove_success", { surface });
}

export function trackSubscription(subscribed: boolean, surface: SearchSurface | "subscriptions") {
  sendEvent(subscribed ? "seat_alert_subscription_success" : "seat_alert_subscription_remove", { surface });
}

export function trackTimetableCreate() {
  sendEvent("timetable_create_success");
}

export function captureSeatAlert() {
  const url = new URL(window.location.href);
  if (url.pathname !== "/notifications") return;
  const channels = url.searchParams.getAll("seat_alert");
  if (!channels.length) return;
  url.searchParams.delete("seat_alert");
  try {
    window.history.replaceState(window.history.state, "", url.href);
  } catch {
    return;
  }
  const [channel] = channels;
  if (channels.length === 1 && (channel === "email" || channel === "discord" || channel === "web_push")) {
    sendEvent("seat_alert_open", { channel });
  }
}
