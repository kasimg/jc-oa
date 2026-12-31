<script setup lang="ts">
// 表头合并排序筛选浮层 (ADR 0018): Teleport 至 body 防父容器裁切，顶部双胶囊排序即点即生效，
// 中部按列型切换多选/日期双分签/数值区间，底部「重置本列 / 取消 / 确定」草稿提交。
import { computed, nextTick, onBeforeUnmount, ref, shallowRef, watch } from 'vue'
import { ArrowDown, ArrowUp, RotateCcw, Search, X } from 'lucide-vue-next'
import {
  BLANK_FILTER_LABEL,
  BLANK_FILTER_VALUE,
  cleanColumnFilter,
  colFilterTypeOf,
  mergeSelectedConflictOptions,
  sortLabelsOf,
  type ColumnFilter,
  type ColumnFilterMap,
  type FacetLoader,
  type FacetOption,
  type TableSortState,
} from '@/biz/tableFilter'
import type { OaCol } from '@/components/oaTableTypes'
import OaHeaderFilterDatePanel from '@/components/OaHeaderFilterDatePanel.vue'
import OaHeaderFilterNumPanel from '@/components/OaHeaderFilterNumPanel.vue'
import { reqSeq } from '@/utils/reqSeq'

const props = withDefaults(defineProps<{
  open: boolean
  col: OaCol<unknown> | null
  anchorEl: HTMLElement | null
  currentFilter?: ColumnFilter
  sort: TableSortState
  facetLoader?: FacetLoader
  activeFilters: ColumnFilterMap
  canSort: boolean
  canFilter: boolean
}>(), {
  currentFilter: undefined,
  facetLoader: undefined,
})

const emit = defineEmits<{
  close: []
  applyFilter: [colKey: string, next: ColumnFilter | undefined]
  applySort: [sort: TableSortState]
  resetCol: [colKey: string]
}>()

const popRef = ref<HTMLElement | null>(null)
const popStyle = ref<{ left: string; top: string; zIndex: number }>({ left: '12px', top: '12px', zIndex: 50 })

const filterType = computed(() => (props.col ? colFilterTypeOf(props.col) : 'enum'))
const sortLabels = computed(() => sortLabelsOf(filterType.value))

// ──── 浮层草稿态（点「确定」或回车才提交，取消/Esc/点外部丢弃） ────
const draftValues = ref<string[]>([])
const draftContains = shallowRef('')
const draftMin = shallowRef('')
const draftMax = shallowRef('')
const draftMinExcl = shallowRef(false)
const draftMaxExcl = shallowRef(false)
const draftDateMode = shallowRef<'range' | 'month'>('range')

const searchKw = shallowRef('')
const facets = ref<FacetOption[]>([])
const facetLabelMap = ref<Map<string, string>>(new Map())
const totalDistinct = shallowRef(0)
const truncated = shallowRef(false)
const loading = shallowRef(false)
const loadError = shallowRef('')
const loadedMonthFacets = shallowRef(false)

const facetSeq = reqSeq()
let searchTimer: ReturnType<typeof setTimeout> | undefined

function clearSearchTimer(): void {
  if (searchTimer !== undefined) {
    clearTimeout(searchTimer)
    searchTimer = undefined
  }
}

async function fetchFacets(col: OaCol<unknown>, kw: string): Promise<void> {
  if (!props.facetLoader) {
    facets.value = []
    totalDistinct.value = 0
    truncated.value = false
    return
  }
  const seq = facetSeq.next()
  loading.value = true
  loadError.value = ''
  try {
    const res = await props.facetLoader(col.key, kw, props.activeFilters)
    if (!facetSeq.isLatest(seq)) return
    const merged = mergeSelectedConflictOptions(
      res.items,
      draftValues.value,
      (v) => (col.filterLabel ? col.filterLabel(v) : v),
      kw,
    )
    facets.value = merged
    const nextLabels = new Map(facetLabelMap.value)
    for (const o of merged) nextLabels.set(o.value, o.label)
    facetLabelMap.value = nextLabels
    totalDistinct.value = res.totalDistinct
    truncated.value = res.truncated
  } catch (e) {
    if (!facetSeq.isLatest(seq)) return
    loadError.value = e instanceof Error ? e.message : '候选项加载失败'
  } finally {
    if (facetSeq.isLatest(seq)) loading.value = false
  }
}

