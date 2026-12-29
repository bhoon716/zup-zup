interface Sort {
  empty: boolean;
  sorted: boolean;
  unsorted: boolean;
}

interface Pageable {
  pageNumber: number;
  pageSize: number;
  sort: Sort;
}

interface PageContent<T> {
  content: T[];
  size: number;
  number: number;
  first: boolean;
  last: boolean;
  numberOfElements: number;
  empty: boolean;
}

export interface SliceResponse<T> extends PageContent<T> {
  pageable: Pageable & { offset: number; paged: boolean; unpaged: boolean };
  sort: Sort;
}

export interface PageResponse<T> {
  content: T[];
  number: number;
  size: number;
  last: boolean;
  totalElements: number;
  totalPages: number;
}

export interface PagedModelResponse<T> {
  content: T[];
  page: {
    number: number;
    size: number;
    totalElements: number;
    totalPages: number;
  };
}
