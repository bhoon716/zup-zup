import { Loader2, X } from "lucide-react";
import { format } from "date-fns";

import { Button } from "@/shared/ui/button";
import { Input } from "@/shared/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/shared/ui/select";
import { FeedbackPagination } from "@/features/feedback/components/feedback-pagination";

import {
  DELETION_OPTIONS,
  ORDER_OPTIONS,
  SEARCH_OPTIONS,
  STATUS_OPTIONS,
  TYPE_LABELS,
} from "./feedback-options";

import type { useAdminFeedbackPage } from "./useAdminFeedbackPage";

export function FeedbackListPane({
  selectedId,
  deletionFilter,
  order,
  page,
  keywordDraft,
  setKeywordDraft,
  search,
  listHeadingRef,
  selectionTriggerRef,
  keywordInputRef,
  listQuery,
  listData,
  totalPages,
  handleFeedbackSelection,
  handleDeletionFilterChange,
  handleOrderChange,
  handlePageChange,
  applySearch,
  canResetSearch,
}: ReturnType<typeof useAdminFeedbackPage>["list"]) {
  return (
    <section
      aria-label="문의 목록"
      className={`min-h-0 min-w-0 flex-col overflow-hidden rounded-xl border border-slate-200 bg-white ${selectedId === null ? "flex" : "hidden md:flex"}`}
    >
      <div className="border-b border-slate-200 px-3 py-2.5">
        <h2 ref={listHeadingRef} tabIndex={-1} className="mb-2 text-sm font-semibold text-slate-900">
          {"문의 목록 "}
          {listData && <span className="ml-1 font-normal text-slate-500">{listData.totalElements}건</span>}
        </h2>
        <form
          role="search"
          aria-label="문의 검색"
          className="mb-2 flex items-center gap-2"
          onSubmit={(event) => {
            event.preventDefault();
            applySearch({ ...search, keyword: keywordDraft.trim() });
          }}
        >
          <Select
            value={search.searchType}
            onValueChange={(value) => {
              const option = SEARCH_OPTIONS.find((candidate) => candidate.value === value);
              if (option) applySearch({ ...search, searchType: option.value });
            }}
          >
            <SelectTrigger aria-label="검색 범위" size="sm" className="shrink-0 gap-1 px-2 text-xs">
              <SelectValue />
            </SelectTrigger>
            <SelectContent position="popper" align="start">
              {SEARCH_OPTIONS.map(({ value, label }) => (
                <SelectItem key={value} value={value}>
                  {label}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
          <div className="relative min-w-0 flex-1">
            <Input
              ref={keywordInputRef}
              type="search"
              aria-label="문의 검색어"
              placeholder="검색어 입력"
              maxLength={100}
              value={keywordDraft}
              onChange={(event) => setKeywordDraft(event.target.value)}
              className={`h-8 px-2 text-xs md:text-xs [&::-webkit-search-cancel-button]:hidden ${canResetSearch ? "pr-7" : ""}`}
            />
            {canResetSearch && (
              <Button
                type="button"
                variant="ghost"
                size="icon-xs"
                aria-label="초기화"
                title="검색어 초기화"
                className="absolute inset-y-1 right-1 text-slate-600"
                onClick={() => {
                  setKeywordDraft("");
                  applySearch({ ...search, keyword: "" });
                  keywordInputRef.current?.focus();
                }}
              >
                <X aria-hidden="true" />
              </Button>
            )}
          </div>
          <Button type="submit" size="sm" className="px-2.5 text-xs">
            검색
          </Button>
        </form>
        <div className="grid grid-cols-2 gap-2">
          <div className="min-w-0">
            <label htmlFor="feedback-deletion" className="mb-1 block text-xs text-slate-600">
              표시
            </label>
            <Select value={deletionFilter} onValueChange={handleDeletionFilterChange}>
              <SelectTrigger id="feedback-deletion" size="sm" className="w-full text-xs">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {DELETION_OPTIONS.map(({ value, label }) => (
                  <SelectItem key={value} value={value}>
                    {label}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
          <div className="min-w-0">
            <label htmlFor="feedback-order" className="mb-1 block text-xs text-slate-600">
              정렬
            </label>
            <Select value={order} onValueChange={handleOrderChange}>
              <SelectTrigger id="feedback-order" size="sm" className="w-full text-xs">
                <SelectValue />
              </SelectTrigger>
              <SelectContent>
                {ORDER_OPTIONS.map(({ value, label }) => (
                  <SelectItem key={value} value={value}>
                    {label}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </div>
        </div>
      </div>
      <div
        key={`${deletionFilter}-${order}-${page}-${search.searchType}-${search.keyword}`}
        className="min-h-0 flex-1 md:overflow-y-auto"
      >
        {listQuery.isLoading ? (
          <div role="status" className="flex items-center justify-center gap-2 p-5 text-sm text-slate-600">
            <Loader2 className="size-4 animate-spin" /> 문의를 불러오는 중
          </div>
        ) : listQuery.isError ? (
          <div className="p-4 text-center text-sm text-slate-600">
            <p>문의 목록을 불러오지 못했습니다.</p>
            <Button variant="outline" size="sm" className="mt-2" onClick={() => void listQuery.refetch()}>
              다시 시도
            </Button>
          </div>
        ) : listData?.content.length ? (
          <ul className="divide-y divide-slate-100">
            {listData.content.map((item) => {
              const status = STATUS_OPTIONS.find(({ value }) => value === item.status);
              const isSelected = selectedId === item.id;
              return (
                <li key={item.id}>
                  <button
                    type="button"
                    aria-current={isSelected ? "true" : undefined}
                    onClick={(event) => {
                      selectionTriggerRef.current = event.currentTarget;
                      handleFeedbackSelection(item.id);
                    }}
                    className={`flex w-full cursor-pointer flex-col gap-1 px-3 py-2.5 text-left transition-colors focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-primary ${isSelected ? "bg-slate-100" : "hover:bg-slate-50"}`}
                  >
                    <span className="flex w-full items-baseline justify-between gap-2">
                      <span className="truncate text-sm font-semibold text-slate-900">{item.title}</span>
                      {status && (
                        <span className={`shrink-0 text-xs ${status.textColor}`}>{status.label}</span>
                      )}
                    </span>
                    <span className="flex w-full items-baseline gap-x-1.5 text-xs text-slate-600">
                      <span className="shrink-0">{TYPE_LABELS[item.type]}</span>
                      <span aria-hidden="true" className="text-slate-400">
                        ·
                      </span>
                      <span className="truncate">{item.authorLabel}</span>
                      {item.deleted && <span className="shrink-0">삭제됨</span>}
                      <time
                        dateTime={item.createdAt}
                        className="ml-auto shrink-0 tabular-nums text-slate-500"
                      >
                        {format(new Date(item.createdAt), "MM.dd HH:mm")}
                      </time>
                    </span>
                  </button>
                </li>
              );
            })}
          </ul>
        ) : (
          <p className="p-5 text-center text-sm text-slate-600">
            {search.keyword ? "검색 결과가 없습니다." : "표시할 문의가 없습니다."}
          </p>
        )}
      </div>
      {(totalPages > 1 || page > 0) && (
        <FeedbackPagination
          page={page}
          totalPages={totalPages}
          onChange={handlePageChange}
          className="gap-0.5 border-t border-slate-200 px-1 py-1.5"
        />
      )}
    </section>
  );
}
