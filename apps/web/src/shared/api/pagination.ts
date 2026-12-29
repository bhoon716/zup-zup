import api from "./client";
import type { PagedModelResponse, PageResponse } from "@/shared/types/pagination";

export async function getPage<T>(
  path: string,
  params: { page: number; [key: string]: string | number | undefined },
): Promise<PageResponse<T>> {
  const { data } = await api.get<PagedModelResponse<T> | PageResponse<T>>(path, { params });
  if (!("page" in data)) {
    return data;
  }
  const { content, page } = data;
  return { content, ...page, last: page.number + 1 >= page.totalPages };
}
