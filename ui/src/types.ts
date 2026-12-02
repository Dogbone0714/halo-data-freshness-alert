export type FreshnessStatus = "EXPIRED" | "DUE_SOON" | "FRESH" | "UNSET" | "DISABLED";

export interface FreshnessResult {
  status: FreshnessStatus;
  verifiedDate?: string | null;
  dateSource: "annotation" | "publishTime" | "none";
  cycleMonths: number;
  cycleSource: "post" | "category" | "default";
  nextReviewDate?: string | null;
  daysUntilReview?: number | null;
  elapsedMonths?: number | null;
  note?: string | null;
}

export type LinkCheckLevel = "OK" | "WARN" | "BROKEN";

export interface LinkCheckResult {
  url: string;
  text: string;
  level: LinkCheckLevel;
  statusCode?: number | null;
  finalUrl?: string | null;
  error?: string | null;
  durationMs: number;
}

export interface LinkReport {
  postName: string;
  checkedAt: string;
  total: number;
  ok: number;
  warn: number;
  broken: number;
  skipped: number;
  results?: LinkCheckResult[] | null;
}

export interface PostFreshnessItem {
  name: string;
  title: string;
  permalink?: string | null;
  published: boolean;
  visible?: string | null;
  publishTime?: string | null;
  categories: string[];
  freshness: FreshnessResult;
  linkReport?: LinkReport | null;
}

export interface ListResponse {
  today: string;
  items: PostFreshnessItem[];
}

export interface LinkCheckRunState {
  anchorAt?: string | null;
  lastRunAt?: string | null;
  lastFinishedAt?: string | null;
  trigger?: "schedule" | "manual" | null;
  checkedPosts?: number | null;
  postsWithBroken?: number | null;
  brokenLinks?: number | null;
  warnLinks?: number | null;
  notified?: number | null;
  error?: string | null;
}

export interface LinkCheckStatus {
  enabled: boolean;
  frequency: "OFF" | "DAILY" | "WEEKLY" | "MONTHLY";
  hour: number;
  scope: "PUBLISHED" | "ATTENTION";
  zoneId: string;
  running: boolean;
  nextRunAt?: string | null;
  last?: LinkCheckRunState | null;
}
