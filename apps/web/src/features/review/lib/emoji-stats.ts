import type { EmojiReviewResponse } from "@/shared/types/api";

export function toggleEmojiStats(items: readonly EmojiReviewResponse[], emoji: string) {
  const stats = new Map(items.map((item) => [item.emoji, item]));
  const previous = stats.get(emoji) ?? { emoji, count: 0, isMine: false };
  const count = previous.count + (previous.isMine ? -1 : 1);
  stats.set(emoji, { ...previous, count, isMine: !previous.isMine });

  return [...stats.values()]
    .filter((item) => item.count > 0)
    .sort((left, right) => right.count - left.count || left.emoji.localeCompare(right.emoji));
}
