<script setup lang="ts">
import {
  Dialog,
  IconExternalLinkLine,
  IconHistoryLine,
  IconRefreshLine,
  Toast,
  VButton,
  VCard,
  VDropdownDivider,
  VDropdownItem,
  VEmpty,
  VEntity,
  VEntityContainer,
  VEntityField,
  VLoading,
  VPageHeader,
  VSpace,
  VStatusDot,
  VTabbar,
  VTag,
} from "@halo-dev/components";
import { utils } from "@halo-dev/ui-shared";
import { computed, onMounted, ref } from "vue";
import { freshnessApi } from "@/api";
import LinkReportModal from "@/components/LinkReportModal.vue";
import ScheduleStatusBar from "@/components/ScheduleStatusBar.vue";
import FreshnessDialog from "@/components/FreshnessDialog.vue";
import {
  CYCLE_SOURCE_LABELS,
  STATUS_LABELS,
  STATUS_STATE,
  describeDue,
  formatDate,
  linkSummary,
  todayString,
} from "@/format";
import type { FreshnessStatus, LinkReport, PostFreshnessItem } from "@/types";

type TabId = "attention" | FreshnessStatus | "all";

const canManage = utils.permission.has(["plugin:data-freshness-alert:manage"]);

const loading = ref(false);
const items = ref<PostFreshnessItem[]>([]);
const today = ref("");
const activeTab = ref<TabId>("attention");
const keyword = ref("");
const busy = ref<Record<string, boolean>>({});

const STATUS_ORDER: Record<FreshnessStatus, number> = {
  EXPIRED: 0,
  DUE_SOON: 1,
  UNSET: 2,
  FRESH: 3,
  DISABLED: 4,
};

async function load() {
  loading.value = true;
  try {
    const data = await freshnessApi.list();
    items.value = data.items;
    today.value = data.today;
  } catch (e) {
    console.error(e);
    Toast.error("載入失敗，請稍後再試");
  } finally {
    loading.value = false;
  }
}

onMounted(load);

const counts = computed(() => {
  const c: Record<FreshnessStatus, number> = { EXPIRED: 0, DUE_SOON: 0, FRESH: 0, UNSET: 0, DISABLED: 0 };
  items.value.forEach((i) => c[i.freshness.status]++);
  return c;
});

const brokenLinkPosts = computed(
  () => items.value.filter((i) => (i.linkReport?.broken ?? 0) > 0).length,
);

const tabs = computed(() => [
  { id: "attention", label: `需處理 (${counts.value.EXPIRED + counts.value.DUE_SOON})` },
  { id: "EXPIRED", label: `已過期 (${counts.value.EXPIRED})` },
  { id: "DUE_SOON", label: `即將到期 (${counts.value.DUE_SOON})` },
  { id: "UNSET", label: `未設定 (${counts.value.UNSET})` },
  { id: "FRESH", label: `正常 (${counts.value.FRESH})` },
  { id: "DISABLED", label: `不需提醒 (${counts.value.DISABLED})` },
  { id: "all", label: `全部 (${items.value.length})` },
]);

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  return items.value
    .filter((i) => {
      const s = i.freshness.status;
      if (activeTab.value === "attention" && s !== "EXPIRED" && s !== "DUE_SOON") return false;
      if (activeTab.value !== "attention" && activeTab.value !== "all" && s !== activeTab.value)
        return false;
      if (kw && !i.title.toLowerCase().includes(kw) && !i.categories.some((c) => c.toLowerCase().includes(kw)))
        return false;
      return true;
    })
    .sort((a, b) => {
      const byStatus = STATUS_ORDER[a.freshness.status] - STATUS_ORDER[b.freshness.status];
      if (byStatus !== 0) return byStatus;
      return (a.freshness.daysUntilReview ?? Infinity) - (b.freshness.daysUntilReview ?? Infinity);
    });
});

function replaceItem(updated: PostFreshnessItem) {
  const idx = items.value.findIndex((i) => i.name === updated.name);
  if (idx >= 0) items.value.splice(idx, 1, updated);
}

function editorRoute(item: PostFreshnessItem) {
  return { name: "PostEditor", query: { name: item.name } };
}

// ---- 標記已複查 ----
const dateModal = ref<{ item: PostFreshnessItem; date: string } | null>(null);
function openDateModal(item: PostFreshnessItem) {
  dateModal.value = { item, date: item.freshness.verifiedDate ?? today.value ?? todayString() };
}

function closeDateModal() {
  dateModal.value = null;
}

