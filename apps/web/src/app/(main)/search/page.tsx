"use client";

import { useState } from "react";
import { motion, AnimatePresence } from "framer-motion";
import { CourseSearchBar } from "@/features/course/components/course-search-bar";
import { CourseTable } from "@/features/course/components/course-table";
import { CourseTableSkeleton } from "@/features/course/components/course-table-skeleton";
import type { CourseSortOption } from "@/shared/types/api";
import { Button } from "@/shared/ui/button";
import { Input } from "@/shared/ui/input";
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from "@/shared/ui/select";
import { SlidersHorizontal, X, Search, ChevronRight, ListFilter } from "lucide-react";
import { CourseGuideModal } from "@/features/course/components/course-guide-modal";

import { useSearchPage } from "./useSearchPage";

interface MobileKeywordSearchProps {
  initialKeyword: string;
  isLoading: boolean;
  onSearch: (keyword: string) => void;
}

function MobileKeywordSearch({ initialKeyword, isLoading, onSearch }: MobileKeywordSearchProps) {
  const [keyword, setKeyword] = useState(initialKeyword);

  return (
    <form
      onSubmit={(event) => {
        event.preventDefault();
        onSearch(keyword);
      }}
      className="flex items-center gap-2"
    >
      <div className="relative min-w-0 flex-1">
        <Input
          type="search"
          maxLength={100}
          aria-label="강의명"
          placeholder="강의명"
          value={keyword}
          onChange={(event) => setKeyword(event.target.value)}
          className="h-10 rounded-lg bg-card pl-9"
        />
        <Search
          aria-hidden="true"
          className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground"
        />
      </div>
      <Button type="submit" disabled={isLoading} className="h-10 rounded-lg">
        {isLoading ? (
          <span className="h-4 w-4 rounded-full border-2 border-white/30 border-t-white animate-spin" />
        ) : (
          "검색"
        )}
      </Button>
    </form>
  );
}

