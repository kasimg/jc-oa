<script setup lang="ts">
// 表头单入口触发器 (ADR 0018 / 工单 05): 可筛选列常驻线性漏斗，已筛选列实心漏斗 + 蓝字 + 浅底 + 底线
import { computed } from 'vue'
import { ArrowDown, ArrowUp, Filter } from 'lucide-vue-next'

const props = withDefaults(defineProps<{
  colKey: string
  label: string
  alignRight?: boolean
  sortDir?: 'asc' | 'desc' | ''
  filtered?: boolean
  conflict?: boolean
  open?: boolean
}>(), {
  alignRight: false,
  sortDir: '',
  filtered: false,
  conflict: false,
  open: false,
})

const sorted = computed(() => props.sortDir === 'asc' || props.sortDir === 'desc')
const filterState = computed<'idle' | 'sort' | 'filter' | 'both'>(() => {
  if (sorted.value && props.filtered) return 'both'
  if (sorted.value) return 'sort'
  if (props.filtered) return 'filter'
  return 'idle'
})
</script>

<template>
  <button
    type="button"
    class="inline-flex w-full items-center gap-1 rounded-[5px] px-1.5 py-0.5 text-left transition-colors hover:text-ink"
    :class="[
      alignRight ? 'justify-end' : 'justify-between',
      conflict
        ? 'border-b-2 border-warn bg-warn-soft text-warn'
        : filtered
          ? 'border-b-2 border-accent bg-accent-soft text-accent'
          : open || sorted
            ? 'text-accent'
            : '',
    ]"
    :data-col-key="colKey"
    :data-filter-state="filterState"
    :aria-expanded="open"
    aria-haspopup="dialog"
  >
    <span class="truncate">{{ label }}</span>
    <span
      class="inline-flex shrink-0 items-center gap-0.5"
      aria-hidden="true"
    >
      <ArrowUp
        v-if="sortDir === 'asc'"
        class="h-3 w-3"
      />
      <ArrowDown
        v-else-if="sortDir === 'desc'"
        class="h-3 w-3"
      />
      <Filter
        data-test="header-funnel-icon"
        :data-funnel-state="filtered ? 'active' : 'idle'"
        class="h-3 w-3"
        :class="filtered ? 'fill-current' : 'text-ink-3/70'"
      />
    </span>
  </button>
</template>
