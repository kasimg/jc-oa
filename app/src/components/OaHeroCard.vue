<script setup lang="ts">
/** 详情页 hero 卡单源：三套配色方案（色值单源 tokens.css）。
 *  深色底上的状态药丸请用 StatusPill 的 reverse（近实白底深字）、链步骤用 ChainSteps 的 inverse 反白款，
 *  别把浅底配色直接叠进渐变（蓝底蓝字/灰字对比不足，2026-10-27 批次教训）。 */
withDefaults(defineProps<{ scheme?: "primary" | "teal" | "ink" }>(), { scheme: "primary" });
</script>

<template>
  <view class="hero" :class="`hero--${scheme}`">
    <slot />
  </view>
</template>

<style scoped>
.hero {
  border-radius: var(--oa-radius-card);
  background: var(--oa-grad-primary);
  box-shadow: var(--oa-shadow-cta);
  padding: var(--oa-space-card);
  color: var(--oa-color-on-primary);
}

.hero--teal {
  background: var(--oa-grad-teal);
  box-shadow: var(--oa-shadow-teal);
}

.hero--ink {
  background: var(--oa-grad-ink);
  box-shadow: var(--oa-shadow-ink);
}
</style>
