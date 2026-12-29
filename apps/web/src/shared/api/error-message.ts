import { localizedErrorMessage } from "@/shared/lib/error-message";

export function getApiErrorMessage(error: unknown, fallback: string): string {
  if (!error || typeof error !== "object" || !("response" in error)) return fallback;
  const { response } = error;
  if (!response || typeof response !== "object" || !("data" in response)) return fallback;
  const { data } = response;
  return data && typeof data === "object" && "message" in data
    ? localizedErrorMessage(data.message, fallback)
    : fallback;
}
