<script setup lang="ts">
// 日期/月份列表头筛选面板: 「日期区间 | 按月勾选」双分签互斥切换
import { computed, shallowRef } from 'vue'
import { Search } from 'lucide-vue-next'
import type { FacetOption } from '@/biz/tableFilter'

const props = defineProps<{
  mode: 'range' | 'month'
  min: string
  max: string
  selectedMonths: string[]
  facets: FacetOption[]
  loading?: boolean
}>()

const emit = defineEmits<{
  'update:mode': [v: 'range' | 'month']
  'update:min': [v: string]
  'update:max': [v: string]
  'update:selectedMonths': [v: string[]]
  submit: []
}>()

const monthKw = shallowRef('')

function pad2(n: number): string {
  return String(n).padStart(2, '0')
}

function fmtDate(d: Date): string {
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`
}

function applyPreset(kind: 'thisMonth' | 'lastMonth' | 'last30' | 'thisYear'): void {
  const now = new Date()
  const y = now.getFullYear()
  const m = now.getMonth()
  if (kind === 'thisMonth') {
    emit('update:min', fmtDate(new Date(y, m, 1)))
    emit('update:max', fmtDate(new Date(y, m + 1, 0)))
  } else if (kind === 'lastMonth') {
    emit('update:min', fmtDate(new Date(y, m - 1, 1)))
    emit('update:max', fmtDate(new Date(y, m, 0)))
  } else if (kind === 'last30') {
    const start = new Date(now.getTime() - 29 * 86400_000)
    emit('update:min', fmtDate(start))
    emit('update:max', fmtDate(now))
  } else {
    emit('update:min', `${y}-01-01`)
    emit('update:max', `${y}-12-31`)
  }
}

const filteredMonths = computed(() => {
  const q = monthKw.value.trim().toLowerCase()
  if (!q) return props.facets
  return props.facets.filter((o) => o.label.toLowerCase().includes(q) || o.value.toLowerCase().includes(q))
})

const selectedSet = computed(() => new Set(props.selectedMonths))

function toggleMonth(val: string, checked: boolean): void {
  const next = new Set(props.selectedMonths)
  if (checked) next.add(val)
  else next.delete(val)
  emit('update:selectedMonths', [...next])
}
</script>

<template>
  <div class="space-y-2.5">
    <div class="grid grid-cols-2 rounded-[8px] bg-panel-2 p-0.5 text-[12px]">
      <button
        type="button"
        class="rounded-[6px] py-1 font-semibold transition-colors"
        :class="mode === 'range' ? 'bg-bg text-accent shadow-card' : 'text-ink-3 hover:text-ink'"
        @click="emit('update:mode', 'range')"
      >
        日期区间
      </button>
      <button
        type="button"
        class="rounded-[6px] py-1 font-semibold transition-colors"
        :class="mode === 'month' ? 'bg-bg text-accent shadow-card' : 'text-ink-3 hover:text-ink'"
        @click="emit('update:mode', 'month')"
      >
        按月勾选
      </button>
    </div>

    <div
      v-if="mode === 'range'"
      class="space-y-2"
    >
      <div class="flex flex-wrap gap-1.5">
        <button
          type="button"
          class="rounded-[6px] border border-line bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2 hover:border-accent/40 hover:text-accent"
          @click="applyPreset('thisMonth')"
        >
          本月
        </button>
        <button
          type="button"
          class="rounded-[6px] border border-line bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2 hover:border-accent/40 hover:text-accent"
          @click="applyPreset('lastMonth')"
        >
          上月
        </button>
        <button
          type="button"
          class="rounded-[6px] border border-line bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2 hover:border-accent/40 hover:text-accent"
          @click="applyPreset('last30')"
        >
          近30天
        </button>
        <button
          type="button"
          class="rounded-[6px] border border-line bg-panel-2 px-2 py-0.5 text-[11.5px] text-ink-2 hover:border-accent/40 hover:text-accent"
          @click="applyPreset('thisYear')"
        >
          本年
        </button>
      </div>
      <div class="space-y-1.5 text-[12px]">
        <label class="block">
          <span class="mb-1 block text-ink-3">开始日期</span>
          <input
            type="date"
            class="inp h-8 text-[12.5px]"
            :value="min"
            @input="emit('update:min', ($event.target as HTMLInputElement).value)"
            @keydown.enter.prevent="emit('submit')"
          >
        </label>
        <label class="block">
          <span class="mb-1 block text-ink-3">结束日期</span>
          <input
            type="date"
            class="inp h-8 text-[12.5px]"
            :value="max"
            @input="emit('update:max', ($event.target as HTMLInputElement).value)"
            @keydown.enter.prevent="emit('submit')"
          >
        </label>
      </div>
    </div>

    <div
      v-else
      class="space-y-2"
    >
      <div class="relative">
        <Search class="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-ink-3" />
        <input
          v-model="monthKw"
          type="search"
          class="inp h-9 pl-9 text-[12.5px]"
          placeholder="搜索月份（如 2026-01）…"
          @keydown.enter.prevent="emit('submit')"
        >
      </div>
      <div
        v-if="loading"
        class="py-4 text-center text-[12px] text-ink-3"
      >
        加载中…
      </div>
      <div
        v-else-if="!filteredMonths.length"
        class="py-4 text-center text-[12px] text-ink-3"
      >
        无匹配月份
      </div>
      <div
        v-else
        class="max-h-[190px] space-y-0.5 overflow-y-auto pr-1"
      >
        <label
          v-for="opt in filteredMonths"
          :key="opt.value"
          class="flex cursor-pointer items-center justify-between gap-2 rounded-[6px] px-2 py-1 text-[12.5px] hover:bg-panel-2"
          :class="opt.count === 0 && selectedSet.has(opt.value) ? 'text-warn' : ''"
        >
          <span class="flex min-w-0 items-center gap-2">
            <input
              type="checkbox"
              class="h-3.5 w-3.5 shrink-0 accent-accent"
              :checked="selectedSet.has(opt.value)"
              @change="toggleMonth(opt.value, ($event.target as HTMLInputElement).checked)"
            >
            <span class="truncate">{{ opt.label }}</span>
          </span>
          <span
            class="shrink-0 text-[11.5px] tabular-nums"
            :class="opt.count === 0 && selectedSet.has(opt.value) ? 'font-semibold text-warn' : 'text-ink-3'"
          >
            ({{ opt.count }})
          </span>
        </label>
      </div>
    </div>
  </div>
</template>
