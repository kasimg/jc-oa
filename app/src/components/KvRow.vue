<script setup lang="ts">
import { computed } from "vue";

import { displayOrDash } from "@/biz/format";

const props = defineProps<{ label: string; value: string | number | null | undefined }>();
const text = computed(() => displayOrDash(props.value));
</script>

<template>
  <view class="kv">
    <text class="kv__label">{{ props.label }}</text>
    <text class="kv__value">{{ text }}</text>
  </view>
</template>

<style scoped>
.kv {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 24rpx;
  padding: 16rpx 0;
}

.kv__label {
  font-size: 26rpx;
  color: var(--oa-color-text-disabled);
  flex: none;
}

.kv__value {
  font-size: 26rpx;
  color: var(--oa-color-text);
  text-align: right;
  word-break: break-all;
}
</style>
