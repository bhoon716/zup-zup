import { AppWindow } from "lucide-react";
import {
  NotificationChannel,
  NotificationDeviceAlias,
} from "@/features/user/ui/notification-settings-layout";
import { Switch } from "@/shared/ui/switch";
import { type useOnboardingForm, DEVICE_INPUT_ID } from "@/features/user/hooks/useOnboardingForm";

export function WebPushChannel({
  registeredDeviceName,
  deviceNameInvalid,
  setDeviceNameInvalid,
  setValue,
  webPushEnabled,
  deviceName,
  busy,
  enableWebPush,
  disableWebPush,
}: ReturnType<typeof useOnboardingForm>["webPush"]) {
  return (
    <NotificationChannel
      id="onboarding-web-push"
      title="웹 푸시 (현재 기기)"
      description="이 브라우저에서 알림을 받아요."
      icon={AppWindow}
      iconClassName="bg-blue-50 text-blue-600"
      toggle={
        <Switch
          aria-label="웹 푸시 (현재 기기)"
          checked={webPushEnabled}
          onCheckedChange={(checked) => {
            if (checked) void enableWebPush();
            else void disableWebPush();
          }}
          disabled={busy}
        />
      }
    >
      <NotificationDeviceAlias
        id={DEVICE_INPUT_ID}
        value={deviceName}
        onChange={(value) => {
          setValue("deviceName", value);
          setDeviceNameInvalid(false);
        }}
        onRegister={enableWebPush}
        invalid={deviceNameInvalid}
        disabled={busy}
      />
      {deviceNameInvalid && (
        <p id={`${DEVICE_INPUT_ID}-error`} role="alert" className="mt-[5px] px-0.5 text-xs text-destructive">
          기기 별칭을 입력해 주세요.
        </p>
      )}
      {registeredDeviceName && (
        <p role="status" className="mt-[5px] wrap-anywhere px-0.5 text-xs text-muted-foreground">
          {registeredDeviceName} 등록 완료
        </p>
      )}
    </NotificationChannel>
  );
}