export default function SearchPage() {
  const {
    searchTitle,
    searchBarProps,
    tableProps,
    isSemesterLoading,
    draftCondition,
    sortOption,
    sortOrder,
    setSortOrder,
    isFilterExpanded,
    setIsFilterExpanded,
    isLoading,
    error,
    handleSearch,
    handleSortOptionChange,
    searchConditionKey,
    activeFilters,
    activeFiltersCount,
    clearSingleFilter,
    resetAllFilters,
  } = useSearchPage();
  if (isSemesterLoading) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-[#fafafa] dark:bg-black">
        <div className="flex items-center gap-3 text-sm font-medium text-muted-foreground">
          <span className="h-4 w-4 animate-spin rounded-full border-2 border-primary/20 border-t-primary" />
          검색 데이터를 불러오는 중입니다.
        </div>
      </div>
    );
  }

  return (
    <div className="min-h-[calc(100dvh-4rem)] bg-background">
      <div className="sticky top-16 z-30 border-b bg-card/95 px-4 py-3 backdrop-blur-md lg:hidden">
        <div className="space-y-2">
          <MobileKeywordSearch
            key={draftCondition.keyword || "empty-mobile-keyword"}
            initialKeyword={draftCondition.keyword || ""}
            isLoading={isLoading}
            onSearch={(keyword) => {
              handleSearch({ ...draftCondition, keyword: keyword || undefined, name: undefined });
            }}
          />

          <button
            type="button"
            onClick={() => setIsFilterExpanded(!isFilterExpanded)}
            aria-expanded={isFilterExpanded}
            className="flex w-full items-center justify-between rounded-lg bg-muted/50 px-3 py-2.5 text-sm font-medium text-foreground transition-colors hover:bg-muted"
          >
            <div className="flex items-center gap-2">
              <SlidersHorizontal className="h-4 w-4 text-primary" />
              상세 검색 필터
              {activeFiltersCount > 0 && (
                <span className="ml-1 flex size-5 items-center justify-center rounded-full bg-primary text-xs text-primary-foreground">
                  {activeFiltersCount}
                </span>
              )}
            </div>
            <motion.div animate={{ rotate: isFilterExpanded ? 90 : 0 }} transition={{ duration: 0.2 }}>
              <ChevronRight className="h-5 w-5 text-muted-foreground" />
            </motion.div>
          </button>

          <AnimatePresence>
            {isFilterExpanded && (
              <motion.div
                initial={{ height: 0, opacity: 0 }}
                animate={{ height: "auto", opacity: 1 }}
                exit={{ height: 0, opacity: 0 }}
                transition={{
                  height: { duration: 0.3, ease: [0.04, 0.62, 0.23, 0.98] },
                  opacity: { duration: 0.2 },
                }}
                className="overflow-y-auto overflow-x-hidden max-h-[70vh] px-0.5 pb-2 will-change-[height]"
              >
                <div className="my-1 transform-gpu rounded-xl border bg-card p-2.5 shadow-sm">
                  <CourseSearchBar key="mobile-search-bar" {...searchBarProps} hideHeader />
                </div>
              </motion.div>
            )}
          </AnimatePresence>
        </div>
      </div>

      <main className="mx-auto w-full max-w-[1440px] px-4 py-5 sm:px-6 lg:py-6">
        <div className="grid gap-4 lg:grid-cols-[300px_minmax(0,1fr)] xl:gap-5">
          <aside className="hidden lg:block">
            <div className="sticky top-20 h-[calc(100dvh-6rem)] rounded-xl border bg-card p-3 shadow-sm">
              <CourseSearchBar key="desktop-search-bar" {...searchBarProps} />
            </div>
          </aside>

          <section className="min-w-0 space-y-4">
            <div className="flex flex-col gap-4">
              <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                <h1 className="min-w-0 truncate text-2xl font-bold tracking-tight text-foreground sm:text-3xl">
                  {searchTitle ? `"${searchTitle}"` : "강의 목록"}
                </h1>

                <div className="flex flex-wrap items-center gap-2 sm:flex-nowrap">
                  <CourseGuideModal />
                  <Select
                    value={sortOption}
                    onValueChange={(value) => handleSortOptionChange(value as CourseSortOption)}
                  >
                    <SelectTrigger
                      id="course-sort-trigger"
                      aria-controls="course-sort-content"
                      aria-label="정렬 기준"
                      className="h-9 min-w-[120px] rounded-lg bg-card"
                    >
                      <SelectValue placeholder="정렬" />
                    </SelectTrigger>
                    <SelectContent id="course-sort-content">
                      <SelectItem value="name">강의명</SelectItem>
                      <SelectItem value="popular">인기(찜)</SelectItem>
                      <SelectItem value="rating">평점순</SelectItem>
                      <SelectItem value="current">현재 신청 인원</SelectItem>
                      <SelectItem value="available">빈자리 수</SelectItem>
                    </SelectContent>
                  </Select>

                  <Button
                    type="button"
                    variant="outline"
                    size="icon"
                    className="h-9 w-9 rounded-lg border-border/60 text-muted-foreground"
                    onClick={() => setSortOrder((prev) => (prev === "asc" ? "desc" : "asc"))}
                    aria-label={sortOrder === "asc" ? "정렬 방향 오름차순" : "정렬 방향 내림차순"}
                    title={sortOrder === "asc" ? "오름차순 (작은 값 우선)" : "내림차순 (큰 값 우선)"}
                  >
                    {sortOrder === "asc" ? (
                      <ListFilter className="h-4 w-4 rotate-180" />
                    ) : (
                      <ListFilter className="h-4 w-4" />
                    )}
                  </Button>
                </div>
              </div>

              <AnimatePresence mode="popLayout">
                {activeFilters.length > 0 && (
                  <motion.div
                    layout
                    initial={{ opacity: 0, y: -10 }}
                    animate={{ opacity: 1, y: 0 }}
                    exit={{ opacity: 0, scale: 0.95 }}
                    className="flex flex-wrap items-center gap-1.5"
                  >
                    {activeFilters.map((filter) => (
                      <motion.div
                        layout
                        key={filter.id}
                        initial={{ opacity: 0, scale: 0.8 }}
                        animate={{ opacity: 1, scale: 1 }}
                        exit={{ opacity: 0, scale: 0.8 }}
                        className="flex items-center gap-1 rounded-md border border-border/50 bg-muted/30 px-2 py-1 text-xs font-medium text-muted-foreground"
                      >
                        {filter.label}
                        <button
                          type="button"
                          className="ml-0.5 transition-colors hover:text-foreground"
                          onClick={() => clearSingleFilter(filter.patch)}
                        >
                          <X className="h-3 w-3" />
                        </button>
                      </motion.div>
                    ))}
                    <motion.div layout>
                      <Button
                        variant="ghost"
                        size="sm"
                        className="h-6 px-1.5 text-xs font-medium text-muted-foreground hover:text-primary"
                        onClick={resetAllFilters}
                      >
                        초기화
                      </Button>
                    </motion.div>
                  </motion.div>
                )}
              </AnimatePresence>
            </div>

            {isLoading ? (
              <CourseTableSkeleton />
            ) : error ? (
              <div className="rounded-2xl border border-destructive/20 bg-destructive/5 px-6 py-20 text-center">
                <p className="text-sm font-bold text-destructive">강의 검색에 실패했습니다.</p>
              </div>
            ) : (
              <CourseTable key={searchConditionKey} {...tableProps} />
            )}
          </section>
        </div>
      </main>
    </div>
  );
}
