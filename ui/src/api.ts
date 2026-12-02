import { axiosInstance } from "@halo-dev/api-client";
import type { LinkReport, ListResponse, PostFreshnessItem } from "./types";

const BASE = "/apis/console.api.freshness.dogbone0714.github.io/v1alpha1";

export const freshnessApi = {
  async list(): Promise<ListResponse> {
    const { data } = await axiosInstance.get<ListResponse>(`${BASE}/posts`);
    return data;
  },
  async markReviewed(name: string, date?: string): Promise<PostFreshnessItem> {
    const { data } = await axiosInstance.post<PostFreshnessItem>(
      `${BASE}/posts/${encodeURIComponent(name)}/mark-reviewed`,
      { date: date || null },
    );
    return data;
  },
  async checkLinks(name: string): Promise<LinkReport> {
    const { data } = await axiosInstance.post<LinkReport>(
      `${BASE}/posts/${encodeURIComponent(name)}/check-links`,
    );
    return data;
  },
  async linkReport(name: string): Promise<LinkReport> {
    const { data } = await axiosInstance.get<LinkReport>(
      `${BASE}/posts/${encodeURIComponent(name)}/link-report`,
    );
    return data;
  },
};