function updatePosition(): void {
  const anchor = props.anchorEl
  if (!anchor) return
  const r = anchor.getBoundingClientRect()
  const vw = window.innerWidth || 1280
  const vh = window.innerHeight || 800
  const popW = popRef.value?.offsetWidth || 292
  const popH = popRef.value?.offsetHeight || 380

  const left = Math.min(Math.max(8, r.left), Math.max(8, vw - popW - 8))
  const spaceBelow = vh - r.bottom - 8
  const spaceAbove = r.top - 8
  const top = spaceBelow < popH && spaceAbove > spaceBelow
    ? Math.max(8, r.top - popH - 4)
    : Math.min(Math.max(8, r.bottom + 4), Math.max(8, vh - popH - 8))

  popStyle.value = { left: `${Math.round(left)}px`, top: `${Math.round(top)}px`, zIndex: 50 }
}

function initDraft(): void {
  const col = props.col
  if (!col) return
  const f = props.currentFilter
  draftValues.value = [...(f?.values ?? [])]
  draftContains.value = f?.contains ?? ''
  draftMin.value = f?.min !== undefined ? String(f.min) : ''
  draftMax.value = f?.max !== undefined ? String(f.max) : ''
  draftMinExcl.value = Boolean(f?.minExcl)
  draftMaxExcl.value = Boolean(f?.maxExcl)
  const fType = colFilterTypeOf(col)
  draftDateMode.value = f?.dateMode ?? (fType === 'month' ? 'month' : 'range')
  searchKw.value = ''
  facetLabelMap.value = new Map()
  loadError.value = ''
  loadedMonthFacets.value = false

  if (props.canFilter && (fType === 'enum' || fType === 'text' || fType === 'multi' || (fType === 'month' || (fType === 'date' && draftDateMode.value === 'month')))) {
    loadedMonthFacets.value = true
    void fetchFacets(col, '')
  } else {
    facets.value = []
  }
}

watch([() => props.open, () => props.col?.key], ([isOpen]) => {
  clearSearchTimer()
  if (!isOpen || !props.col) return
  initDraft()
  void nextTick(() => updatePosition())
})

watch(draftDateMode, (mode) => {
  if (!props.open || !props.col || !props.canFilter) return
  if (mode === 'month' && !loadedMonthFacets.value) {
    loadedMonthFacets.value = true
    void fetchFacets(props.col, '')
  }
})

function onSearchInput(val: string): void {
  searchKw.value = val
  clearSearchTimer()
  const col = props.col
  if (!col) return
  searchTimer = setTimeout(() => {
    searchTimer = undefined
    void fetchFacets(col, val)
  }, 180)
}

function onSortClick(dir: 'asc' | 'desc'): void {
  if (!props.col) return
  const isSame = props.sort.key === props.col.key && props.sort.dir === dir
  emit('applySort', isSame ? { key: '', dir: '' } : { key: props.col.key, dir })
  emit('close')
}

const draftValueSet = computed(() => new Set(draftValues.value))

const selectedChips = computed(() => draftValues.value.map((value) => {
  const label = value === BLANK_FILTER_VALUE
    ? BLANK_FILTER_LABEL
    : (facetLabelMap.value.get(value) ?? (props.col?.filterLabel ? props.col.filterLabel(value) : value))
  return { value, label }
}))

function toggleOption(value: string, checked: boolean): void {
  const next = new Set(draftValues.value)
  if (checked) next.add(value)
  else next.delete(value)
  draftValues.value = [...next]
}

function selectAllShown(): void {
  const next = new Set(draftValues.value)
  for (const o of facets.value) next.add(o.value)
  draftValues.value = [...next]
}

function clearDraftValues(): void {
  draftValues.value = []
}

function applyContainsQuick(): void {
  const col = props.col
  const q = searchKw.value.trim()
  if (!col || !q) return
  emit('applyFilter', col.key, { contains: q })
  emit('close')
}

function clearDraftContains(): void {
  draftContains.value = ''
}

function confirmDraft(): void {
  const col = props.col
  if (!col) return
  const fType = colFilterTypeOf(col)
  let next: ColumnFilter | undefined

  if (fType === 'num') {
    next = cleanColumnFilter({
      min: draftMin.value.trim(),
      max: draftMax.value.trim(),
      minExcl: draftMinExcl.value,
      maxExcl: draftMaxExcl.value,
    })
  } else if (fType === 'date' || fType === 'month') {
    if (draftDateMode.value === 'month') {
      next = cleanColumnFilter({ dateMode: 'month', values: draftValues.value })
    } else {
      next = cleanColumnFilter({ dateMode: 'range', min: draftMin.value.trim(), max: draftMax.value.trim() })
    }
  } else {
    next = cleanColumnFilter({
      values: draftValues.value,
      contains: draftContains.value.trim(),
    })
  }
  emit('applyFilter', col.key, next)
  emit('close')
}

function resetColumn(): void {
  if (!props.col) return
  draftValues.value = []
  emit('resetCol', props.col.key)
  emit('close')
}

