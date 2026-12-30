<script setup lang="ts">
/**
 * 图表卡壳 (标题+说明+图表槽): 壳不经手交互事件 —— sectionClick 由图表族各自 emit,
 * 页面直挂 @section-click 或走 useChartInteract 跳签, 本件只负责卡头版式。
 * flush = 画布型档 (组织架构图等): 卡内不要内距, 内容自己撑满卡片报边。
 */
withDefaults(defineProps<{
  title: string
  note?: string
  flush?: boolean
}>(), { note: '', flush: false })
</script>

<template>
  <div :class="flush ? 'card' : 'card card-pad'">
    <div
      class="mb-3 flex items-baseline gap-1.5 text-[13px] font-bold"
      :class="flush ? 'px-4 pt-4' : ''"
    >
      {{ title }}<small
        v-if="note"
        class="text-[12px] font-normal text-ink-3"
      >{{ note }}</small>
      <span class="flex-1" />
      <slot name="extra" />
    </div>
    <slot />
  </div>
</template>
