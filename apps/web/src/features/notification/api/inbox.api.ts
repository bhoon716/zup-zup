import api from "@/shared/api/client";
import { inboxPageSchema, type InboxPage, type InboxCommand, type InboxSelection } from "../lib/inbox-schema";

const inboxPath = "/api/v1/notifications/inbox";

export const getInbox = async (
  { view, page, read, type, keyword, sort }: InboxSelection,
  signal: AbortSignal,
): Promise<InboxPage> => {
  const { data } = await api.get<unknown>(inboxPath, {
    params: {
      view,
      page,
      read: read === "ALL" ? undefined : read,
      type: type === "ALL" ? undefined : type,
      keyword: keyword || undefined,
      sort,
    },
    signal,
  });
  return inboxPageSchema.parse(data);
};

export const updateInbox = async (command: InboxCommand): Promise<void> => {
  switch (command.kind) {
    case "read":
      await api.patch<void>(`${inboxPath}/${command.id}/read`);
      break;
    case "readAll":
      await api.patch<void>(`${inboxPath}/read-all`, undefined, { params: { view: command.view } });
      break;
  }
};
