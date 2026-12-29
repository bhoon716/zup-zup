export type AnnouncementSearchType = "TITLE" | "CONTENT" | "TITLE_CONTENT";

export interface AnnouncementListItemResponse {
  id: number;
  title: string;
  previewContent: string;
  pinned: boolean;
  createdAt: string;
}

export interface AnnouncementDetailResponse {
  id: number;
  title: string;
  content: string;
  pinned: boolean;
  published: boolean;
  createdAt: string;
  updatedAt: string;
  firstPublishedAt: string | null;
  deletedAt: string | null;
}

export interface AnnouncementRequest {
  title: string;
  content: string;
  pinned?: boolean;
  published?: boolean;
  notify?: boolean;
}
