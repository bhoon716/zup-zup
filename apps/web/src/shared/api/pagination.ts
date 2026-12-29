import type { PagedModelResponse, PageResponse } from "@/shared/types/pagination";

export function normalizePage<T>(data: PagedModelResponse<T> | PageResponse<T>): PageResponse<T> {
  if (!("page" in data)) {
    return data;
  }
  const { content, page } = data;
  return { content, ...page, last: page.number + 1 >= page.totalPages };
}
