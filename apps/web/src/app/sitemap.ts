import type { MetadataRoute } from "next";
import { SITE_URL } from "@/shared/seo/branding";

export default async function sitemap(): Promise<MetadataRoute.Sitemap> {
  const baseUrl = SITE_URL;

  const staticRoutes: MetadataRoute.Sitemap = [
    {
      url: baseUrl,
      changeFrequency: "daily",
      priority: 1.0,
    },
    {
      url: `${baseUrl}/search`,
      changeFrequency: "daily",
      priority: 0.9,
    },
    {
      url: `${baseUrl}/announcements`,
      changeFrequency: "daily",
      priority: 0.7,
    },
    {
      url: `${baseUrl}/privacy`,
      changeFrequency: "monthly",
      priority: 0.3,
    },
    {
      url: `${baseUrl}/terms`,
      changeFrequency: "monthly",
      priority: 0.3,
    },
  ];

  const apiUrl = process.env.API_URL || process.env.NEXT_PUBLIC_API_URL;
  if (!apiUrl) {
    return staticRoutes;
  }

  const dynamicRoutes: MetadataRoute.Sitemap = [];

  try {
    const annRes = await fetch(new URL("/api/v1/announcements", apiUrl), {
      next: { revalidate: 3600 },
    });
    if (annRes.ok) {
      const annData = (await annRes.json()) as { content?: { id: number; updatedAt?: string }[] };
      if (Array.isArray(annData.content)) {
        annData.content.forEach((ann) => {
          dynamicRoutes.push({
            url: `${baseUrl}/announcements/${ann.id}`,
            ...(ann.updatedAt && Number.isFinite(Date.parse(ann.updatedAt))
              ? { lastModified: new Date(ann.updatedAt) }
              : {}),
            changeFrequency: "weekly",
            priority: 0.6,
          });
        });
      }
    }
  } catch {}

  return [...staticRoutes, ...dynamicRoutes];
}
