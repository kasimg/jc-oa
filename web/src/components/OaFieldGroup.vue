<script setup lang="ts">
// 字段分组唯一档 (2026-11-18 样式统一刀5): fieldset 壳 + legend + 双列 grid 组件定死;
// 消费方禁写 gap-*, 整行字段/卡片/按钮行外包 col-span-2。
defineProps<{ legend: string }>()
</script>

<template>
  <fieldset class="rounded-[10px] border border-line px-5 pb-5 pt-0.5">
    <legend class="px-1.5 text-[12.5px] text-ink-3">
      {{ legend }}
    </legend>
    <div class="grid grid-cols-2 gap-x-5 gap-y-4">
      <slot />
    </div>
  </fieldset>
</template>