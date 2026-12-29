import api from "@/shared/api/client";
import { getPage } from "@/shared/api/pagination";
import type {
  AnnouncementDetailResponse,
  AnnouncementListItemResponse,
  AnnouncementSearchType,
  PageResponse,
} from "@/shared/types/api";

const announcementsPath = "/api/v1/announcements";

export interface AnnouncementSearchParams {
  keyword?: string;
  searchType?: AnnouncementSearchType;
  page?: number;
}

export const getAnnouncements = async (
  params: AnnouncementSearchParams = {},
): Promise<PageResponse<AnnouncementListItemResponse>> => {
  const keyword = params.keyword?.trim();
  return getPage<AnnouncementListItemResponse>(announcementsPath, {
    keyword: keyword || undefined,
    searchType: params.searchType ?? "TITLE_CONTENT",
    page: params.page ?? 0,
  });
};

export const getAnnouncement = async (id: number): Promise<AnnouncementDetailResponse> => {
  const { data } = await api.get<AnnouncementDetailResponse>(`${announcementsPath}/${id}`);
  return data;
};
