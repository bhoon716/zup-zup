import { Fragment } from "react";
import { ChevronLeft, ChevronRight } from "lucide-react";
import { Button } from "@/shared/ui/button";
import { type InboxPage } from "../lib/inbox-schema";

export function InboxPagination({
  results,
  disabled,
  onPageChange,
}: {
  results: InboxPage;
  disabled: boolean;
  onPageChange: (page: number) => void;
}) {
  const { number: page, totalPages } = results;

  const visiblePages = Math.min(3, totalPages);
  const firstPage = Math.max(0, Math.min(page - 1, totalPages - visiblePages));
  const nearbyPages = Array.from({ length: visiblePages }, (_, index) => firstPage + index);
  const pageNumbers = [...new Set([0, ...nearbyPages, totalPages - 1])];

  return (
    <nav aria-label="알림 목록 페이지 이동" className="ml-auto flex items-center gap-0.5">
      <Button
        type="button"
        variant="ghost"
        size="icon-sm"
        aria-label="이전 페이지"
        disabled={disabled || page === 0}
        onClick={() => onPageChange(page - 1)}
      >
        <ChevronLeft aria-hidden="true" />
      </Button>
      {pageNumbers.map((number, index) => (
        <Fragment key={number}>
          {index > 0 && number - pageNumbers[index - 1] > 1 && (
            <span aria-hidden="true" className="text-xs text-slate-500">
              …
            </span>
          )}
          <Button
            type="button"
            variant={number === page ? "default" : "ghost"}
            size="icon-sm"
            aria-label={`${number + 1} 페이지`}
            aria-current={number === page ? "page" : undefined}
            disabled={disabled}
            onClick={() => onPageChange(number)}
          >
            {number + 1}
          </Button>
        </Fragment>
      ))}
      <Button
        type="button"
        variant="ghost"
        size="icon-sm"
        aria-label="다음 페이지"
        disabled={disabled || page + 1 >= totalPages}
        onClick={() => onPageChange(page + 1)}
      >
        <ChevronRight aria-hidden="true" />
      </Button>
    </nav>
  );
}
