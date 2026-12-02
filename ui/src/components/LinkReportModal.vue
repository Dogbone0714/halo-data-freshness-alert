<script setup lang="ts">
import { VButton, VEmpty, VLoading, VModal, VSpace, VStatusDot } from "@halo-dev/components";
import { computed, ref } from "vue";
import type { LinkCheckLevel, LinkReport } from "@/types";
import { formatDateTime } from "@/format";

const props = defineProps<{
  title: string;
  report?: LinkReport | null;
  loading: boolean;
  canManage: boolean;
}>();

const emit = defineEmits<{
  (e: "close"): void;
  (e: "recheck"): void;
}>();

const LEVEL_LABEL: Record<LinkCheckLevel, string> = { OK: "正常", WARN: "待人工確認", BROKEN: "失效" };
const LEVEL_STATE: Record<LinkCheckLevel, "success" | "warning" | "error"> = {
  OK: "success",
  WARN: "warning",
  BROKEN: "error",
};
// Halo 2.27 的 VModal：不傳 visible 時於 mount 自動開啟，以 close() 播放關閉動畫後觸發 @close
const modal = ref<{ close: () => void } | null>(null);

const ORDER: Record<LinkCheckLevel, number> = { BROKEN: 0, WARN: 1, OK: 2 };

const sorted = computed(() =>
  [...(props.report?.results ?? [])].sort((a, b) => ORDER[a.level] - ORDER[b.level]),
);
</script>

<template>
  <VModal ref="modal" :width="860" :title="`連結檢查：${title}`" @close="emit('close')">
    <VLoading v-if="loading" />
    <template v-else-if="report">
      <p class="freshness-report__meta">
        檢查時間 {{ formatDateTime(report.checkedAt) }}・共 {{ report.total }} 個連結，
        {{ report.ok }} 正常、{{ report.warn }} 待確認、{{ report.broken }} 失效
        <template v-if="report.skipped">（另有 {{ report.skipped }} 個非官方網域連結未檢查）</template>
      </p>
      <VEmpty v-if="!sorted.length" title="文中沒有需要檢查的連結" />
      <table v-else class="freshness-report__table">
        <thead>
          <tr>
            <th>狀態</th>
            <th>連結</th>
            <th>回應</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="r in sorted" :key="r.url">
            <td class="freshness-report__status">
              <VStatusDot :state="LEVEL_STATE[r.level]" :text="LEVEL_LABEL[r.level]" />
            </td>
            <td class="freshness-report__link">
              <div v-if="r.text" class="freshness-report__text">{{ r.text }}</div>
              <a :href="r.url" target="_blank" rel="noopener noreferrer">{{ r.url }}</a>
              <div v-if="r.finalUrl" class="freshness-report__redirect">→ 轉址至 {{ r.finalUrl }}</div>
            </td>
            <td class="freshness-report__code">
              <span v-if="r.statusCode">HTTP {{ r.statusCode }}</span>
              <span v-if="r.error" class="freshness-report__error">{{ r.error }}</span>
              <span class="freshness-report__ms">{{ r.durationMs }} ms</span>
            </td>
          </tr>
        </tbody>
      </table>
    </template>
    <VEmpty v-else title="尚未檢查過連結" message="按下「重新檢查」開始檢查文中的官方連結。" />

    <template #footer>
      <VSpace>
        <VButton v-if="canManage" type="secondary" :loading="loading" @click="emit('recheck')">
          重新檢查
        </VButton>
        <VButton @click="modal?.close()">關閉</VButton>
      </VSpace>
    </template>
  </VModal>
</template>

<style scoped>
.freshness-report__meta {
  margin: 0 0 12px;
  font-size: 13px;
  color: #64748b;
}
.freshness-report__table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}
.freshness-report__table th {
  text-align: left;
  font-weight: 500;
  color: #64748b;
  padding: 8px;
  border-bottom: 1px solid #e5e7eb;
}
.freshness-report__table td {
  padding: 8px;
  border-bottom: 1px solid #f1f5f9;
  vertical-align: top;
}
.freshness-report__status {
  white-space: nowrap;
}
.freshness-report__link {
  word-break: break-all;
}
.freshness-report__link a {
  color: #2563eb;
}
.freshness-report__text {
  font-weight: 500;
  color: #0f172a;
  margin-bottom: 2px;
}
.freshness-report__redirect {
  color: #64748b;
  font-size: 12px;
  margin-top: 2px;
}
.freshness-report__code {
  white-space: nowrap;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.freshness-report__error {
  color: #b91c1c;
  white-space: normal;
  max-width: 220px;
}
.freshness-report__ms {
  color: #94a3b8;
  font-size: 12px;
}
</style>
