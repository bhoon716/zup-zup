import api from "@/shared/api/client";
import { normalizePage } from "@/shared/api/pagination";
import type {
  AnnouncementDetailResponse,
  AnnouncementListItemResponse,
  AnnouncementSearchType,
  PageResponse,
  PagedModelResponse,
} from "@/shared/types/api";

export interface AnnouncementSearchParams {
  keyword?: string;
  searchType?: AnnouncementSearchType;
  page?: number;
}

export const getAnnouncements = async (
  params: AnnouncementSearchParams = {},
): Promise<PageResponse<AnnouncementListItemResponse>> => {
  const keyword = params.keyword?.trim();
  const { data } = await api.get<
    PagedModelResponse<AnnouncementListItemResponse> | PageResponse<AnnouncementListItemResponse>
  >("/api/v1/announcements", {
    params: {
      keyword: keyword ? keyword : undefined,
      searchType: params.searchType ?? "TITLE_CONTENT",
      page: params.page ?? 0,
    },
  });
  return normalizePage(data);
};

export const getAnnouncement = async (id: number): Promise<AnnouncementDetailResponse> => {
  const { data } = await api.get<AnnouncementDetailResponse>(`/api/v1/announcements/${id}`);
  return data;
};
