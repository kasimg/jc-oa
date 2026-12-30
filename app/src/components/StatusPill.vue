<script setup lang="ts">
import { computed } from "vue";

import type { Tone } from "@/biz/states";

const props = withDefaults(defineProps<{ text: string; tone?: Tone; reverse?: boolean }>(), { tone: "neutral" });
const cls = computed(() => (props.reverse ? `pill pill--reverse pill--${props.tone}` : `pill pill--${props.tone}`));
</script>

<template>
  <view :class="cls">
    <view class="pill__dot" />
    <text class="pill__text">{{ props.text }}</text>
  </view>
</template>

<style scoped>
.pill {
  display: inline-flex;
  align-items: center;
  gap: 10rpx;
  padding: 6rpx 18rpx;
  border-radius: var(--oa-radius-pill);
  flex: none;
}

.pill__dot {
  width: 12rpx;
  height: 12rpx;
  border-radius: 50%;
  background: var(--oa-tint-neutral);
}

.pill__text {
  font-size: 22rpx;
  font-weight: 500;
}

.pill--primary {
  background: var(--oa-tint-primary);
}
.pill--primary .pill__dot {
  background: var(--oa-color-primary);
}
.pill--primary .pill__text {
  color: var(--oa-color-primary-deep);
}

.pill--success {
  background: var(--oa-tint-success);
}
.pill--success .pill__dot {
  background: var(--oa-color-success);
}
.pill--success .pill__text {
  color: var(--oa-color-success-deep);
}

.pill--warning {
  background: var(--oa-tint-warning);
}
.pill--warning .pill__dot {
  background: var(--oa-color-warning);
}
.pill--warning .pill__text {
  color: var(--oa-color-warning-deep);
}

.pill--danger {
  background: var(--oa-tint-danger);
}
.pill--danger .pill__dot {
  background: var(--oa-color-danger);
}
.pill--danger .pill__text {
  color: var(--oa-color-danger-deep);
}

.pill--info {
  background: var(--oa-tint-info);
}
.pill--info .pill__dot {
  background: var(--oa-color-info);
}
.pill--info .pill__text {
  color: var(--oa-color-info-deep);
}

.pill--neutral {
  background: var(--oa-tint-neutral);
}
.pill--neutral .pill__dot {
  background: var(--oa-color-text-disabled);
}
.pill--neutral .pill__text {
  color: var(--oa-color-text-secondary);
}

/* 深色 hero 卡内反白款：近实白药丸 + deep 深字 + 语义点色，六档共用同一底。
   旧口径（同色系半透 tint 底 + 亮字）的 0.24 tint 叠同色渐变看不出边界（2026-10-28 grilling），
   改以明度差立对比：0.92 白底对深渐变拉满明度差，语义由 deep 字（浅底档同款，对白底 ≥5.7:1）与点色承载。 */
.pill--reverse {
  background: rgba(255, 255, 255, 0.92);
}
.pill--reverse .pill__dot {
  background: var(--oa-color-text-disabled);
}
.pill--reverse .pill__text {
  color: var(--oa-color-text-secondary);
}

.pill--reverse.pill--primary .pill__dot {
  background: var(--oa-color-primary);
}
.pill--reverse.pill--primary .pill__text {
  color: var(--oa-color-primary-deep);
}

.pill--reverse.pill--success .pill__dot {
  background: var(--oa-color-success);
}
.pill--reverse.pill--success .pill__text {
  color: var(--oa-color-success-deep);
}

.pill--reverse.pill--warning .pill__dot {
  background: var(--oa-color-warning);
}
.pill--reverse.pill--warning .pill__text {
  color: var(--oa-color-warning-deep);
}

.pill--reverse.pill--danger .pill__dot {
  background: var(--oa-color-danger);
}
.pill--reverse.pill--danger .pill__text {
  color: var(--oa-color-danger-deep);
}

.pill--reverse.pill--info .pill__dot {
  background: var(--oa-color-info);
}
.pill--reverse.pill--info .pill__text {
  color: var(--oa-color-info-deep);
}
</style>
