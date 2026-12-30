<script setup lang="ts">
// 看板折线点图（F11 时间维度「新增项目量/新增客户量」）：点 + 连线 + 每点数值标注（0 也标，原站如此）
// 样式统一 刀3: 卡头标题归 ChartCard (本件不再自带标题); 点悬浮走 v-oa-tip (原生 title 禁绝)
import type { BucketRow } from '@/biz/chart'

const props = defineProps<{
  rows: BucketRow[]
  sub?: string
  /** 空态文案（F132 各图独立，SRC LineChart empty 同款） */
  empty?: string
}>()

function maxOf(rows: BucketRow[]): number {
  return Math.max(1, ...rows.map((r) => r.value))
}
function ptX(i: number): number {
  return ((i + 0.5) / props.rows.length) * 100
}
function ptY(v: number): number {
  return 100 - (v / maxOf(props.rows)) * 88
}
</script>

<template>
  <div>
    <div
      v-if="sub"
      class="text-[12px] text-ink-3"
    >
      {{ sub }}
    </div>
    <div
      v-if="!rows.length"
      class="py-[18px] text-[13px] text-ink-3"
    >
      {{ empty ?? '区间内没有数据' }}
    </div>
    <template v-else>
      <div class="relative mt-2 h-[150px]">
        <div class="absolute inset-0 flex flex-col justify-between">
          <span class="border-t border-line" />
          <span class="border-t border-line" />
          <span class="border-t border-line" />
          <span class="border-t border-line" />
        </div>
        <svg
          class="pointer-events-none absolute inset-0 h-full w-full"
          viewBox="0 0 100 100"
          preserveAspectRatio="none"
        >
          <polyline
            :points="rows.map((r, i) => `${ptX(i)},${ptY(r.value)}`).join(' ')"
            fill="none"
            stroke="var(--color-accent)"
            stroke-width="1.5"
            vector-effect="non-scaling-stroke"
          />
        </svg>
        <template
          v-for="(r, i) in rows"
          :key="r.label"
        >
          <span
            v-oa-tip="`${r.label}｜${r.value}`"
            class="absolute h-[7px] w-[7px] -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-bg bg-accent"
            :style="{ left: `${ptX(i)}%`, top: `${ptY(r.value)}%` }"
          />
          <span
            class="num absolute -translate-x-1/2 text-[10.5px] leading-none text-ink-3"
            :style="{ left: `${ptX(i)}%`, top: `calc(${ptY(r.value)}% - 15px)` }"
          >{{ r.value }}</span>
        </template>
      </div>
      <div class="mt-1 flex gap-1">
        <span
          v-for="r in rows"
          :key="r.label"
          class="min-w-0 flex-1 truncate text-center text-[10.5px] text-ink-3"
        >{{ r.label }}</span>
      </div>
    </template>
  </div>
</template>
