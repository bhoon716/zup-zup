"use client";

import { Button } from "@/shared/ui/button";
import Image from "next/image";
import Link from "next/link";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/shared/ui/card";
import { Globe, AlertCircle, ExternalLink } from "lucide-react";
import { isInAppBrowser } from "@/shared/lib/utils";
import { useState } from "react";

export function LoginCard() {
  const [isInApp] = useState(() => isInAppBrowser());

  const handleGoogleLogin = () => {
    if (isInApp) return;

    // eslint-disable-next-line @next/next/no-location-assign-relative-destination
    window.location.href = `${window.location.origin}/api/oauth2/authorization/google`;
  };

  return (
    <Card className="w-full max-w-[320px] sm:max-w-md mx-auto shadow-2xl border-none bg-white/70 dark:bg-gray-900/70 backdrop-blur-xl rounded-[2rem] overflow-hidden">
      <CardHeader className="text-center space-y-3 p-6 md:p-8">
        <div className="w-16 h-16 bg-primary/10 rounded-2xl flex items-center justify-center mx-auto mb-2">
          <Globe className="w-8 h-8 text-primary" />
        </div>
        <CardTitle className="text-2xl md:text-3xl font-black tracking-tight text-foreground">
          반갑습니다!
        </CardTitle>
        <CardDescription className="text-xs md:text-sm font-medium leading-relaxed">
          전북대학교 수강신청 빈자리 알림 서비스 <br className="hidden md:block" />
          <span className="text-primary font-bold">줍줍</span>입니다.
        </CardDescription>
      </CardHeader>
      <CardContent className="space-y-6 p-6 md:p-8 pt-0">
        {isInApp && (
          <div className="bg-amber-50 dark:bg-amber-950/30 border border-amber-200 dark:border-amber-800/50 rounded-2xl p-4 space-y-2">
            <div className="flex items-center gap-2 text-amber-700 dark:text-amber-400 font-bold text-sm">
              <AlertCircle className="w-4 h-4" />
              <span>로그인 제한 안내</span>
            </div>
            <p className="text-xs text-amber-600/90 dark:text-amber-500/90 leading-relaxed font-medium">
              {
                "현재 인앱 브라우저(카카오톡, 인스타그램 등)에서는 Google 로그인이 차단됩니다. 상단 또는 하단의 "
              }
              <span className="font-bold underline">점 세 개(⋮)</span> 메뉴를 눌러
              <span className="font-bold underline text-primary">
                &quot;다른 브라우저로 열기&quot;
              </span> 혹은 <span className="font-bold underline">&quot;Chrome/Safari로 열기&quot;</span>를
              선택해 주세요.
            </p>
          </div>
        )}
        <Button
          variant="outline"
          disabled={isInApp}
          className={`w-full flex items-center justify-center gap-3 h-14 rounded-2xl text-base font-bold transition-all border-border/60 ${
            isInApp
              ? "opacity-50 cursor-not-allowed bg-gray-50 text-muted-foreground"
              : "hover:bg-white hover:shadow-lg active:scale-95"
          }`}
          onClick={handleGoogleLogin}
        >
          {isInApp ? (
            <ExternalLink className="w-5 h-5 shrink-0" />
          ) : (
            <Image
              src="/icons/google-g.png"
              alt=""
              width={20}
              height={20}
              unoptimized
              className="size-5 shrink-0 object-contain"
            />
          )}
          {isInApp ? "외부 브라우저로 접속해 주세요" : "Google로 시작하기"}
        </Button>
        <p className="text-[10px] text-center text-muted-foreground leading-relaxed px-4">
          {"로그인 시 서비스 "}
          <Link href="/terms" className="underline hover:text-primary transition-colors">
            이용약관
          </Link>
          {" 및 "}
          <br className="md:hidden" />{" "}
          <Link href="/privacy" className="underline hover:text-primary transition-colors">
            개인정보 처리방침
          </Link>
          에 동의하게 됩니다.
        </p>
      </CardContent>
    </Card>
  );
}
