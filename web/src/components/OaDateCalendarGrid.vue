<script setup lang="ts">
// 共享月历网格组件 (ADR 0028 工单 02): 供 OaDateField / OaRangeField 复用。
// 仅用 @theme 语义色令牌，支持单选高亮、区间起止与悬浮预览范围染色、最小/最大日期边界。
import { computed } from 'vue'
import { ChevronLeft, ChevronRight } from 'lucide-vue-next'
import { WEEKDAYS, monthGrid, normalizeRange } from '@/utils/dateCalendar'

const props = withDefaults(defineProps<{
  year: number
  month: number
  selected?: string
  rangeStart?: string
  rangeEnd?: string
  hoverDate?: string
  min?: string
  max?: string
  hidePrev?: boolean
  hideNext?: boolean
}>(), {
  selected: '',
  rangeStart: '',
  rangeEnd: '',
  hoverDate: '',
  min: '',
  max: '',
  hidePrev: false,
  hideNext: false,
})

const emit = defineEmits<{
  select: [ymd: string]
  hover: [ymd: string]
  prev: []
  next: []
}>()

const cells = computed(() => monthGrid(props.year, props.month))

const activeRange = computed(() => {
  if (!props.rangeStart) return { start: '', end: '' }
  const second = props.rangeEnd || props.hoverDate
  if (!second) return { start: props.rangeStart, end: '' }
  return normalizeRange(props.rangeStart, second)
})

function isDisabled(ymd: string): boolean {
  if (props.min && ymd < props.min) return true
  if (props.max && ymd > props.max) return true
  return false
}

function isRangeEdge(ymd: string): boolean {
  const { start, end } = activeRange.value
  return (!!start && ymd === start) || (!!end && ymd === end)
}

function isInRange(ymd: string): boolean {
  const { start, end } = activeRange.value
  return !!start && !!end && ymd > start && ymd < end
}
</script>

<template>
  <div class="w-[228px] select-none">
    <div class="mb-1.5 flex items-center justify-between px-0.5">
      <button
        v-if="!hidePrev"
        type="button"
        class="inline-flex h-6 w-6 items-center justify-center rounded-[5px] text-ink-3 hover:bg-panel-2 hover:text-ink"
        aria-label="上个月"
        @click="emit('prev')"
      >
        <ChevronLeft class="h-3.5 w-3.5" />
      </button>
      <span
        v-else
        class="h-6 w-6"
      />
      <span class="text-[12.5px] font-semibold text-ink tabular-nums">
        {{ year }}年 {{ month }}月
      </span>
      <button
        v-if="!hideNext"
        type="button"
        class="inline-flex h-6 w-6 items-center justify-center rounded-[5px] text-ink-3 hover:bg-panel-2 hover:text-ink"
        aria-label="下个月"
        @click="emit('next')"
      >
        <ChevronRight class="h-3.5 w-3.5" />
      </button>
      <span
        v-else
        class="h-6 w-6"
      />
    </div>

    <div class="mb-1 grid grid-cols-7 text-center text-[11px] font-medium text-ink-3">
      <span
        v-for="w in WEEKDAYS"
        :key="w"
        class="leading-5"
      >{{ w }}</span>
    </div>

    <div class="grid grid-cols-7 gap-y-0.5 text-center text-[12px]">
      <button
        v-for="c in cells"
        :key="c.ymd"
        type="button"
        :data-date="c.ymd"
        :disabled="isDisabled(c.ymd)"
        class="h-7 w-full rounded-[5px] tabular-nums transition-colors"
        :class="[
          isDisabled(c.ymd)
            ? 'cursor-not-allowed text-ink-4 opacity-40'
            : (c.ymd === selected || isRangeEdge(c.ymd))
              ? 'bg-accent font-semibold text-white'
              : isInRange(c.ymd)
                ? 'rounded-none bg-accent-soft text-accent'
                : c.inMonth
                  ? 'text-ink hover:bg-panel-2'
                  : 'text-ink-4 hover:bg-panel-2',
          c.isToday && c.ymd !== selected && !isRangeEdge(c.ymd) ? 'font-semibold ring-1 ring-inset ring-accent/40' : '',
        ]"
        @mouseenter="emit('hover', c.ymd)"
        @click="emit('select', c.ymd)"
      >
        {{ c.day }}
      </button>
    </div>
  </div>
</template>
