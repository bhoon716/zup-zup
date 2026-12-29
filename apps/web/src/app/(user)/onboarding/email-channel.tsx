import { Mail } from "lucide-react";
import {
  NotificationChannel,
  NotificationEmailStatus,
  notificationButtonClassName,
  notificationInputClassName,
} from "@/features/user/ui/notification-settings-layout";
import { Button } from "@/shared/ui/button";
import { Input } from "@/shared/ui/input";
import { Label } from "@/shared/ui/label";
import { Switch } from "@/shared/ui/switch";
import type { useOnboardingForm } from "@/features/user/hooks/useOnboardingForm";

const EMAIL_STATUS_ID = "onboarding-email-note";
const formatTime = (seconds: number) => {
  const mins = Math.floor(seconds / 60);
  const secs = seconds % 60;
  return `${mins.toString().padStart(2, "0")}:${secs.toString().padStart(2, "0")}`;
};

export function EmailChannel({
  validEmail,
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
}: ReturnType<typeof useOnboardingForm>["email"]) {
  return (
    <NotificationChannel
      id="onboarding-email-channel"
      title="이메일 알림"
      description="인증한 주소로 알림을 받아요."
      icon={Mail}
      iconClassName="bg-purple-50 text-primary"
      toggle={
        <Switch
          id="emailEnabled"
          aria-label="이메일 알림"
          checked={emailEnabled}
          onCheckedChange={(checked) => toggleChannel("emailEnabled", checked)}
          disabled={busy}
        />
      }
    >
      <div className="flex items-center gap-1.5">
        <div className="relative min-w-0 flex-1">
          <Input
            id="onboarding-email"
            aria-label="수신 이메일"
            aria-describedby={EMAIL_STATUS_ID}
            placeholder="example@email.com"
            type="email"
            autoComplete="email"
            readOnly={busy || sending || verifying}
            {...register("notificationEmail", {
              onChange: () => {
                setPendingVerificationEmail("");
                setTestStatus("");
              },
            })}
            className={`${notificationInputClassName} pe-[34px]`}
          />
          <NotificationEmailStatus verified={emailVerified} />
        </div>
        {!emailVerified && (
          <Button
            type="button"
            variant="outline"
            onClick={onSendCode}
            disabled={busy || sending || verifying || !validEmail}
            className={notificationButtonClassName}
          >
            {sending ? "전송 중…" : requestingEmailCode ? "다시 보내기" : "인증하기"}
          </Button>
        )}
      </div>
      <p id={EMAIL_STATUS_ID} className="mt-[5px] px-0.5 text-xs leading-normal text-muted-foreground">
        {emailVerified ? "다른 이메일을 쓰려면 인증해 주세요." : "수신 이메일을 인증해 주세요."}
      </p>

      {!emailVerified && requestingEmailCode && (
        <div className="mt-2 space-y-1.5">
          <div className="flex items-center justify-between gap-2">
            <Label htmlFor="onboarding-email-code" className="text-xs">
              인증 코드
            </Label>
            <span className="text-xs tabular-nums text-muted-foreground">{formatTime(timeLeft)}</span>
          </div>
          <div className="flex gap-1.5">
            <Input
              id="onboarding-email-code"
              placeholder="인증 코드 6자리 입력"
              autoComplete="one-time-code"
              inputMode="numeric"
              value={authCode}
              readOnly={busy || sending || verifying}
              onChange={(event) => setAuthCode(event.target.value.replace(/[^0-9]/g, ""))}
              onKeyDown={(event) => {
                if (event.key !== "Enter" || event.nativeEvent.isComposing) return;
                event.preventDefault();
                if (!busy) void onVerifyCode();
              }}
              maxLength={6}
              className={notificationInputClassName}
            />
            <Button
              type="button"
              variant="outline"
              onClick={onVerifyCode}
              disabled={busy || sending || verifying || authCode.length !== 6 || timeLeft === 0}
              className={notificationButtonClassName}
            >
              {verifying ? "확인 중…" : "확인"}
            </Button>
          </div>
        </div>
      )}
    </NotificationChannel>
  );
}
