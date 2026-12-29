"use client";

import { useEffect, useRef, useState } from "react";
import { useForm, useWatch } from "react-hook-form";
import { useRouter, useSearchParams } from "next/navigation";
import { AxiosError } from "axios";
import { toast } from "sonner";
import { z } from "zod";
import * as userApi from "@/features/user/api/user.api";
import { useCompleteOnboarding } from "@/features/user/hooks/useUser";
import { useEmailVerification } from "./useEmailVerification";
import { useWebPush } from "@/features/user/hooks/useWebPush";
import { trackOnboardingStarted } from "@/shared/analytics/onboarding-events";
import { getApiErrorMessage } from "@/shared/api/error-message";
import type { OnboardingRequest, User } from "@/shared/types/api";

type OnboardingForm = Required<OnboardingRequest> & { deviceName: string };

const EMAIL_CODE_EXPIRY_SECONDS = 180;
const TEST_COOLDOWN_SECONDS = 10;
export const DEVICE_INPUT_ID = "onboarding-device";
const emailSchema = z.email();

const useSubmitGuard = () => {
  const inFlightRef = useRef(false);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const tryStart = () => {
    if (inFlightRef.current) return false;

    inFlightRef.current = true;
    setIsSubmitting(true);
    return true;
  };

  const finish = () => {
    inFlightRef.current = false;
    setIsSubmitting(false);
  };

  return { isSubmitting, tryStart, finish };
};

