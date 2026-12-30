<script setup lang="ts">
// 中性信息横幅唯一件 (样式统一 刀5): 单行壳 (左默认槽 + 右 #right 辅文案), 无 #right 不渲染。
// 打断式多行说明条是反模式 —— 要解释走 v-oa-tip, 本件不加多行档/不加功能。
</script>

<template>
  <div class="flex items-center justify-between rounded-[10px] border border-line bg-panel px-4 py-3">
    <div class="flex min-w-0 flex-wrap items-center gap-2">
      <slot />
    </div>
    <span
      v-if="$slots.right"
      class="ml-3 shrink-0 text-[12px] text-ink-3"
    >
      <slot name="right" />
    </span>
  </div>
</template>