<script setup lang="ts">
import { VStatusDot } from "@halo-dev/components";
import type { ListedPost } from "@halo-dev/api-client";
import { computed, unref, type Ref } from "vue";

// Halo 傳入的可能是 Ref<ListedPost>，兩種都支援
const props = defineProps<{ post: ListedPost | Ref<ListedPost> }>();

const annotations = computed(() => unref(props.post)?.post.metadata.annotations ?? {});
const verified = computed(() => annotations.value["freshness-verified-date"]);
const cycle = computed(() => annotations.value["freshness-review-cycle"]);

const expired = computed(() => {
  if (!verified.value || !cycle.value || cycle.value === "0") return false;
  const d = new Date(`${verified.value.slice(0, 10)}T00:00:00`);
  if (Number.isNaN(d.getTime())) return false;
  d.setMonth(d.getMonth() + Number(cycle.value));
  return d.getTime() <= Date.now();
});
</script>

<template>
  <VStatusDot
    v-if="verified"
    :state="expired ? 'error' : 'default'"
    :text="`資料確認 ${verified.slice(0, 10).replace(/-/g, '/')}`"
  />
</template>
