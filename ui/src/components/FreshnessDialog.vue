<script setup lang="ts">
import { IconClose } from "@halo-dev/components";
import { onBeforeUnmount, onMounted, ref } from "vue";

/**
 * 輕量對話框。
 *
 * 不使用 Halo 的 VModal：它內建的 OverlayScrollbars 會在開啟後延遲初始化，
 * 內容在初始化期間由「載入中」換成報告時，部分瀏覽器會卡住且內容空白。
 * 這裡只用原生 CSS 捲動，行為單純可預期。
 */
withDefaults(defineProps<{ title: string; width?: number }>(), { width: 500 });
const emit = defineEmits<{ (e: "close"): void }>();

const panel = ref<HTMLElement | null>(null);

function onKeydown(e: KeyboardEvent) {
  if (e.key === "Escape") emit("close");
}

onMounted(() => {
  window.addEventListener("keydown", onKeydown);
  panel.value?.focus();
});
onBeforeUnmount(() => window.removeEventListener("keydown", onKeydown));
</script>

<template>
  <Teleport to="body">
    <div class="fd-overlay" @mousedown.self="emit('close')">
      <div
        ref="panel"
        class="fd-panel"
        role="dialog"
        aria-modal="true"
        :aria-label="title"
        tabindex="-1"
        :style="{ maxWidth: `${width}px` }"
      >
        <div class="fd-header">
          <div class="fd-title">{{ title }}</div>
          <button type="button" class="fd-close" aria-label="關閉" @click="emit('close')">
            <IconClose />
          </button>
        </div>
        <div class="fd-body">
          <slot />
        </div>
        <div v-if="$slots.footer" class="fd-footer">
          <slot name="footer" />
        </div>
      </div>
    </div>
  </Teleport>
</template>

<style scoped>
.fd-overlay {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 16px;
  background: var(--ui-color-overlay, rgba(15, 23, 42, 0.45));
}
.fd-panel {
  display: flex;
  flex-direction: column;
  width: 100%;
  max-height: calc(100vh - 32px);
  background: var(--ui-color-surface-elevated, #fff);
  border-radius: 8px;
  box-shadow: 0 20px 40px rgba(15, 23, 42, 0.2);
  outline: none;
  overflow: hidden;
}
.fd-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--ui-color-border, #f1f5f9);
}
.fd-title {
  min-width: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--ui-color-foreground, #0f172a);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.fd-close {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  color: var(--ui-color-foreground-muted, #64748b);
  cursor: pointer;
  background: transparent;
  border: 0;
}
.fd-close:hover {
  background: var(--ui-color-surface-muted, #f1f5f9);
  color: var(--ui-color-foreground, #0f172a);
}
.fd-body {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
  padding: 16px;
}
.fd-footer {
  flex: none;
  padding: 12px 16px;
  border-top: 1px solid var(--ui-color-border, #f1f5f9);
}
</style>
