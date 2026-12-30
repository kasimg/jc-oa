<script setup lang="ts">
// 看板「各状态项目量」环形图：中心项目总量 + 右侧图例（色点+名+数），/board 业务区卡 1 与时间维度区尾部共用（F11）
// 样式统一 刀3: 扇区与图例都挂 v-oa-tip 跟随式悬浮（名称 + 件数 + 占比, 纯文本）
import { computed } from 'vue'
import type { BarRow } from '@/biz/chart'

const props = defineProps<{
  rows: BarRow[]
  /** 空态文案（F132 各图独立：业务区「暂无数据」/ 时间区「区间内没有项目」） */
  empty?: string
  /** 中心总量下的单位词（默认「个项目」= /board 项目口径；资产看板传「件资产」，AB7） */
  unit?: string
}>()

// 首态灰、次态蓝照原站基准（试标中灰 / 执行中蓝），其余轮转
const COLORS = ['var(--color-ink-3)', 'var(--color-accent)', 'var(--color-up)', 'var(--color-warn)', 'var(--color-info)', 'var(--color-down)', 'var(--color-chart-line)']

const total = computed(() => props.rows.reduce((s, r) => s + r.value, 0))
const arcs = computed(() => {
  const t = total.value || 1
  let before = 0
  return props.rows.map((r, i) => {
    const p = (r.value / t) * 100
    const arc = { ...r, pct: p, before, color: COLORS[i % COLORS.length] ?? COLORS[0] ?? 'var(--color-ink-3)' }
    before += p
    return arc
  })
})
/** 悬浮主文案: 扇区与图例同文案 (名称 + 数量 + 占比) */
function tipOf(a: { label: string, value: number, pct: number }): string {
  return `${a.label}｜${a.value} ${props.unit ?? '个项目'} · ${Math.round(a.pct)}%`
}
</script>

<template>
  <div class="flex items-center gap-6">
    <div class="relative h-[136px] w-[136px] shrink-0">
      <svg
        viewBox="0 0 42 42"
        class="h-full w-full -rotate-90"
      >
        <circle
          cx="21"
          cy="21"
          r="15.915"
          fill="none"
          stroke="var(--color-panel-2)"
          stroke-width="7"
        />
        <circle
          v-for="a in arcs"
          :key="a.label"
          v-oa-tip="tipOf(a)"
          cx="21"
          cy="21"
          r="15.915"
          fill="none"
          :stroke="a.color"
          stroke-width="7"
          :stroke-dasharray="`${a.pct} ${100 - a.pct}`"
          :stroke-dashoffset="-a.before"
        />
      </svg>
      <div class="absolute inset-0 flex flex-col items-center justify-center">
        <span class="num text-[22px] font-bold leading-none">{{ total }}</span>
        <span class="mt-1 text-[11px] text-ink-3">{{ props.unit ?? '个项目' }}</span>
      </div>
    </div>
    <div class="min-w-0 flex-1">
      <div
        v-for="a in arcs"
        :key="a.label"
        v-oa-tip="tipOf(a)"
        class="flex items-center gap-2 border-b border-line py-2 text-[13px] last:border-0"
      >
        <span
          class="h-[8px] w-[8px] shrink-0 rounded-full"
          :style="{ background: a.color }"
        />
        <span class="min-w-0 flex-1 truncate text-ink-2">{{ a.label }}</span>
        <span class="num font-bold">{{ a.value }}</span>
      </div>
      <div
        v-if="!arcs.length"
        class="py-2 text-[12.5px] text-ink-3"
      >
        {{ props.empty ?? '区间内没有项目' }}
      </div>
    </div>
  </div>
</template>
