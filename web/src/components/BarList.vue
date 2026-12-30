<script setup lang="ts">
// 看板横向条形列表：名称(截断) + 轨道条 + 数值；clickable 时行可点（F12 客户行下钻，原站客户行点击弹全量项目列表）
// 样式统一 刀3: 原生 title 退位 → v-oa-tip 跟随式悬浮（完整名称 + 数值, 纯文本）。
// sectionClick 未加: 本图元素的点击语义 = 既有 rowClick 下钻弹窗, 看板页无列表签可跳 (加即无人消费的空事件)
import type { BarRow } from '@/biz/chart'
import { moneyMax as money } from '@/utils/format'

defineProps<{
  rows: BarRow[]
  tone?: 'blue' | 'red'
  clickable?: boolean
  /** 空态文案（F132 各图独立：SRC 每张图自带 empty 串，不再恒「区间内没有数据」） */
  empty?: string
}>()

const emit = defineEmits<{ rowClick: [label: string] }>()

function maxOf(rows: BarRow[]): number {
  return Math.max(1, ...rows.map((r) => Math.abs(r.value)))
}
/** 悬浮主文案: 截断名称的完整值 + 数值 (原生 title 退位) */
function tipOf(r: BarRow): string {
  return `${r.label}｜${money(r.value)}`
}
</script>

<template>
  <div>
    <div
      v-for="r in rows"
      :key="r.label"
      v-oa-tip="clickable ? `${tipOf(r)} ↗ 查看` : tipOf(r)"
      class="flex items-center gap-3 py-[5px]"
      :class="clickable ? 'cursor-pointer' : ''"
      @click="clickable && emit('rowClick', r.label)"
    >
      <span
        class="w-[130px] shrink-0 truncate text-[12.5px] text-ink-2"
        :class="clickable ? 'hover:text-accent' : ''"
      >{{ r.label }}</span>
      <span class="h-[7px] min-w-0 flex-1 overflow-hidden rounded-full bg-panel-2">
        <span
          class="block h-full rounded-full"
          :class="tone === 'red' ? 'bg-down' : 'bg-accent'"
          :style="{ width: `${Math.max(2, Math.abs(r.value) / maxOf(rows) * 100)}%` }"
        />
      </span>
      <span class="num w-[70px] shrink-0 text-[12.5px] font-bold">{{ money(r.value) }}</span>
    </div>
    <div
      v-if="!rows.length"
      class="py-3 text-[12.5px] text-ink-3"
    >
      {{ empty ?? '区间内没有数据' }}
    </div>
  </div>
</template>
