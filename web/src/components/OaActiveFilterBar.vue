<script setup lang="ts">
// 极简顶栏同列合并筛选胶囊条 (ADR 0018): 展示已生效列筛选、琥珀冲突 (0)、点击直开对应列浮层、× 删除单列及「清空全部」
import { computed } from 'vue'
import { Eraser, X } from 'lucide-vue-next'
import { formatFilterChipText, isColumnFilterActive, type ColumnFilterMap } from '@/biz/tableFilter'
import type { OaCol } from '@/components/oaTableTypes'

const props = withDefaults(defineProps<{
  cols: OaCol<unknown>[]
  colFilters: ColumnFilterMap
  conflictCols?: Set<string> | string[]
  hasExtraActive?: boolean
}>(), {
  conflictCols: () => [],
  hasExtraActive: false,
})

const emit = defineEmits<{
  open: [colKey: string, el: HTMLElement]
  remove: [colKey: string]
  clearAll: []
}>()

const conflictSet = computed(() => (props.conflictCols instanceof Set ? props.conflictCols : new Set(props.conflictCols)))

const chips = computed(() => {
  const colMap = new Map(props.cols.map((c) => [c.key, c]))
  return Object.entries(props.colFilters)
    .filter(([, f]) => isColumnFilterActive(f))
    .map(([key, f]) => {
      const col = colMap.get(key)
      const title = col?.title ?? key
      const label = formatFilterChipText(title, f, col?.filterLabel)
      const conflict = conflictSet.value.has(key)
      return { key, label, conflict }
    })
})

const showClearAll = computed(() => chips.value.length > 0 || props.hasExtraActive)
</script>

<template>
  <div
    v-if="chips.length > 0 || showClearAll"
    class="flex flex-wrap items-center gap-1.5"
  >
    <span
      v-for="chip in chips"
      :key="chip.key"
      class="inline-flex max-w-[260px] items-center rounded-[8px] border text-[12px] font-medium transition-colors"
      :class="chip.conflict
        ? 'border-warn/45 bg-warn-soft text-warn'
        : 'border-accent/25 bg-accent-soft text-accent'"
    >
      <button
        type="button"
        data-testid="filter-chip-open"
        class="truncate py-1 pl-2.5 pr-1 text-left hover:underline"
        @click="emit('open', chip.key, $event.currentTarget as HTMLElement)"
      >
        {{ chip.label }}{{ chip.conflict ? ' (0)' : '' }}
      </button>
      <button
        type="button"
        data-testid="filter-chip-remove"
        class="mr-1 grid h-5 w-5 shrink-0 place-items-center rounded-[5px] hover:bg-bg/70"
        :aria-label="`清除${chip.label}`"
        @click.stop="emit('remove', chip.key)"
      >
        <X class="h-3 w-3" />
      </button>
    </span>

    <button
      v-if="showClearAll"
      type="button"
      class="btn warn h-9"
      @click="emit('clearAll')"
    >
      <Eraser class="h-3.5 w-3.5" /> 清空全部
    </button>
  </div>
</template>
