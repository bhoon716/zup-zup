import { z } from "zod";

const localDateTime = z.iso.datetime({ local: true });

const inboxItemBaseSchema = z.object({
  id: z.number().int().positive(),
  occurredAt: localDateTime,
  readAt: localDateTime.nullable(),
});

const seatInboxItemSchema = inboxItemBaseSchema.extend({
  type: z.literal("SEAT_OPENED"),
  courseKey: z.string(),
  courseName: z.string(),
  availableSeats: z.number().int().nonnegative(),
});

const messageInboxItemSchema = inboxItemBaseSchema.extend({
  type: z.literal(["FEEDBACK_REPLY", "ANNOUNCEMENT", "DELIVERY_FAILED", "DEVICE_REREGISTRATION"]),
  courseName: z.string().nullish(),
  title: z.string().nullable(),
  message: z.string().nullable(),
  targetId: z.number().int().positive().nullable(),
  available: z.boolean(),
});

const inboxItemSchema = z.discriminatedUnion("type", [seatInboxItemSchema, messageInboxItemSchema]);

export const inboxTypeFilterSchema = z.union([
  z.literal("ALL"),
  seatInboxItemSchema.shape.type,
  messageInboxItemSchema.shape.type,
]);

export const inboxSortSchema = z.enum(["NEWEST", "OLDEST", "UNREAD_FIRST"]);

const inboxPageMetadataSchema = z.object({
  number: z.number().int().nonnegative(),
  totalPages: z.number().int().nonnegative(),
  totalElements: z.number().int().nonnegative(),
});

export const inboxPageSchema = z.union([
  z
    .object({ content: z.array(inboxItemSchema), page: inboxPageMetadataSchema })
    .transform(({ content, page }) => ({ content, ...page })),
  inboxPageMetadataSchema.extend({ content: z.array(inboxItemSchema) }),
]);

export type InboxItem = z.infer<typeof inboxItemSchema>;
export type InboxPage = z.infer<typeof inboxPageSchema>;
export type InboxReadFilter = "ALL" | "UNREAD" | "READ";
export type InboxView = "INBOX" | "SEAT_ALERTS";

export interface InboxSelection {
  view: InboxView;
  page: number;
  read: InboxReadFilter;
  type: z.infer<typeof inboxTypeFilterSchema>;
  keyword: string;
  sort: z.infer<typeof inboxSortSchema>;
}

export type InboxCommand = { kind: "read"; id: InboxItem["id"] } | { kind: "readAll"; view: InboxView };
