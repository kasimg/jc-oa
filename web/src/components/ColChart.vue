<script setup lang="ts">
// 看板纵向柱状小图（按月/按年）：数值标注在列顶，负值只标数不出柱（原站如此），note='无日报' 时替代数值
// 样式统一 刀3: 卡头标题归 ChartCard (本件不再自带标题); 列悬浮走 v-oa-tip (原生 title 禁绝)
import type { BucketRow } from '@/biz/chart'
import { moneyMax as money } from '@/utils/format'

const props = defineProps<{
  rows: BucketRow[]
  foot?: string
  /** 空态文案（F132 各图独立，SRC VBars empty 同款；缺省恒「区间内没有数据」旧观感） */
  empty?: string
}>()

function maxOf(rows: BucketRow[]): number {
  return Math.max(1, ...rows.map((r) => Math.abs(r.value)))
}
function pct(r: BucketRow): number {
  // 85% 上限给列顶数值标注留位
  return r.value > 0 ? Math.max(2, (r.value / maxOf(props.rows)) * 85) : 2
}
/** 悬浮主文案: 桶名 + 列顶同款值 (无日报 note 优先, 与列顶标注一致) */
function tipOf(r: BucketRow): string {
  return `${r.label}｜${r.note || money(r.value)}`
}
</script>

<template>
  <div>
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
        <div class="relative flex h-full items-end gap-1">
          <div
            v-for="r in rows"
            :key="r.label"
            v-oa-tip="tipOf(r)"
            class="flex h-full min-w-0 flex-1 flex-col items-center"
          >
            <span class="h-4 shrink-0 text-[10.5px] leading-4 text-ink-3">{{ r.note || money(r.value) }}</span>
            <span class="flex-1" />
            <span
              class="w-[62%] rounded-t-[3px] bg-accent"
              :style="{ height: `${pct(r)}%` }"
            />
          </div>
        </div>
      </div>
      <div class="mt-1 flex gap-1">
        <span
          v-for="r in rows"
          :key="r.label"
          class="min-w-0 flex-1 truncate text-center text-[10.5px] text-ink-3"
        >{{ r.label }}</span>
      </div>
    </template>
    <div
      v-if="foot"
      class="mt-1.5 text-[12px] leading-[1.7] text-ink-3"
    >
      {{ foot }}
    </div>
  </div>
</template>
