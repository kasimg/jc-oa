<script setup lang="ts">
// 双向条形图（F13 利润汇总右图）：条长与金额成正比，正值向右（蓝）、负值向左延伸（红）；右侧数值 + 利润率副行
// 样式统一 刀3: 原生 title 退位 → v-oa-tip 跟随式悬浮（名称 + 利润 + 利润率, 纯文本）
import type { FinProfitRow } from '@/biz/chart'
import { moneyMax as money } from '@/utils/format'

const props = defineProps<{ rows: FinProfitRow[] }>()

function maxAbs(): number {
  return Math.max(1, ...props.rows.map((r) => Math.abs(r.profit ?? 0)))
}
/** 悬浮主文案: 本行完整口径 (名称截断的完整值 + 利润 + 利润率) */
function tipOf(r: FinProfitRow): string {
  const rate = r.rate === '' ? '' : `｜利润率 ${r.rate}%`
  return `${r.name}｜利润 ${r.profit === null ? '—' : money(r.profit)}${rate}`
}
</script>

<template>
  <div>
    <div
      v-for="r in rows"
      :key="r.id"
      v-oa-tip="tipOf(r)"
      class="flex items-center gap-3 py-[5px]"
    >
      <span class="w-[130px] shrink-0 truncate text-[12.5px] text-ink-2">{{ r.name }}</span>
      <span class="relative h-[7px] min-w-0 flex-1 rounded-full bg-panel-2">
        <span
          v-if="r.profit !== null && r.profit !== 0"
          class="absolute top-0 h-full rounded-full"
          :class="r.profit > 0 ? 'left-1/2 bg-accent' : 'right-1/2 bg-down'"
          :style="{ width: `${Math.max(1, Math.abs(r.profit) / maxAbs() * 50)}%` }"
        />
      </span>
      <span class="w-[76px] shrink-0 text-right">
        <span class="num block text-[12.5px] font-bold leading-[1.4]">{{ r.profit === null ? '—' : money(r.profit) }}</span>
        <span class="num block text-[11px] leading-[1.4] text-ink-3">{{ r.rate === '' ? '—' : `${r.rate}%` }}</span>
      </span>
    </div>
    <div
      v-if="!rows.length"
      class="py-3 text-[12.5px] text-ink-3"
    >
      区间内没有数据
    </div>
  </div>
</template>
