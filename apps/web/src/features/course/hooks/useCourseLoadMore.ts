import { useRef, useEffect } from "react";

export function useCourseLoadMore(
  hasCourses: boolean,
  hasMore?: boolean,
  isFetchingNextPage?: boolean,
  onLoadMore?: () => void,
) {
  const loadMoreTarget = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const target = loadMoreTarget.current;
    if (!hasCourses || !target) return;
    const observer = new IntersectionObserver(
      (entries) => {
        if (hasMore && !isFetchingNextPage && entries.some((entry) => entry.isIntersecting)) onLoadMore?.();
      },
      { rootMargin: "180px", threshold: 0.1 },
    );
    observer.observe(target);
    return () => observer.disconnect();
  }, [hasCourses, hasMore, isFetchingNextPage, onLoadMore]);
  return loadMoreTarget;
}
