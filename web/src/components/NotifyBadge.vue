<script setup lang="ts">
// 提醒标记 — 全站红点/数字气泡的唯一写法 (2026-11-09 收编手写, tests/notify-badge.test.ts 守卫):
// 不传 count = 红点; 传 count = 数字气泡; 默认槽换气泡文字 (如「变更 3」)。
// 定位/外边距由调用方 class 带入 (单根节点 attrs 透传)。
defineProps<{ count?: number }>()
</script>

<template>
  <span
    v-if="count !== undefined || $slots.default"
    class="inline-grid h-[15px] min-w-[15px] place-items-center rounded-full bg-down px-[4px] text-[10.5px] font-semibold leading-none text-white"
  ><slot>{{ count }}</slot></span>
  <span
    v-else
    class="inline-block h-[7px] w-[7px] shrink-0 rounded-full bg-down"
  />
</template>