function onDocMouseDown(e: MouseEvent): void {
  if (!props.open) return
  const t = e.target as Node | null
  if (!t) return
  if (popRef.value?.contains(t)) return
  if (props.anchorEl?.contains(t)) return
  emit('close')
}

function onDocKeyDown(e: KeyboardEvent): void {
  if (!props.open) return
  if (e.key === 'Escape') {
    e.preventDefault()
    emit('close')
    return
  }
  if (e.key === 'Enter' && !e.defaultPrevented) {
    const t = e.target as HTMLElement | null
    const tag = t?.tagName
    if (tag === 'BUTTON' || tag === 'TEXTAREA' || tag === 'A') return
    if (t && popRef.value && !popRef.value.contains(t) && !props.anchorEl?.contains(t)) return
    if (props.canFilter) {
      e.preventDefault()
      confirmDraft()
    }
  }
}

watch(() => props.open, (isOpen) => {
  if (isOpen) {
    document.addEventListener('mousedown', onDocMouseDown)
    document.addEventListener('keydown', onDocKeyDown)
  } else {
    document.removeEventListener('mousedown', onDocMouseDown)
    document.removeEventListener('keydown', onDocKeyDown)
  }
}, { immediate: true })

onBeforeUnmount(() => {
  clearSearchTimer()
  document.removeEventListener('mousedown', onDocMouseDown)
  document.removeEventListener('keydown', onDocKeyDown)
})
</script>