async function markReviewed(item: PostFreshnessItem, date?: string) {
  busy.value[item.name] = true;
  try {
    const updated = await freshnessApi.markReviewed(item.name, date);
    replaceItem(updated);
    Toast.success(`已將「${item.title}」的資料確認日設為 ${formatDate(updated.freshness.verifiedDate)}`);
  } catch (e) {
    console.error(e);
    Toast.error("更新失敗");
  } finally {
    busy.value[item.name] = false;
  }
}

function confirmMarkToday(item: PostFreshnessItem) {
  Dialog.info({
    title: "標記為已複查",
    description: `確認已核對「${item.title}」的官方資料？資料確認日將更新為今天（${formatDate(today.value || todayString())}）。`,
    confirmText: "確認",
    cancelText: "取消",
    onConfirm: () => markReviewed(item),
  });
}

async function submitDateModal() {
  if (!dateModal.value) return;
  const { item, date } = dateModal.value;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
    Toast.warning("請選擇日期");
    return;
  }
  closeDateModal();
  await markReviewed(item, date);
}

// ---- 連結檢查 ----
const reportModal = ref<{ item: PostFreshnessItem; report?: LinkReport | null; loading: boolean } | null>(
  null,
);

async function runCheck(item: PostFreshnessItem): Promise<LinkReport | null> {
  busy.value[item.name] = true;
  try {
    const report = await freshnessApi.checkLinks(item.name);
    replaceItem({ ...item, linkReport: { ...report, results: null } });
    return report;
  } catch (e) {
    console.error(e);
    Toast.error(`「${item.title}」連結檢查失敗`);
    return null;
  } finally {
    busy.value[item.name] = false;
  }
}

async function openReport(item: PostFreshnessItem) {
  reportModal.value = { item, report: null, loading: true };
  try {
    reportModal.value.report = item.linkReport ? await freshnessApi.linkReport(item.name) : null;
  } catch {
    reportModal.value.report = null;
  } finally {
    if (reportModal.value) reportModal.value.loading = false;
  }
}

async function checkAndShow(item: PostFreshnessItem) {
  reportModal.value = { item, report: null, loading: true };
  const report = await runCheck(item);
  if (reportModal.value) {
    reportModal.value.report = report;
    reportModal.value.loading = false;
  }
}

const batch = ref<{ done: number; total: number } | null>(null);

async function batchCheck() {
  const targets = filtered.value.filter((i) => i.freshness.status !== "DISABLED");
  if (!targets.length) {
    Toast.info("目前清單沒有文章");
    return;
  }
  batch.value = { done: 0, total: targets.length };
  let broken = 0;
  for (const item of targets) {
    const report = await runCheck(item);
    if (report?.broken) broken++;
    batch.value.done++;
  }
  batch.value = null;
  if (broken) Toast.warning(`檢查完成，${broken} 篇文章有失效連結`);
  else Toast.success("檢查完成，沒有發現失效連結");
}
</script>

