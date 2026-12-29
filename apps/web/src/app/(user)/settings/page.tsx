"use client";

import { Suspense } from "react";
import { SettingsPage } from "./settings-page";
import { useNotificationSettings } from "@/features/user/hooks/useNotificationSettings";

function SettingsContent() {
  return <SettingsPage model={useNotificationSettings()} />;
}

export default function SettingsRoutePage() {
  return (
    <Suspense fallback={null}>
      <SettingsContent />
    </Suspense>
  );
}
