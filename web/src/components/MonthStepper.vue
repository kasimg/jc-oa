<script setup lang="ts">
// 月份步进器（‹ YYYY-MM [本月] ›）— 供考勤排班、矩阵与核对等按月视图复用
import { ChevronLeft, ChevronRight } from 'lucide-vue-next'
import { todayText } from '@/utils/format'

const props = withDefaults(defineProps<{
  /** 是否显示「本月」快捷重置按钮 */
  showToday?: boolean
}>(), { showToday: true })

const model = defineModel<string>({ required: true })
const currentMonth = todayText().slice(0, 7)

function stepMonth(ym: string, delta: number): string {
  const [yStr, mStr] = ym.split('-')
  const y = Number(yStr)
  const m = Number(mStr)
  if (!Number.isFinite(y) || !Number.isFinite(m)) return currentMonth
  const d = new Date(y, m - 1 + delta, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}
</script>

<template>
  <div class="inline-flex h-[34px] items-center overflow-hidden rounded-[9px] border border-line-2 bg-bg">
    <button
      type="button"
      class="grid h-full w-8 place-items-center text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
      aria-label="上一月"
      @click="model = stepMonth(model, -1)"
    >
      <ChevronLeft class="h-4 w-4" />
    </button>
    <span class="flex h-full items-center border-x border-line px-2.5 font-mono text-[13px] font-bold text-ink tabular-nums">
      {{ model }}
    </span>
    <button
      v-if="props.showToday"
      type="button"
      class="h-full border-r border-line px-2.5 text-[12px] font-semibold text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
      @click="model = currentMonth"
    >
      本月
    </button>
    <button
      type="button"
      class="grid h-full w-8 place-items-center text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
      aria-label="下一月"
      @click="model = stepMonth(model, 1)"
    >
      <ChevronRight class="h-4 w-4" />
    </button>
  </div>
</template>