export function useOnboardingForm(user: User) {
  const router = useRouter();
  const searchParams = useSearchParams();
  const discordStatus = searchParams.get("discord");

  const { mutate: completeOnboarding, isPending } = useCompleteOnboarding(user.id);
  const { subscribe, unsubscribe, loading: loadingWebPush } = useWebPush();
  const loginEmail = user.email;
  const discordConnected = Boolean(user.discordId);

  const {
    pendingVerificationEmail,
    setPendingVerificationEmail,
    verifiedEmail,
    authCode,
    setAuthCode,
    verifying,
    sending,
    sendCode,
    verifyCode,
  } = useEmailVerification();
  const [timeLeft, setTimeLeft] = useState(0);
  const [registeredDeviceName, setRegisteredDeviceName] = useState("");
  const [deviceNameInvalid, setDeviceNameInvalid] = useState(false);
  const [isSendingTest, setIsSendingTest] = useState(false);
  const [testCooldown, setTestCooldown] = useState(0);
  const [testStatus, setTestStatus] = useState("");
  const { isSubmitting, tryStart, finish } = useSubmitGuard();

  const { control, register, handleSubmit, setValue } = useForm<OnboardingForm>({
    defaultValues: {
      notificationEmail: loginEmail,
      emailEnabled: true,
      webPushEnabled: false,
      discordEnabled: discordConnected,
      deviceName: "",
    },
  });

  const notificationEmail = useWatch({ control, name: "notificationEmail" }).trim();
  const emailEnabled = useWatch({ control, name: "emailEnabled" });
  const webPushEnabled = useWatch({ control, name: "webPushEnabled" });
  const discordEnabled = useWatch({ control, name: "discordEnabled" });
  const deviceName = useWatch({ control, name: "deviceName" });
  const emailVerified =
    notificationEmail !== "" && (notificationEmail === loginEmail || notificationEmail === verifiedEmail);
  const requestingEmailCode =
    pendingVerificationEmail !== "" && pendingVerificationEmail === notificationEmail;
  const busy = isPending || isSubmitting || loadingWebPush;

  useEffect(() => {
    trackOnboardingStarted(user.id);
  }, [user.id]);

  useEffect(() => {
    setValue("discordEnabled", discordConnected);
  }, [discordConnected, setValue]);

  useEffect(() => {
    if (discordStatus === "success") {
      toast.success("디스코드 연동이 성공적으로 완료되었습니다.");
      router.replace("/onboarding");
    } else if (discordStatus === "error") {
      toast.error("디스코드 연동 중 오류가 발생했습니다.");
      router.replace("/onboarding");
    }
  }, [discordStatus, router]);

  useEffect(() => {
    if (!pendingVerificationEmail) return;

    if (timeLeft === 0) {
      const expiration = window.setTimeout(() => {
        setPendingVerificationEmail("");
        toast.error("인증 시간이 만료되었습니다. 다시 시도해 주세요.");
      }, 0);
      return () => window.clearTimeout(expiration);
    }

    const timer = window.setTimeout(() => setTimeLeft(timeLeft - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [pendingVerificationEmail, setPendingVerificationEmail, timeLeft]);

  useEffect(() => {
    if (testCooldown === 0) return;

    const timer = window.setTimeout(() => setTestCooldown(testCooldown - 1), 1000);
    return () => window.clearTimeout(timer);
  }, [testCooldown]);

  const onSendCode = async () => {
    if (!emailSchema.safeParse(notificationEmail).success) return;

    await sendCode(notificationEmail, () => setTimeLeft(EMAIL_CODE_EXPIRY_SECONDS));
  };

  const onVerifyCode = async () => {
    if (!requestingEmailCode || timeLeft === 0 || sending) return;
    await verifyCode(notificationEmail, () => setTestStatus(""));
  };

  const toggleChannel = (channel: "emailEnabled" | "webPushEnabled" | "discordEnabled", checked: boolean) => {
    setTestStatus("");
    setValue(channel, checked);
  };

  const handleDiscordConnect = () => {
    // eslint-disable-next-line @next/next/no-location-assign-relative-destination
    window.location.href = "/api/v1/users/discord/authorize?returnPath=/onboarding";
  };

  const requireDeviceName = (value: string) => {
    const alias = value.trim();
    if (alias) return alias;

    setDeviceNameInvalid(true);
    document.getElementById(DEVICE_INPUT_ID)?.focus();
    return null;
  };

  const registerDevice = async (alias: string) => {
    toggleChannel("webPushEnabled", false);
    const registered = await subscribe(alias);
    setRegisteredDeviceName(registered ? alias : "");
    toggleChannel("webPushEnabled", registered);
    return registered;
  };

  const enableWebPush = async () => {
    const alias = requireDeviceName(deviceName);
    if (!alias || !tryStart()) return;

    try {
      await registerDevice(alias);
    } finally {
      finish();
    }
  };

  const disableWebPush = async () => {
    if (!tryStart()) return;

    try {
      if (await unsubscribe()) {
        setRegisteredDeviceName("");
        toggleChannel("webPushEnabled", false);
      }
    } finally {
      finish();
    }
  };

  const sendTestNotification = async () => {
    if (testCooldown > 0 || busy) return;

    const request: OnboardingRequest = {
      notificationEmail: emailVerified ? notificationEmail : loginEmail,
      emailEnabled: emailEnabled && emailVerified,
      webPushEnabled: webPushEnabled && registeredDeviceName !== "",
      discordEnabled: discordEnabled && discordConnected,
    };
    if (!request.emailEnabled && !request.webPushEnabled && !request.discordEnabled) {
      setTestStatus("테스트하려면 연결된 채널을 하나 이상 켜 주세요.");
      return;
    }

    if (!tryStart()) return;
    setIsSendingTest(true);
    setTestStatus("");
    try {
      await userApi.sendOnboardingTestNotification(request);
      setTestStatus(
        emailEnabled && !emailVerified
          ? "연결된 채널에 테스트 알림을 전송했습니다. 이메일은 인증 후 테스트할 수 있어요."
          : "알림 테스트를 전송했습니다.",
      );
      setTestCooldown(TEST_COOLDOWN_SECONDS);
    } catch (error: unknown) {
      if (error instanceof AxiosError && error.response?.status === 429) {
        setTestCooldown(TEST_COOLDOWN_SECONDS);
      }
      setTestStatus(getApiErrorMessage(error, "알림 테스트 전송에 실패했습니다."));
    } finally {
      setIsSendingTest(false);
      finish();
    }
  };

  const onSubmit = async (data: OnboardingForm) => {
    if (!tryStart()) return;

    let saving = false;
    try {
      const address = data.notificationEmail.trim();
      const verified = address === loginEmail || address === verifiedEmail;
      if (data.emailEnabled && (!address || !verified)) {
        toast.error("이메일 인증을 완료해주세요.");
        document.getElementById("onboarding-email")?.focus();
        return;
      }

      if (data.webPushEnabled) {
        const alias = requireDeviceName(data.deviceName);
        if (!alias || !(await registerDevice(alias))) return;
      }

      if (
        !data.emailEnabled &&
        !data.webPushEnabled &&
        !data.discordEnabled &&
        !confirm("모든 외부 알림을 끄시겠습니까? 빈자리 알림은 줍줍 알림함에서 확인할 수 있습니다.")
      ) {
        return;
      }

      completeOnboarding(
        {
          notificationEmail: address && verified ? address : loginEmail,
          emailEnabled: data.emailEnabled,
          webPushEnabled: data.webPushEnabled,
          discordEnabled: data.discordEnabled,
        },
        {
          onSuccess: () => {
            router.replace("/");
          },
          onSettled: finish,
        },
      );
      saving = true;
    } finally {
      if (!saving) finish();
    }
  };

  return {
    isPending,
    verifying,
    sending,
    isSendingTest,
    testCooldown,
    testStatus,
    handleSubmit,
    busy,
    sendTestNotification,
    onSubmit,
    discord: { discordConnected, discordEnabled, busy, toggleChannel, handleDiscordConnect },
    email: {
      validEmail: emailSchema.safeParse(notificationEmail).success,
      setPendingVerificationEmail,
      authCode,
      setAuthCode,
      verifying,
      sending,
      timeLeft,
      setTestStatus,
      register,
      emailEnabled,
      emailVerified,
      requestingEmailCode,
      busy,
      onSendCode,
      onVerifyCode,
      toggleChannel,
    },
    webPush: {
      registeredDeviceName,
      deviceNameInvalid,
      setDeviceNameInvalid,
      setValue,
      webPushEnabled,
      deviceName,
      busy,
      enableWebPush,
      disableWebPush,
    },
  };
}
