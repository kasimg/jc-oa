<script setup lang="ts">
// 工具行 = 纯动作行 (全站唯一形态, 形态三退役 2026-11-16): 动作只走 #actions 右对齐。
//   两个摆法: 无签页 = 标题正下 (横幅之下); 有签页 = 签内容第一行。
//   筛选归 ListPane 筛选卡, 计数归 TablePager, 说明归 Banner / v-oa-tip。
//   默认槽仅存量兼容 (存量基线只减不增, 新代码禁放任何内容)。
//   tight = 紧跟 PageTabs 的收窄档; flush = 卡内档 (筛选卡里的工具行不要页面级外距, 否则卡底多撑 16px)。
withDefaults(defineProps<{
  tight?: boolean
  flush?: boolean
}>(), { tight: false, flush: false })
</script>

<template>
  <div
    class="flex flex-wrap items-center gap-2"
    :class="flush ? '' : tight ? 'mb-3' : 'mb-4'"
  >
    <slot />
    <div
      v-if="$slots.actions"
      class="ml-auto flex flex-wrap items-center gap-2"
    >
      <slot name="actions" />
    </div>
  </div>
</template>
