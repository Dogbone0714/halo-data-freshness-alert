import { axiosInstance } from "@halo-dev/api-client";
import type { LinkCheckStatus, LinkReport, ListResponse, PostFreshnessItem } from "./types";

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
  async scheduleStatus(): Promise<LinkCheckStatus> {
    const { data } = await axiosInstance.get<LinkCheckStatus>(`${BASE}/link-checks/-/status`);
    return data;
  },
  /** 立即在背景執行完整檢查；回傳 false 表示已有檢查在執行中。 */
  async runScheduleNow(): Promise<boolean> {
    const res = await axiosInstance.post(`${BASE}/link-checks/-/run`, null, {
      validateStatus: (s) => s === 202 || s === 409,
    });
    return res.status === 202;
  },
};
