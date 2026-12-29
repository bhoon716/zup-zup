import { AxiosError } from "axios";
import { localizedErrorMessage } from "@/shared/lib/error-message";

export function getApiErrorMessage(error: unknown, fallback: string) {
  if (!(error instanceof AxiosError)) return fallback;
  const data: unknown = error.response?.data;
  return data && typeof data === "object" && "message" in data
    ? localizedErrorMessage(data.message, fallback)
    : fallback;
}
