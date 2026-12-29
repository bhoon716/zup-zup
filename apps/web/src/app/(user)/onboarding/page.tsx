"use client";

import { Suspense, useEffect } from "react";
import { useRouter } from "next/navigation";
import { Bell, Check, Loader2 } from "lucide-react";
import Link from "next/link";
import { useUser } from "@/features/user/hooks/useUser";
import {
  NotificationActions,
  NotificationSettingsLayout,
  notificationButtonClassName,
} from "@/features/user/ui/notification-settings-layout";
import type { User } from "@/shared/types/api";
import { Button } from "@/shared/ui/button";
import { useOnboardingForm } from "@/features/user/hooks/useOnboardingForm";
import { DiscordChannel } from "./discord-channel";
import { EmailChannel } from "./email-channel";
import { WebPushChannel } from "./web-push-channel";
function OnboardingContent({ user }: { user: User }) {
  const {
    discord,
    email,
    webPush,
    sending,
    verifying,
    handleSubmit,
    onSubmit,
    isPending,
    busy,
    isSendingTest,
    testCooldown,
    testStatus,
    sendTestNotification,
  } = useOnboardingForm(user);
  return (
    <NotificationSettingsLayout description="알림을 받을 채널을 선택하세요." standalone>
      <form onSubmit={handleSubmit(onSubmit)} aria-label="알림 채널" noValidate className="mt-5">
        <div className="grid gap-2.5">
          <DiscordChannel {...discord} />
          <EmailChannel {...email} />
          <WebPushChannel {...webPush} />
        </div>

        <NotificationActions>
          <Button
            type="button"
            variant="outline"
            onClick={sendTestNotification}
            disabled={busy || testCooldown > 0}
            className={notificationButtonClassName}
          >
            {isSendingTest ? (
              <Loader2 aria-hidden="true" className="size-[15px] animate-spin" />
            ) : (
              <Bell aria-hidden="true" className="size-[15px]" />
            )}
            {isSendingTest
              ? "전송 중…"
              : testCooldown > 0
                ? `알림 테스트 (${testCooldown}초)`
                : "알림 테스트"}
          </Button>
          <Button
            type="submit"
            disabled={busy || sending || verifying}
            className={`${notificationButtonClassName} min-w-[95px]`}
          >
            {isPending ? (
              <Loader2 aria-hidden="true" className="size-[15px] animate-spin" />
            ) : (
              <Check aria-hidden="true" className="size-[15px]" />
            )}
            {isPending ? "저장 중…" : "설정 완료"}
          </Button>
        </NotificationActions>
        <p role="status" className="mt-2 text-[13px] text-primary empty:hidden">
          {testStatus}
        </p>
        <p className="mt-6 text-center text-xs leading-relaxed text-muted-foreground">
          {"시작 시 서비스 "}
          <Link href="/terms" className="underline hover:text-foreground">
            이용약관
          </Link>
          {" 및"}{" "}
          <Link href="/privacy" className="underline hover:text-foreground">
            개인정보 처리방침
          </Link>
          에 동의하는 것으로 간주됩니다.
        </p>
      </form>
    </NotificationSettingsLayout>
  );
}

function OnboardingSession() {
  const router = useRouter();
  const { data: user, isLoading } = useUser();

  useEffect(() => {
    if (user?.onboardingCompleted) router.replace("/");
  }, [user?.onboardingCompleted, router]);

  if (isLoading) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-background">
        <div className="size-8 animate-spin rounded-full border-b-2 border-primary" />
      </div>
    );
  }

  if (!user || user.onboardingCompleted) return null;

  return <OnboardingContent key={user.id} user={user} />;
}

export default function OnboardingPage() {
  return (
    <Suspense fallback={null}>
      <OnboardingSession />
    </Suspense>
  );
}
