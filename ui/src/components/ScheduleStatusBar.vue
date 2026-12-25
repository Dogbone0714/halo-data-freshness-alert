<script setup lang="ts">
import { Toast, VButton } from "@halo-dev/components";
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { freshnessApi } from "@/api";
import { formatDateTime } from "@/format";
import type { LinkCheckStatus } from "@/types";

const props = defineProps<{ canManage: boolean }>();
const emit = defineEmits<{ (e: "finished"): void }>();

const status = ref<LinkCheckStatus | null>(null);
let timer: ReturnType<typeof setTimeout> | undefined;

const FREQ: Record<LinkCheckStatus["frequency"], string> = {
  OFF: "關閉",
  DAILY: "每天",
  WEEKLY: "每週一",
  MONTHLY: "每月 1 日",
};

async function load() {
  try {
    const wasRunning = status.value?.running;
    status.value = await freshnessApi.scheduleStatus();
    if (status.value.running) {
      timer = setTimeout(load, 3000);
    } else if (wasRunning) {
      const last = status.value.last;
      if (last?.error) Toast.error(`連結檢查失敗：${last.error}`);
      else if (last?.postsWithBroken) Toast.warning(`檢查完成，${last.postsWithBroken} 篇文章有失效連結`);
      else Toast.success("檢查完成，沒有發現失效連結");
      emit("finished");
    }
  } catch (e) {
    console.error(e);
  }
}

async function runNow() {
  const started = await freshnessApi.runScheduleNow();
  if (!started) Toast.info("已有檢查正在執行");
  if (status.value) status.value.running = true;
  clearTimeout(timer);
  timer = setTimeout(load, 1500);
}

onMounted(load);
onBeforeUnmount(() => clearTimeout(timer));

const summary = computed(() => {
  const last = status.value?.last;
  if (!last?.lastRunAt) return "尚未執行過";
  const when = formatDateTime(last.lastFinishedAt ?? last.lastRunAt, status.value?.zoneId);
  const how = last.trigger === "manual" ? "手動" : "排程";
  if (last.error) return `${when}（${how}）執行失敗：${last.error}`;
  if (last.checkedPosts == null) return `${formatDateTime(last.lastRunAt, status.value?.zoneId)}（${how}）執行中或未完成`;
  const parts = [`${last.checkedPosts} 篇`];
  parts.push(last.postsWithBroken ? `${last.postsWithBroken} 篇有失效連結` : "無失效連結");
  if (last.warnLinks) parts.push(`${last.warnLinks} 個待確認`);
  if (last.notified) parts.push(`已通知 ${last.notified} 篇`);
  return `${when}（${how}）・${parts.join("・")}`;
});
</script>

<template>
  <div v-if="status" class="schedule-bar">
    <div class="schedule-bar__info">
      <span class="schedule-bar__badge" :class="{ 'schedule-bar__badge--off': !status.enabled }">
        自動檢查：{{ status.enabled ? `${FREQ[status.frequency]} ${String(status.hour).padStart(2, "0")}:00` : "關閉" }}
        <template v-if="status.enabled">
          ・{{ status.scope === "ATTENTION" ? "過期與即將到期" : "所有已發布文章" }}
        </template>
      </span>
      <span>上次：{{ summary }}</span>
      <span v-if="status.enabled && status.nextRunAt">下次：{{ formatDateTime(status.nextRunAt, status.zoneId) }}</span>
    </div>
    <VButton v-if="props.canManage" size="sm" :loading="status.running" @click="runNow">
      {{ status.running ? "全站檢查中…" : "立即檢查全站" }}
    </VButton>
  </div>
</template>

<style scoped>
.schedule-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 16px;
  padding: 10px 16px;
  background: var(--ui-color-surface, #fff);
  border: 1px solid var(--ui-color-border, #e5e7eb);
  border-radius: 8px;
  font-size: 13px;
  color: var(--ui-color-foreground-secondary, #475569);
}
.schedule-bar__info {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 16px;
  min-width: 0;
}
.schedule-bar__badge {
  padding: 2px 10px;
  border-radius: 999px;
  background: var(--ui-color-info-soft, #eff6ff);
  color: var(--ui-color-info, #1d4ed8);
  font-weight: 500;
}
.schedule-bar__badge--off {
  background: var(--ui-color-surface-muted, #f1f5f9);
  color: var(--ui-color-foreground-muted, #64748b);
}
</style>
