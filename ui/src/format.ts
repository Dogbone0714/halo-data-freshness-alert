import type { FreshnessResult, FreshnessStatus, LinkReport } from "./types";

export const STATUS_LABELS: Record<FreshnessStatus, string> = {
  EXPIRED: "已過期",
  DUE_SOON: "即將到期",
  FRESH: "正常",
  UNSET: "未設定確認日",
  DISABLED: "不需提醒",
};

export const STATUS_STATE: Record<FreshnessStatus, "default" | "success" | "warning" | "error"> = {
  EXPIRED: "error",
  DUE_SOON: "warning",
  FRESH: "success",
  UNSET: "default",
  DISABLED: "default",
};

export const CYCLE_SOURCE_LABELS: Record<FreshnessResult["cycleSource"], string> = {
  post: "文章設定",
  category: "分類設定",
  default: "全站預設",
};

export function formatDate(value: string | null | undefined): string {
  if (!value) return "—";
  return value.slice(0, 10).replace(/-/g, "/");
}

export function formatDateTime(value: string | null | undefined): string {
  if (!value) return "—";
  const d = new Date(value);
  if (Number.isNaN(d.getTime())) return value;
  return d.toLocaleString("zh-TW", { hour12: false });
}

export function describeDue(f: FreshnessResult): string {
  if (f.daysUntilReview == null) return "";
  if (f.daysUntilReview <= 0) return `已逾期 ${-f.daysUntilReview} 天`;
  return `${f.daysUntilReview} 天後到期`;
}

export function linkSummary(report?: LinkReport | null): string {
  if (!report) return "尚未檢查";
  if (report.total === 0) return "無官方連結";
  const parts = [`${report.ok}/${report.total} 正常`];
  if (report.broken) parts.push(`${report.broken} 失效`);
  if (report.warn) parts.push(`${report.warn} 待確認`);
  return parts.join("・");
}

export function todayString(): string {
  const d = new Date();
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}
