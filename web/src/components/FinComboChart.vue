<script setup lang="ts">
// 时间维度「收入 / 支出 / 当期利润」组合图（F14）：收入柱(蓝) + 支出柱(灰) 并排、当期利润折线(橙)走同一金额轴；
// 列标注 = 当期利润值跟随折线点（负值贴底同 0，原站如此）
// 样式统一 刀3: 卡头标题归 ChartCard (本件不再自带标题); 列悬浮走 v-oa-tip (原生 title 禁绝)
import { computed } from 'vue'
import type { BucketRow } from '@/biz/chart'
import { moneyMax as money } from '@/utils/format'

const props = defineProps<{
  income: BucketRow[]
  expense: BucketRow[]
  profit: BucketRow[]
  basis: string
}>()

const max = computed(() => Math.max(
  1,
  ...props.income.map((r) => Math.abs(r.value)),
  ...props.expense.map((r) => Math.abs(r.value)),
))
function colPct(v: number): number {
  return v > 0 ? Math.max(2, (v / max.value) * 85) : 2
}
// 折线点（百分制，从顶部算）：负值贴底；最高 4% 留出点径
function lineY(v: number): number {
  return v > 0 ? Math.max(4, 100 - (v / max.value) * 96) : 100
}
function ptX(i: number): number {
  return ((i + 0.5) / props.income.length) * 100
}
// 标注（利润值）钉在折线点上方，最低 0px 不越出图区
function labelTop(v: number): string {
  return `max(0px, calc(${lineY(v)}% - 22px))`
}
function tip(i: number): string {
  const inc = props.income[i]
  const exp = props.expense[i]
  const prof = props.profit[i]
  if (!inc || !exp || !prof) return ''
  return `${inc.label}｜收入 ${money(inc.value)}｜支出 ${money(exp.value)}｜当期利润 ${money(prof.value)}`
}
const points = computed(() => props.profit.map((r, i) => ({ x: ptX(i), y: lineY(r.value) })))
</script>

<template>
  <div>
    <div class="relative mt-4 h-[150px]">
      <div class="absolute inset-0 flex flex-col justify-between">
        <span class="border-t border-line" />
        <span class="border-t border-line" />
        <span class="border-t border-line" />
        <span class="border-t border-line" />
      </div>
      <div class="relative flex h-full items-end gap-1">
        <div
          v-for="(r, i) in income"
          :key="r.label"
          v-oa-tip="tip(i)"
          class="relative h-full min-w-0 flex-1"
        >
          <span
            class="absolute z-[var(--z-sticky)] w-full text-center"
            :style="{ top: labelTop(profit[i]!.value) }"
          ><span class="num rounded bg-bg/90 px-[3px] text-[10.5px] leading-[13px] text-ink-2">{{ money(profit[i]!.value) }}</span></span>
          <!-- 收入柱(左) + 支出柱(右) 并排 -->
          <span
            class="absolute bottom-0 left-[16%] w-[30%] rounded-t-[3px] bg-accent"
            :style="{ height: `${colPct(r.value)}%` }"
          />
          <span
            class="absolute bottom-0 right-[16%] w-[30%] rounded-t-[3px] bg-ink-3/35"
            :style="{ height: `${colPct(expense[i]!.value)}%` }"
          />
        </div>
      </div>
      <svg
        class="pointer-events-none absolute inset-0 h-full w-full"
        viewBox="0 0 100 100"
        preserveAspectRatio="none"
      >
        <line
          v-for="(p, i) in points.slice(0, -1)"
          :key="`l${i}`"
          :x1="p.x"
          :y1="p.y"
          :x2="points[i + 1]!.x"
          :y2="points[i + 1]!.y"
          stroke="var(--color-warn)"
          stroke-width="2"
          vector-effect="non-scaling-stroke"
        />
      </svg>
      <span
        v-for="(p, i) in points"
        :key="`p${i}`"
        class="absolute h-[7px] w-[7px] -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-bg bg-warn"
        :style="{ left: `${p.x}%`, top: `${p.y}%` }"
      />
    </div>
    <div class="mt-1 flex gap-1">
      <span
        v-for="r in income"
        :key="r.label"
        class="min-w-0 flex-1 truncate text-center text-[10.5px] text-ink-3"
      >{{ r.label }}</span>
    </div>
    <div class="mt-2 flex flex-wrap items-center gap-x-5 gap-y-1 text-[12px] text-ink-3">
      <span class="flex items-center gap-1.5">
        <span class="h-[8px] w-[8px] rounded-full bg-accent" />
        收入（柱 · 左轴金额）
      </span>
      <span class="flex items-center gap-1.5">
        <span class="h-[8px] w-[8px] rounded-full bg-ink-3/35" />
        支出（柱 · 左轴金额）
      </span>
      <span class="flex items-center gap-1.5">
        <span class="inline-block h-[3px] w-[14px] rounded-full bg-warn" />
        当期利润（折线 · 同一金额轴）
      </span>
      <span>当前口径：{{ basis }}</span>
    </div>
  </div>
</template>
