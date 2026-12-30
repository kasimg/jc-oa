<script setup lang="ts">
// 横向条列表（.hbars）— 财务分析成本趋势 / 现金信息共用
// 样式统一 刀3: 原生 title 退位 → v-oa-tip 跟随式悬浮（名称 + 已格式化数值, 纯文本）
import { computed } from 'vue'

const props = defineProps<{
  rows: { label: string, value: number }[]
  fmt: (n: number) => string
}>()

const max = computed(() => Math.max(...props.rows.map((r) => r.value), 1))
</script>

<template>
  <div class="flex flex-col gap-[9px]">
    <div
      v-for="r in rows"
      :key="r.label"
      v-oa-tip="`${r.label}｜${fmt(r.value)}`"
      class="flex items-center gap-3"
    >
      <span class="w-[110px] shrink-0 truncate text-[12.5px] text-ink-2">{{ r.label }}</span>
      <span class="h-[8px] min-w-0 flex-1 overflow-hidden rounded-full bg-panel-2">
        <span
          class="block h-full rounded-full bg-accent"
          :style="{ width: `${Math.max(1, (r.value / max) * 100)}%` }"
        />
      </span>
      <span class="num w-[86px] shrink-0 text-right text-[13px] font-bold">{{ fmt(r.value) }}</span>
    </div>
  </div>
</template>
