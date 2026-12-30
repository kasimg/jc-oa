<script setup lang="ts">
// 表头单入口触发器 (ADR 0018): 常驻微灰下三角，激活态四象限区分未激活/仅排序/仅筛选/排序+筛选
import { computed } from 'vue'
import { ArrowDown, ArrowUp, ChevronDown, Filter } from 'lucide-vue-next'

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
    class="inline-flex w-full items-center gap-1 rounded-[5px] py-0.5 text-left transition-colors hover:text-ink"
    :class="[
      alignRight ? 'justify-end' : 'justify-between',
      open ? 'text-accent' : '',
      conflict ? 'text-warn' : (filterState !== 'idle' ? 'text-accent' : ''),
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
      <template v-if="filterState === 'both'">
        <ArrowUp
          v-if="sortDir === 'asc'"
          class="h-3 w-3"
        />
        <ArrowDown
          v-else
          class="h-3 w-3"
        />
        <Filter class="h-3 w-3 fill-current" />
      </template>
      <template v-else-if="filterState === 'sort'">
        <ArrowUp
          v-if="sortDir === 'asc'"
          class="h-3.5 w-3.5"
        />
        <ArrowDown
          v-else
          class="h-3.5 w-3.5"
        />
      </template>
      <Filter
        v-else-if="filterState === 'filter'"
        class="h-3.5 w-3.5 fill-current"
      />
      <ChevronDown
        v-else
        class="h-3.5 w-3.5 text-ink-3/65"
      />
    </span>
  </button>
</template>
