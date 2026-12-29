import { toPng } from "html-to-image";
import { toast } from "sonner";
import { reportClientError } from "@/shared/telemetry/client-error";

export async function exportTimetableImage() {
  const element = document.querySelector(".timetable-grid-content") as HTMLElement;
  if (!element) {
    toast.error("시간표를 찾을 수 없습니다.");
    return;
  }

  try {
    const padding = 40;
    const width = element.scrollWidth + padding * 2;
    const height = element.scrollHeight + padding * 2;

    const dataUrl = await toPng(element, {
      backgroundColor: "#ffffff",
      cacheBust: true,
      width,
      height,
      style: {
        padding: `${padding}px`,
        borderRadius: "0",
        margin: "0",
        transform: "none",
        width: `${element.scrollWidth}px`,
        height: `${element.scrollHeight}px`,
        boxSizing: "content-box",
        maxWidth: "none",
        minWidth: "none",
      },
      pixelRatio: 2,
    });

    const link = document.createElement("a");
    link.download = `timetable-${Date.now()}.png`;
    link.href = dataUrl;
    link.click();
    toast.success("시간표 이미지가 저장되었습니다.");
  } catch (error) {
    reportClientError(error, { source: "timetable", operation: "export-image" });
    toast.error("이미지 저장에 실패했습니다.");
  }
}
