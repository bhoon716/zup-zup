import type { InboxItem } from "./inbox-schema";

export const inboxTypeLabels: Record<InboxItem["type"], string> = {
  SEAT_OPENED: "빈자리",
  FEEDBACK_REPLY: "문의 답변",
  ANNOUNCEMENT: "중요 공지",
  DELIVERY_FAILED: "알림 발송 실패",
  DEVICE_REREGISTRATION: "기기 재등록",
};

export function getInboxItemTitle(item: InboxItem) {
  return item.type === "SEAT_OPENED" ? item.courseName : (item.title ?? inboxTypeLabels[item.type]);
}

const deliveryFailureAction = "알림 설정에서 수신처를 확인해 주세요.";
const deliveryFailureMessage = `알림을 보내지 못했습니다. ${deliveryFailureAction}`;
const noticePreviews = new Map<string, string | null>([
  [
    "문의에 새 답변이 등록됐습니다. 문의 상세에서 답변을 확인해 주세요.",
    "문의 상세에서 답변을 확인해 주세요.",
  ],
  ["줍줍에서 문의 답변을 확인해 주세요.", "문의 답변을 확인해 주세요."],
  ["공지 상세 화면에서 안내 내용을 확인할 수 있습니다.", null],
  ["줍줍에서 중요 공지 내용을 확인해 주세요.", null],
  [
    "웹 푸시를 받을 수 있는 기기가 없습니다. 알림 설정에서 기기를 다시 등록해 주세요.",
    "알림 설정에서 기기를 다시 등록해 주세요.",
  ],
  [
    "웹 푸시를 받을 수 있는 기기가 없습니다. 알림 설정에서 기기를 등록해 주세요.",
    "알림 설정에서 기기를 등록해 주세요.",
  ],
]);

type MessageItem = Exclude<InboxItem, { type: "SEAT_OPENED" }>;

export function getMessagePreview(item: MessageItem) {
  const { message, courseName } = item;
  if (!message) return null;

  if (
    item.type === "DELIVERY_FAILED" &&
    (message === deliveryFailureMessage ||
      (courseName && message === `${courseName} ${deliveryFailureMessage}`))
  ) {
    return courseName ? `${courseName} · ${deliveryFailureAction}` : deliveryFailureAction;
  }
  const preview = noticePreviews.get(message);
  return preview === undefined ? message : preview;
}

export function getMessageLink(item: MessageItem) {
  switch (item.type) {
    case "FEEDBACK_REPLY":
      return item.available && item.targetId
        ? { href: `/feedback/${item.targetId}`, label: "문의 보기" }
        : null;
    case "ANNOUNCEMENT":
      return item.targetId ? { href: `/announcements/${item.targetId}`, label: "공지 보기" } : null;
    case "DELIVERY_FAILED":
    case "DEVICE_REREGISTRATION":
      return { href: "/settings", label: "알림 설정 열기" };
  }
}