<template>
  <Teleport to="body">
    <div
      v-if="open && col"
      ref="popRef"
      data-testid="oa-hf-popover"
      role="dialog"
      :aria-label="`${col.title}排序与筛选`"
      class="fixed w-[292px] rounded-[10px] border border-line-2 bg-bg p-3 text-[12.5px] text-ink shadow-md"
      :style="popStyle"
    >
      <div class="mb-2 flex items-center justify-between gap-2 border-b border-line pb-2">
        <span class="truncate text-[12.5px] font-semibold text-ink">{{ col.title }}</span>
        <span class="text-[11px] text-ink-3">排序与筛选</span>
      </div>

      <!-- 顶部并排双胶囊排序（即点即生效并关闭，再点恢复默认序） -->
      <div
        v-if="canSort"
        class="mb-2.5 grid grid-cols-2 gap-1.5"
      >
        <button
          type="button"
          class="btn h-8 min-w-0 px-2.5 text-[12px]"
          :class="sort.key === col.key && sort.dir === 'asc' ? 'primary' : 'ghost'"
          @click="onSortClick('asc')"
        >
          <ArrowUp class="h-3.5 w-3.5" /> {{ sortLabels.asc }}
        </button>
        <button
          type="button"
          class="btn h-8 min-w-0 px-2.5 text-[12px]"
          :class="sort.key === col.key && sort.dir === 'desc' ? 'primary' : 'ghost'"
          @click="onSortClick('desc')"
        >
          <ArrowDown class="h-3.5 w-3.5" /> {{ sortLabels.desc }}
        </button>
      </div>

      <!-- 中部按列类型筛选控件 -->
      <div
        v-if="canFilter"
        class="border-t border-line pt-2.5"
      >
        <OaHeaderFilterDatePanel
          v-if="filterType === 'date' || filterType === 'month'"
          v-model:mode="draftDateMode"
          v-model:min="draftMin"
          v-model:max="draftMax"
          v-model:selected-months="draftValues"
          :facets="facets"
          :loading="loading"
          @submit="confirmDraft"
        />

        <OaHeaderFilterNumPanel
          v-else-if="filterType === 'num'"
          v-model:min="draftMin"
          v-model:max="draftMax"
          v-model:min-excl="draftMinExcl"
          v-model:max-excl="draftMaxExcl"
          @submit="confirmDraft"
        />

        <div
          v-else
          class="space-y-2"
        >
          <div class="relative">
            <Search class="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-ink-3" />
            <input
              data-testid="hf-search"
              type="search"
              class="inp h-9 pl-9 text-[12.5px]"
              placeholder="搜索候选项或输入包含词…"
              :value="searchKw"
              @input="onSearchInput(($event.target as HTMLInputElement).value)"
              @keydown.enter.prevent="confirmDraft"
            >
          </div>

          <div
            v-if="draftContains"
            class="flex items-center justify-between gap-2 rounded-[6px] bg-accent-soft px-2 py-1 text-[11.5px] text-accent"
          >
            <span class="truncate">当前按包含「{{ draftContains }}」筛选</span>
            <button
              type="button"
              class="shrink-0 font-semibold hover:underline"
              @click="clearDraftContains"
            >
              清除
            </button>
          </div>

          <button
            v-if="searchKw.trim()"
            type="button"
            class="flex w-full items-center gap-1.5 rounded-[7px] border border-accent/25 bg-accent-soft px-2.5 py-1.5 text-left text-[12px] font-medium text-accent hover:bg-accent-soft-2"
            @click="applyContainsQuick"
          >
            <Search class="h-3.5 w-3.5 shrink-0" />
            <span class="truncate">按包含「{{ searchKw.trim() }}」筛选</span>
          </button>

          <div class="flex items-center justify-between border-b border-line pb-1 text-[11.5px] text-ink-3">
            <span>已选 {{ draftValues.length }} 项</span>
            <span class="flex items-center gap-2">
              <button
                type="button"
                class="text-accent hover:underline"
                @click="selectAllShown"
              >
                全选当前
              </button>
              <button
                type="button"
                class="text-ink-3 hover:text-ink"
                @click="clearDraftValues"
              >
                清空勾选
              </button>
            </span>
          </div>

          <div
            v-if="selectedChips.length > 0"
            data-testid="hf-selected-chips"
            class="flex max-h-[52px] flex-wrap content-start gap-1 overflow-y-auto pr-0.5"
          >
            <span
              v-for="chip in selectedChips"
              :key="chip.value"
              data-testid="hf-selected-chip"
              class="inline-flex max-w-full items-center gap-0.5 rounded-[6px] border border-accent/25 bg-accent-soft px-1.5 py-0.5 text-[11.5px] font-medium leading-tight text-accent"
            >
              <span class="truncate">{{ chip.label }}</span>
              <button
                type="button"
                data-testid="hf-selected-chip-remove"
                class="grid h-4 w-4 shrink-0 place-items-center rounded-[4px] hover:bg-bg/70"
                :aria-label="`移除已选${chip.label}`"
                @click="toggleOption(chip.value, false)"
              >
                <X class="h-2.5 w-2.5" />
              </button>
            </span>
          </div>

          <div
            v-if="loading"
            class="py-4 text-center text-[12px] text-ink-3"
          >
            候选项加载中…
          </div>
          <div
            v-else-if="loadError"
            class="py-3 text-center text-[12px] text-down"
          >
            {{ loadError }}
          </div>
          <div
            v-else-if="!facets.length"
            class="py-4 text-center text-[12px] text-ink-3"
          >
            无匹配候选项
          </div>
          <div
            v-else
            class="max-h-[200px] space-y-0.5 overflow-y-auto pr-1"
          >
            <label
              v-for="opt in facets"
              :key="opt.value"
              class="flex cursor-pointer items-center justify-between gap-2 rounded-[6px] px-2 py-1 text-[12.5px] hover:bg-panel-2"
              :class="opt.count === 0 && draftValueSet.has(opt.value) ? 'text-warn opacity-85' : ''"
            >
              <span class="flex min-w-0 items-center gap-2">
                <input
                  type="checkbox"
                  class="h-3.5 w-3.5 shrink-0 accent-accent"
                  :checked="draftValueSet.has(opt.value)"
                  @change="toggleOption(opt.value, ($event.target as HTMLInputElement).checked)"
                >
                <span
                  class="truncate"
                  :class="opt.value === BLANK_FILTER_VALUE ? 'text-ink-3' : ''"
                >{{ opt.label }}</span>
              </span>
              <span
                class="shrink-0 text-[11.5px] tabular-nums"
                :class="opt.count === 0 && draftValueSet.has(opt.value) ? 'font-semibold text-warn' : 'text-ink-3'"
              >
                ({{ opt.count }})
              </span>
            </label>
          </div>

          <div
            v-if="truncated"
            class="rounded-[6px] bg-panel-2 px-2 py-1 text-[11px] text-ink-3"
          >
            仅显示前 {{ facets.length }} / {{ totalDistinct }} 项，请输入关键词缩小范围
          </div>
        </div>
      </div>

      <!-- 底部固定三按钮 -->
      <div class="mt-3 flex items-center justify-between gap-2 border-t border-line pt-2.5">
        <button
          type="button"
          class="inline-flex items-center gap-1 text-[12px] text-ink-3 hover:text-ink"
          @click="resetColumn"
        >
          <RotateCcw class="h-3 w-3" /> 重置本列
        </button>
        <div class="flex items-center gap-1.5">
          <button
            type="button"
            class="btn ghost h-8 min-w-0 px-2.5 text-[12px]"
            @click="emit('close')"
          >
            取消
          </button>
          <button
            v-if="canFilter"
            type="button"
            class="btn primary h-8 min-w-0 px-3 text-[12px]"
            @click="confirmDraft"
          >
            确定
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
