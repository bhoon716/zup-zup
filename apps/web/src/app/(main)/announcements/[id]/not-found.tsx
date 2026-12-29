import Link from "next/link";
import { Button } from "@/shared/ui/button";

export default function AnnouncementNotFound() {
  return (
    <main className="font-schedule flex min-h-[calc(100dvh-4rem)] flex-col items-center justify-center px-4 text-center">
      <h1 className="text-2xl font-semibold text-foreground">더 이상 확인할 수 없는 공지입니다</h1>
      <Button asChild className="mt-6 rounded-lg">
        <Link href="/announcements">목록으로 돌아가기</Link>
      </Button>
    </main>
  );
}
