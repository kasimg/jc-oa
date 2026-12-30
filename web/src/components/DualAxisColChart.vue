<script setup lang="ts">
// 时间维度「完成量 + 合格率」双轴合并图（F11）：柱 = 完成量（左轴），折线+点 = 合格率 %（折点标注）；
// 合格率缺月（note 非空）折线断点不补 0；数值标注跟随柱顶（两行：完成量 + 合格率%），零值柱标注贴底（基准如此）
// 样式统一 刀3: 卡头标题归 ChartCard (本件不再自带标题); 列悬浮走 v-oa-tip
import { computed } from 'vue'
import type { BucketRow } from '@/biz/chart'
import { moneyMax as money } from '@/utils/format'

const props = defineProps<{
  done: BucketRow[]
  rate: BucketRow[]
  /** 空态文案（F132 各图独立，SRC ComboChart empty 同款） */
  empty?: string
}>()

function maxOf(rows: BucketRow[]): number {
  return Math.max(1, ...rows.map((r) => Math.abs(r.value)))
}
function colPct(r: BucketRow): number {
  return r.value > 0 ? Math.max(2, (r.value / maxOf(props.done)) * 85) : 2
}
// 标注块（两行 ~26px）钉在柱顶上方，最高不越出图区（max 0px 下限）
function labelTop(r: BucketRow): string {
  return `max(0px, calc(${100 - colPct(r)}% - 28px))`
}
// 折线点坐标（百分制）：x = 列中心；y = 0% 贴底、100% 对齐柱顶附近
function ptX(i: number): number {
  return ((i + 0.5) / props.done.length) * 100
}
function ptY(rate: number): number {
  return 100 - rate * 0.96
}
const points = computed(() => props.rate.map((r, i) => ({ x: ptX(i), y: r.note === '' ? ptY(r.value) : null })))
/** 悬浮主文案: 桶名 + 完成量 + 合格率 (缺月不出副段, 同折线断点口径) */
function tipOf(i: number, r: BucketRow): string {
  const q = props.rate[i]
  const tail = q && q.note === '' ? `｜合格率 ${q.value}%` : ''
  return `${r.label}｜完成量 ${money(r.value)}${tail}`
}
</script>

<template>
  <div>
    <div
      v-if="!done.length"
      class="py-[18px] text-[13px] text-ink-3"
    >
      {{ empty ?? '区间内没有数据' }}
    </div>
    <template v-else>
      <div class="relative mt-7 h-[180px]">
        <div class="absolute inset-0 flex flex-col justify-between">
          <span class="border-t border-line" />
          <span class="border-t border-line" />
          <span class="border-t border-line" />
          <span class="border-t border-line" />
        </div>
        <div class="relative flex h-full items-end gap-1">
          <div
            v-for="(r, i) in done"
            :key="r.label"
            v-oa-tip="tipOf(i, r)"
            class="relative h-full min-w-0 flex-1"
          >
            <span
              class="absolute w-full text-center"
              :style="{ top: labelTop(r) }"
            >
              <span class="num block text-[10.5px] leading-[13px] text-ink-2">{{ money(r.value) }}</span>
              <span
                v-if="rate[i]?.note === ''"
                class="num block text-[10.5px] leading-[13px] text-warn"
              >{{ rate[i]!.value }}%</span>
            </span>
            <span
              class="absolute bottom-0 left-1/2 w-[62%] -translate-x-1/2 rounded-t-[3px] bg-accent"
              :style="{ height: `${colPct(r)}%` }"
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
            v-show="p.y !== null && points[i + 1]!.y !== null"
            :key="`l${i}`"
            :x1="p.x"
            :y1="p.y ?? 0"
            :x2="points[i + 1]!.x"
            :y2="points[i + 1]!.y ?? 0"
            stroke="var(--color-warn)"
            stroke-width="2"
            vector-effect="non-scaling-stroke"
          />
        </svg>
        <span
          v-for="(p, i) in points"
          v-show="p.y !== null"
          :key="`p${i}`"
          class="absolute h-[7px] w-[7px] -translate-x-1/2 -translate-y-1/2 rounded-full border-2 border-bg bg-warn"
          :style="{ left: `${p.x}%`, top: `${p.y}%` }"
        />
      </div>
      <div class="mt-1 flex gap-1">
        <span
          v-for="r in done"
          :key="r.label"
          class="min-w-0 flex-1 truncate text-center text-[10.5px] text-ink-3"
        >{{ r.label }}</span>
      </div>
      <div class="mt-2 flex items-center gap-5 text-[12px] text-ink-3">
        <span class="flex items-center gap-1.5">
          <span class="h-[8px] w-[8px] rounded-full bg-accent" />
          完成量
        </span>
        <span class="flex items-center gap-1.5">
          <span class="inline-block h-[12px] w-[3px] rounded-full bg-warn" />
          合格率 %（折点标注）
        </span>
      </div>
    </template>
  </div>
</template>
