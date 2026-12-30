<script setup lang="ts">
import { computed } from "vue";

import { moneyText } from "@/biz/format";

const props = withDefaults(defineProps<{ value: number | string | null | undefined; size?: "md" | "lg" }>(), {
  size: "md",
});
const cls = computed(() => `amount amount--${props.size}`);
const text = computed(() => moneyText(props.value));
</script>

<template>
  <text :class="cls">{{ text }}</text>
</template>

<style scoped>
/* 金额唯一展示口径：tabular 数字，¥ 前缀与千分位在 biz/format。 */
.amount {
  font-size: 34rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  font-variant-numeric: tabular-nums;
}

.amount--lg {
  font-size: 44rpx;
}
</style>
