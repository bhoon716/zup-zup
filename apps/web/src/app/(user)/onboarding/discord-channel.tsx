import { MessageSquare } from "lucide-react";
import {
  NotificationChannel,
  notificationButtonClassName,
  notificationDiscordButtonClassName,
} from "@/features/user/ui/notification-settings-layout";
import { Button } from "@/shared/ui/button";
import { Switch } from "@/shared/ui/switch";
import type { useOnboardingForm } from "@/features/user/hooks/useOnboardingForm";

export function DiscordChannel({
  discordConnected,
  discordEnabled,
  busy,
  toggleChannel,
  handleDiscordConnect,
}: ReturnType<typeof useOnboardingForm>["discord"]) {
  return (
    <NotificationChannel
      id="onboarding-discord"
      title="디스코드 DM 알림"
      description="디스코드 개인 메시지로 받아요."
      icon={MessageSquare}
      iconClassName="bg-indigo-50 text-indigo-600"
      toggle={
        <Switch
          aria-label="디스코드 DM 알림"
          checked={discordEnabled}
          onCheckedChange={(checked) => toggleChannel("discordEnabled", checked)}
          disabled={!discordConnected || busy}
        />
      }
    >
      <div className="flex min-h-[38px] items-center justify-end gap-2.5">
        <p
          aria-live="polite"
          className={
            discordConnected ? "text-xs font-semibold text-emerald-700" : "text-xs text-muted-foreground"
          }
        >
          {discordConnected ? "연동됨" : "연동 안 됨"}
        </p>
        {!discordConnected && (
          <Button
            type="button"
            onClick={handleDiscordConnect}
            disabled={busy}
            className={`${notificationButtonClassName} ${notificationDiscordButtonClassName}`}
          >
            디스코드 계정 연동
          </Button>
        )}
      </div>
    </NotificationChannel>
  );
}
