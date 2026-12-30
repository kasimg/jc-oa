<script setup lang="ts">
// 看板双轴条形行（F11）：条长 = 主轴数值（蓝），橙竖线 = 次轴百分率（0~100% 定位，超 100 封顶），
// 率空缺（''，如无日报合格率）不画竖线也不显示 % 副行——「不补 0」照原站
// clickable 时行可点（F12 PM 行下钻，副题「点某一行看该项目经理的项目列表」）
// 样式统一 刀3: 原生 title 退位 → v-oa-tip 跟随式悬浮（名称 + 主轴值 + 次轴率, 纯文本）。
// sectionClick 未加: 本图元素的点击语义 = 既有 rowClick 下钻弹窗, 看板页无列表签可跳 (加即无人消费的空事件)
import { moneyMax as money } from '@/utils/format'

export interface DualRow { label: string, value: number, rate: number | '', key?: string }

const props = defineProps<{ rows: DualRow[], rateLabel: string, clickable?: boolean, /** 空态文案（F132 各图独立，SRC Board.vue:392/:416） */ empty?: string }>()

const emit = defineEmits<{ rowClick: [label: string] }>()

function maxOf(rows: DualRow[]): number {
  return Math.max(1, ...rows.map((r) => r.value))
}
function barW(r: DualRow, rows: DualRow[]): string {
  if (r.value <= 0) return '0%'
  return `${Math.max(2, (r.value / maxOf(rows)) * 100)}%`
}
function lineLeft(r: DualRow): string {
  return `${Math.min(100, Math.max(0, Number(r.rate)))}%`
}
/** 悬浮主文案: 名称 + 主轴值 + 次轴率 (率空缺不出副段, 同「不补 0」) */
function tipOf(r: DualRow): string {
  const rate = r.rate === '' ? '' : `｜${props.rateLabel} ${r.rate}%`
  return `${r.label}｜${money(r.value)}${rate}`
}
</script>

<template>
  <div>
    <div
      v-for="r in rows"
      :key="r.label"
      v-oa-tip="clickable ? `${tipOf(r)} ↗ 查看` : tipOf(r)"
      class="flex items-center gap-3 py-[7px]"
      :class="clickable ? 'cursor-pointer' : ''"
      @click="clickable && emit('rowClick', r.key ?? r.label)"
    >
      <span
        class="w-[130px] shrink-0 truncate text-[12.5px] text-ink-2"
        :class="clickable ? 'hover:text-accent' : ''"
      >{{ r.label }}</span>
      <span class="relative h-[7px] min-w-0 flex-1 rounded-full bg-panel-2">
        <span
          class="absolute inset-y-0 left-0 rounded-full bg-accent"
          :style="{ width: barW(r, rows) }"
        />
        <span
          v-if="r.rate !== ''"
          class="absolute top-[-4px] h-[15px] w-[3px] -translate-x-1/2 rounded-full bg-warn"
          :style="{ left: lineLeft(r) }"
        />
      </span>
      <span class="w-[56px] shrink-0 text-right leading-[1.25]">
        <span class="num block text-[12.5px] font-bold">{{ money(r.value) }}</span>
        <span
          v-if="r.rate !== ''"
          class="num block text-[10.5px] text-ink-3"
        >{{ r.rate }}%</span>
      </span>
    </div>
    <div
      v-if="!rows.length"
      class="py-3 text-[12.5px] text-ink-3"
    >
      {{ empty ?? '区间内没有数据' }}
    </div>
    <div class="mt-2 flex items-center gap-5 text-[12px] text-ink-3">
      <span class="flex items-center gap-1.5">
        <span class="h-[8px] w-[8px] rounded-full bg-accent" />
        完成量
      </span>
      <span
        v-if="rateLabel"
        class="flex items-center gap-1.5"
      >
        <span class="inline-block h-[12px] w-[3px] rounded-full bg-warn" />
        {{ rateLabel }}
      </span>
    </div>
  </div>
</template>