<template>
  <VPageHeader title="待複查文章">
    <template #icon>
      <IconHistoryLine />
    </template>
    <template #actions>
      <VSpace>
        <VButton v-if="canManage" :loading="!!batch" :disabled="loading" @click="batchCheck">
          {{ batch ? `檢查連結中 ${batch.done}/${batch.total}` : "檢查目前清單的連結" }}
        </VButton>
        <VButton type="secondary" :loading="loading" @click="load">
          <template #icon>
            <IconRefreshLine />
          </template>
          重新整理
        </VButton>
      </VSpace>
    </template>
  </VPageHeader>

  <div class="freshness-page">
    <div class="freshness-stats">
      <button class="freshness-stat freshness-stat--expired" @click="activeTab = 'EXPIRED'">
        <span class="freshness-stat__value">{{ counts.EXPIRED }}</span>
        <span class="freshness-stat__label">已過期</span>
      </button>
      <button class="freshness-stat freshness-stat--due" @click="activeTab = 'DUE_SOON'">
        <span class="freshness-stat__value">{{ counts.DUE_SOON }}</span>
        <span class="freshness-stat__label">即將到期</span>
      </button>
      <button class="freshness-stat" @click="activeTab = 'UNSET'">
        <span class="freshness-stat__value">{{ counts.UNSET }}</span>
        <span class="freshness-stat__label">未設定確認日</span>
      </button>
      <button class="freshness-stat freshness-stat--ok" @click="activeTab = 'FRESH'">
        <span class="freshness-stat__value">{{ counts.FRESH }}</span>
        <span class="freshness-stat__label">正常</span>
      </button>
      <div class="freshness-stat freshness-stat--static">
        <span class="freshness-stat__value">{{ brokenLinkPosts }}</span>
        <span class="freshness-stat__label">篇含失效連結</span>
      </div>
    </div>

    <ScheduleStatusBar :can-manage="canManage" @finished="load" />

    <VCard :body-class="['!p-0']">
      <template #header>
        <div class="freshness-toolbar">
          <VTabbar
            v-model:active-id="activeTab"
            :items="tabs"
            type="outline"
            class="freshness-toolbar__tabs"
          />
          <input
            v-model="keyword"
            class="freshness-toolbar__search"
            type="search"
            placeholder="搜尋標題或分類"
          />
        </div>
      </template>

      <VLoading v-if="loading && !items.length" />
      <VEmpty
        v-else-if="!filtered.length"
        title="沒有符合的文章"
        :message="activeTab === 'attention' ? '目前沒有過期或即將到期的文章 🎉' : '換個分頁或關鍵字試試看'"
      />
      <VEntityContainer v-else>
        <VEntity v-for="item in filtered" :key="item.name">
          <template #start>
            <VEntityField :title="item.title" :route="editorRoute(item)" width="100%">
              <template #extra>
                <VSpace>
                  <VTag v-for="c in item.categories" :key="c">{{ c }}</VTag>
                  <VTag v-if="!item.published" theme="secondary">未發布</VTag>
                  <a
                    v-if="item.permalink && item.published"
                    :href="item.permalink"
                    target="_blank"
                    rel="noopener"
                    class="freshness-open"
                    title="開啟文章"
                  >
                    <IconExternalLinkLine />
                  </a>
                </VSpace>
              </template>
              <template #description>
                <span class="freshness-desc">
                  資料確認日 {{ formatDate(item.freshness.verifiedDate) }}
                  <template v-if="item.freshness.dateSource === 'publishTime'">（以發布時間代替）</template>
                  <template v-if="item.freshness.status !== 'DISABLED'">
                    ・週期 {{ item.freshness.cycleMonths }} 個月（{{
                      CYCLE_SOURCE_LABELS[item.freshness.cycleSource]
                    }}）
                  </template>
                  <template v-if="item.freshness.nextReviewDate">
                    ・建議複查日 {{ formatDate(item.freshness.nextReviewDate) }}
                  </template>
                </span>
              </template>
            </VEntityField>
          </template>
          <template #end>
            <VEntityField>
              <template #description>
                <button
                  class="freshness-links"
                  :class="{
                    'freshness-links--broken': (item.linkReport?.broken ?? 0) > 0,
                    'freshness-links--warn': !item.linkReport?.broken && (item.linkReport?.warn ?? 0) > 0,
                  }"
                  :disabled="busy[item.name]"
                  @click="item.linkReport ? openReport(item) : checkAndShow(item)"
                >
                  {{ busy[item.name] ? "處理中…" : linkSummary(item.linkReport) }}
                </button>
              </template>
            </VEntityField>
            <VEntityField>
              <template #description>
                <div class="freshness-status">
                  <VStatusDot
                    :state="STATUS_STATE[item.freshness.status]"
                    :text="STATUS_LABELS[item.freshness.status]"
                  />
                  <span v-if="describeDue(item.freshness)" class="freshness-status__due">
                    {{ describeDue(item.freshness) }}
                  </span>
                </div>
              </template>
            </VEntityField>
          </template>
          <template #dropdownItems>
            <template v-if="canManage">
              <VDropdownItem @click="confirmMarkToday(item)">標記今天已複查</VDropdownItem>
              <VDropdownItem @click="openDateModal(item)">
                指定資料確認日…
              </VDropdownItem>
              <VDropdownDivider />
              <VDropdownItem @click="checkAndShow(item)">檢查文中官方連結</VDropdownItem>
            </template>
            <VDropdownItem v-if="item.linkReport" @click="openReport(item)">查看連結報告</VDropdownItem>
            <VDropdownItem @click="$router.push(editorRoute(item))">編輯文章</VDropdownItem>
          </template>
        </VEntity>
      </VEntityContainer>
    </VCard>
  </div>

  <FreshnessDialog v-if="dateModal" :width="420" title="指定資料確認日" @close="closeDateModal">
    <p class="freshness-modal__hint">「{{ dateModal.item.title }}」最後一次核對官方資料的日期：</p>
    <input v-model="dateModal.date" type="date" class="freshness-modal__date" :max="today || undefined" />
    <template #footer>
      <VSpace>
        <VButton type="secondary" @click="submitDateModal">儲存</VButton>
        <VButton @click="closeDateModal">取消</VButton>
      </VSpace>
    </template>
  </FreshnessDialog>

  <LinkReportModal
    v-if="reportModal"
    :title="reportModal.item.title"
    :report="reportModal.report"
    :loading="reportModal.loading"
    :can-manage="canManage"
    @close="reportModal = null"
    @recheck="checkAndShow(reportModal.item)"
  />
