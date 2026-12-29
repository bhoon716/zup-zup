import { localizedErrorMessage } from "@/shared/lib/error-message";
import { useState, useCallback } from "react";
import * as webPush from "@/features/user/lib/webpush";
import { extractSubscriptionKeys } from "@/features/user/lib/webpush";
import * as userApi from "@/features/user/api/user.api";
import { toast } from "sonner";
import { buildClientErrorEvent, reportClientError } from "@/shared/telemetry/client-error";

export const useWebPush = () => {
  const [loading, setLoading] = useState(false);

  const subscribe = useCallback(async (customAlias?: string) => {
    setLoading(true);
    try {
      const subscription = await webPush.subscribeToPush();

      if (!subscription) {
        throw new Error("푸시 구독 객체를 생성할 수 없습니다.");
      }

      const { endpoint: token, p256dh, auth } = extractSubscriptionKeys(subscription);

      const ua = navigator.userAgent;
      let alias = customAlias;

      if (!alias) {
        alias = "알 수 없는 기기";
        if (ua.includes("iPhone") || ua.includes("iPad")) alias = "iOS 기기";
        else if (ua.includes("Android")) alias = "안드로이드 기기";
        else if (ua.includes("Win")) alias = "윈도우 PC";
        else if (ua.includes("Mac")) alias = "Mac";
        else if (ua.includes("Linux")) alias = "리눅스 PC";

        if (ua.includes("Chrome")) alias = `${alias} · Chrome`;
        else if (ua.includes("Firefox")) alias = `${alias} · Firefox`;
        else if (ua.includes("Safari") && !ua.includes("Chrome")) alias = `${alias} · Safari`;
        else if (ua.includes("Edge")) alias = `${alias} · Edge`;
      }

      await userApi.registerDevice({
        token,
        p256dh,
        auth,
        alias,
      });

      toast.success("웹 푸시 알림이 활성화되었습니다.");
      return true;
    } catch (error) {
      reportClientError(error, { source: "web-push", operation: "subscribe" });
      const isError = error instanceof Error || error instanceof DOMException;
      const message =
        isError && error.name === "NotAllowedError"
          ? "웹 푸시 권한이 허용되지 않았습니다. 브라우저 설정에서 알림 권한을 확인하거나, 웹 푸시를 끄고 이메일 등 다른 알림으로 계속해 주세요."
          : localizedErrorMessage(isError && error.message, "웹 푸시 설정에 실패했습니다.");
      toast.error(message);
      return false;
    } finally {
      setLoading(false);
    }
  }, []);

  const unsubscribe = useCallback(async () => {
    setLoading(true);
    try {
      const subscription = await webPush.getSubscription();

      if (subscription) {
        const token = subscription.endpoint;

        try {
          await userApi.unregisterDevice(token);
        } catch (e) {
          console.warn(
            "서버의 웹 푸시 기기 해제 실패. 브라우저 구독 해제는 계속 진행.",
            buildClientErrorEvent(e, { source: "web-push", operation: "unregister-device" }),
          );
        }

        await subscription.unsubscribe();
      }

      toast.success("웹 푸시 알림이 비활성화되었습니다.");
      return true;
    } catch (error) {
      reportClientError(error, { source: "web-push", operation: "unsubscribe" });
      toast.error("웹 푸시 해제에 실패했습니다.");
      return false;
    } finally {
      setLoading(false);
    }
  }, []);

  return {
    subscribe,
    unsubscribe,
    loading,
  };
};