</template>

<style scoped>
.freshness-page {
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.freshness-stats {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(150px, 1fr));
  gap: 12px;
}
.freshness-stat {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  padding: 14px 16px;
  border-radius: 8px;
  background: var(--ui-color-surface, #fff);
  border: 1px solid var(--ui-color-border, #e5e7eb);
  border-left: 4px solid var(--ui-color-border-strong, #cbd5e1);
  text-align: left;
  cursor: pointer;
  transition: box-shadow 0.15s;
}
.freshness-stat:hover {
  box-shadow: 0 1px 6px rgba(15, 23, 42, 0.08);
}
.freshness-stat--static {
  cursor: default;
}
.freshness-stat--static:hover {
  box-shadow: none;
}
.freshness-stat--expired {
  border-left-color: var(--ui-color-danger, #ef4444);
}
.freshness-stat--due {
  border-left-color: var(--ui-color-warning, #f59e0b);
}
.freshness-stat--ok {
  border-left-color: var(--ui-color-success, #22c55e);
}
.freshness-stat__value {
  font-size: 24px;
  font-weight: 600;
  color: var(--ui-color-foreground, #0f172a);
  line-height: 1.2;
}
.freshness-stat__label {
  font-size: 13px;
  color: var(--ui-color-foreground-muted, #64748b);
}
.freshness-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--ui-color-border, #f1f5f9);
}
.freshness-toolbar__tabs {
  min-width: 0;
  flex: 1;
}
.freshness-toolbar__search {
  color: var(--ui-color-foreground, #0f172a);
  background: var(--ui-color-surface, #fff);
  height: 32px;
  width: 220px;
  max-width: 100%;
  padding: 0 10px;
  border: 1px solid var(--ui-color-border, #e2e8f0);
  border-radius: 6px;
  font-size: 13px;
  outline: none;
}
.freshness-toolbar__search:focus {
  border-color: var(--ui-color-border-strong, #94a3b8);
}
.freshness-desc {
  font-size: 12px;
  color: var(--ui-color-foreground-muted, #64748b);
}
.freshness-open {
  display: inline-flex;
  color: var(--ui-color-foreground-muted, #64748b);
}
.freshness-open:hover {
  color: var(--ui-color-foreground, #0f172a);
}
.freshness-status {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 2px;
  min-width: 96px;
}
.freshness-status__due {
  font-size: 12px;
  color: var(--ui-color-foreground-muted, #64748b);
  white-space: nowrap;
}
.freshness-links {
  font-size: 12px;
  color: var(--ui-color-foreground-secondary, #475569);
  background: var(--ui-color-surface-subtle, #f8fafc);
  border: 1px solid var(--ui-color-border, #e2e8f0);
  border-radius: 999px;
  padding: 2px 10px;
  white-space: nowrap;
  cursor: pointer;
}
.freshness-links:hover {
  border-color: var(--ui-color-border-strong, #94a3b8);
}
.freshness-links:disabled {
  cursor: wait;
  opacity: 0.7;
}
.freshness-links--broken {
  color: var(--ui-color-danger, #b91c1c);
  background: var(--ui-color-danger-soft, #fef2f2);
  border-color: color-mix(in oklab, var(--ui-color-danger, #ef4444) 30%, transparent);
}
.freshness-links--warn {
  color: var(--ui-color-warning-strong, #92400e);
  background: var(--ui-color-warning-soft, #fffbeb);
  border-color: color-mix(in oklab, var(--ui-color-warning, #f59e0b) 40%, transparent);
}
.freshness-modal__hint {
  margin: 0 0 10px;
  font-size: 13px;
  color: var(--ui-color-foreground-secondary, #475569);
}
.freshness-modal__date {
  color: var(--ui-color-foreground, #0f172a);
  background: var(--ui-color-surface, #fff);
  height: 36px;
  width: 100%;
  padding: 0 10px;
  border: 1px solid var(--ui-color-border, #e2e8f0);
  border-radius: 6px;
}
</style>
