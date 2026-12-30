<script setup lang="ts">
// 左侧 200px 通用筛选栏（工单 05 通用底座，供 06~21 全部列表页复用）
// 上半区：数据视角（可配置列表，无视角时不占位）
// 下半区：跨列关键词搜索 + 已生效条件 + 全部可筛选展示列（常用优先，可滚动）
// 收起态：在左侧原位渲染 30px 竖向展开把手（展开图标 + 竖排「筛选」+ 生效条件数徽标）
// 与 OaTable 表头共用同一份 colFilters / facetLoader / conflictCols，双向同步。
import { computed, ref, watch } from 'vue'
import { ChevronDown, ChevronRight, PanelLeftClose, PanelLeftOpen, X } from 'lucide-vue-next'
import OaSearch from '@/components/OaSearch.vue'
import { countFilterRailActive, type FilterRailConfig } from '@/components/filterRailBridge'
import type { OaCol } from '@/components/oaTableTypes'
import {
  colFilterTypeOf,
  isColumnFilterActive,
  type ColumnFilter,
  type ColumnFilterMap,
  type FacetOption,
} from '@/biz/tableFilter'

const props = withDefaults(defineProps<{
  config: FilterRailConfig
  collapsed?: boolean
}>(), {
  collapsed: false,
})

const emit = defineEmits<{
  collapse: []
  expand: []
}>()

const activeCount = computed<number>(() => countFilterRailActive(props.config))

const activeScopeLabel = computed<string>(() => {
  if (props.config.scopeLabel) return props.config.scopeLabel
  if (props.config.scopes?.length && props.config.activeScope) {
    const hit = props.config.scopes.find((s) => s.key === props.config.activeScope)
    if (hit) return hit.shortLabel ?? hit.label
  }
  return ''
})

const handleTip = computed<string>(() =>
  activeScopeLabel.value ? `${activeScopeLabel.value} · 展开筛选栏` : '展开筛选栏',
)

const expandedKeys = ref<Record<string, boolean>>({})
const facetOptions = ref<Record<string, FacetOption[]>>({})
const facetLabelCache = ref<Record<string, Record<string, string>>>({})
const facetLoading = ref<Record<string, boolean>>({})
const colSearch = ref<Record<string, string>>({})
const reqSeqMap: Record<string, number> = {}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
const filterableCols = computed<OaCol<any>[]>(() => {
  const raw = (props.config.cols ?? []).filter((c) => c.filterable !== false && c.type !== 'actions')
  const priority = props.config.priorityCols ?? []
  if (!priority.length) return raw
  const rank = new Map<string, number>()
  priority.forEach((k, i) => rank.set(k, i))
  return [...raw].sort((a, b) => {
    const ra = rank.has(a.key) ? rank.get(a.key)! : Number.MAX_SAFE_INTEGER
    const rb = rank.has(b.key) ? rank.get(b.key)! : Number.MAX_SAFE_INTEGER
    return ra - rb
  })
})

const conflictSet = computed<Set<string>>(() => {
  const c = props.config.conflictCols
  if (!c) return new Set()
  return c instanceof Set ? c : new Set(c)
})

const activeFilters = computed<ColumnFilterMap>(() => props.config.colFilters ?? {})

const hasSearch = computed(() => Boolean(props.config.search && props.config.search.trim() !== ''))

const activeColEntries = computed(() =>
  filterableCols.value
    .filter((c) => isColumnFilterActive(activeFilters.value[c.key]))
    .map((c) => ({
      col: c,
      filter: activeFilters.value[c.key]!,
      conflict: conflictSet.value.has(c.key),
      summary: summarizeFilter(c, activeFilters.value[c.key]!),
    })),
)

const hasAnyActive = computed(() => hasSearch.value || activeColEntries.value.length > 0)

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function summarizeFilter(col: OaCol<any>, f: ColumnFilter): string {
  const parts: string[] = []
  if (f.values?.length) {
    const cached = facetLabelCache.value[col.key]
    const labels = f.values.map((v) => cached?.[v] ?? (col.filterLabel ? col.filterLabel(v) : v))
    parts.push(labels.length <= 2 ? labels.join('、') : `${labels.slice(0, 2).join('、')} +${labels.length - 2}`)
  }
  if (f.contains?.trim()) parts.push(`含「${f.contains.trim()}」`)
  if (f.min !== undefined && String(f.min).trim() !== '') parts.push(`≥${f.min}`)
  if (f.max !== undefined && String(f.max).trim() !== '') parts.push(`≤${f.max}`)
  return parts.join(' ') || '已筛选'
}

async function loadFacet(colKey: string): Promise<void> {
  const loader = props.config.facetLoader
  if (!loader) return
  const token = (reqSeqMap[colKey] = (reqSeqMap[colKey] ?? 0) + 1)
  facetLoading.value = { ...facetLoading.value, [colKey]: true }
  try {
    const res = await loader(colKey, colSearch.value[colKey] ?? '', activeFilters.value)
    if (token !== reqSeqMap[colKey]) return
    facetOptions.value = { ...facetOptions.value, [colKey]: res.items }
    if (res.items.length) {
      const nextMap: Record<string, string> = { ...(facetLabelCache.value[colKey] ?? {}) }
      for (const item of res.items) {
        if (item.label) nextMap[item.value] = item.label
      }
      facetLabelCache.value = { ...facetLabelCache.value, [colKey]: nextMap }
    }
  } catch {
    // 静默容错，保留上一次选项以免闪空
  } finally {
    if (token === reqSeqMap[colKey] && facetLoading.value[colKey]) {
      facetLoading.value = { ...facetLoading.value, [colKey]: false }
    }
  }
}

function toggleCol(colKey: string): void {
  const next = !expandedKeys.value[colKey]
  expandedKeys.value = { ...expandedKeys.value, [colKey]: next }
  if (next) void loadFacet(colKey)
}

function refreshExpandedFacets(): void {
  for (const [k, open] of Object.entries(expandedKeys.value)) {
    if (open) void loadFacet(k)
  }
}

watch(
  [() => props.config.colFilters, () => props.config.search, () => props.config.activeScope],
  () => { refreshExpandedFacets() },
  { deep: true },
)

function updateColFilter(colKey: string, nextFilter: ColumnFilter | undefined): void {
  const next: ColumnFilterMap = { ...activeFilters.value }
  if (!nextFilter || !isColumnFilterActive(nextFilter)) {
    delete next[colKey]
  } else {
    next[colKey] = nextFilter
  }
  props.config.onUpdateColFilters?.(next)
}

function toggleOption(colKey: string, val: string, checked: boolean): void {
  const cur = activeFilters.value[colKey] ?? {}
  const prevVals = cur.values ?? []
  const nextVals = checked
    ? [...new Set([...prevVals, val])]
    : prevVals.filter((v) => v !== val)
  const next: ColumnFilter = { ...cur, values: nextVals.length ? nextVals : undefined }
  if (!next.values) delete next.values
  updateColFilter(colKey, next)
}

function onContainsInput(colKey: string, raw: string): void {
  const cur = activeFilters.value[colKey] ?? {}
  const val = raw.trim()
  const next: ColumnFilter = { ...cur, contains: val || undefined }
  if (!next.contains) delete next.contains
  updateColFilter(colKey, next)
}

function onBoundInput(colKey: string, field: 'min' | 'max', raw: string): void {
  const cur = activeFilters.value[colKey] ?? {}
  const val = raw.trim()
  const next: ColumnFilter = { ...cur, [field]: val || undefined }
  if (next[field] === undefined) delete next[field]
  updateColFilter(colKey, next)
}

function onColSearchInput(colKey: string, raw: string): void {
  colSearch.value = { ...colSearch.value, [colKey]: raw }
  void loadFacet(colKey)
}

function isOptionSelected(colKey: string, val: string): boolean {
  return Boolean(activeFilters.value[colKey]?.values?.includes(val))
}

function clearKeyword(): void {
  props.config.onUpdateSearch?.('')
}

function clearCol(colKey: string): void {
  updateColFilter(colKey, undefined)
}

function clearAll(): void {
  if (props.config.onClearAll) {
    props.config.onClearAll()
    return
  }
  props.config.onUpdateSearch?.('')
  props.config.onUpdateColFilters?.({})
}

function onSearchUpdate(v: string): void {
  props.config.onUpdateSearch?.(v)
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function isRangeCol(col: OaCol<any>): boolean {
  const t = colFilterTypeOf(col)
  return t === 'num'
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function isTextCol(col: OaCol<any>): boolean {
  return colFilterTypeOf(col) === 'text'
}

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function isDateCol(col: OaCol<any>): boolean {
  const t = colFilterTypeOf(col)
  return t === 'date' || t === 'month'
}
</script>

<template>
  <button
    v-if="collapsed"
    v-oa-tip="handleTip"
    type="button"
    data-test="filter-rail-handle"
    aria-label="展开筛选栏"
    class="sticky top-0 flex h-screen w-[30px] shrink-0 flex-col items-center gap-2 border-r border-line bg-bg py-3 text-ink-2 transition-colors hover:bg-panel-2 hover:text-accent"
    @click="emit('expand')"
  >
    <PanelLeftOpen class="h-3.5 w-3.5 shrink-0" />
    <span class="select-none text-[12px] font-medium tracking-[0.15em] [writing-mode:vertical-rl]">筛选</span>
    <span
      v-if="activeCount > 0"
      data-test="filter-rail-handle-badge"
      class="inline-flex h-[18px] min-w-[18px] items-center justify-center rounded-full bg-accent-soft px-1 text-[11.5px] font-semibold leading-none text-accent"
    >{{ activeCount }}</span>
  </button>

  <aside
    v-else
    data-test="filter-rail"
    aria-label="筛选栏"
    class="sticky top-0 z-10 flex h-screen w-[200px] shrink-0 flex-col border-r border-line bg-bg text-[12.5px]"
  >
    <!-- 顶部标题与收起按钮 -->
    <div class="flex h-topbar shrink-0 items-center justify-between border-b border-line px-2.5">
      <span class="text-[13px] font-semibold text-ink">筛选</span>
      <button
        v-oa-tip="'收起筛选栏'"
        type="button"
        class="inline-flex h-6 w-6 items-center justify-center rounded-[5px] text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
        aria-label="收起筛选栏"
        data-test="filter-rail-collapse-btn"
        @click="emit('collapse')"
      >
        <PanelLeftClose class="h-3.5 w-3.5" />
      </button>
    </div>

    <div class="flex min-h-0 flex-1 flex-col overflow-y-auto">
      <!-- 上半区：数据视角 -->
      <section
        v-if="config.scopes?.length"
        class="shrink-0 border-b border-line px-2 py-2"
        aria-label="数据视角"
      >
        <div class="mb-1 px-1 text-[12px] font-semibold text-ink-3">
          数据视角
        </div>
        <div class="flex flex-col gap-0.5">
          <button
            v-for="scope in config.scopes"
            :key="scope.key"
            v-oa-tip="scope.label"
            type="button"
            data-test="filter-rail-scope"
            :data-scope-key="scope.key"
            :aria-pressed="scope.key === config.activeScope"
            class="flex w-full items-center rounded-[6px] px-2 py-1.5 text-left text-[12.5px] leading-snug transition-colors"
            :class="scope.key === config.activeScope
              ? 'bg-accent-soft font-semibold text-accent'
              : 'text-ink-2 hover:bg-panel-2 hover:text-ink'"
            @click="config.onSelectScope?.(scope.key)"
          >
            <span class="truncate">{{ scope.label }}</span>
          </button>
        </div>
      </section>

      <!-- 下半区：关键词搜索 + 已选条件 + 可筛选列 -->
      <section
        class="flex min-h-0 flex-1 flex-col gap-2 px-2 py-2"
        aria-label="筛选条件"
      >
        <div
          v-if="config.searchEnabled"
          data-test="filter-rail-search"
        >
          <OaSearch
            :model-value="config.search ?? ''"
            :size="34"
            width="fill"
            clearable
            :placeholder="config.searchPlaceholder ?? '关键词搜索…'"
            @update:model-value="onSearchUpdate"
          />
        </div>

        <!-- 已生效条件 -->
        <div
          v-if="hasAnyActive"
          data-test="filter-rail-active"
          class="flex flex-col gap-1.5 rounded-[6px] border border-line bg-page/70 p-1.5"
        >
          <div class="flex items-center justify-between px-0.5">
            <span class="text-[12px] font-semibold text-ink-3">已选条件</span>
            <button
              type="button"
              data-test="filter-rail-clear"
              class="text-[12px] font-medium text-accent hover:underline"
              @click="clearAll"
            >
              清空
            </button>
          </div>
          <div class="flex flex-wrap gap-1">
            <span
              v-if="hasSearch"
              v-oa-tip="`关键词: ${config.search?.trim()}`"
              class="inline-flex max-w-full items-center gap-1 rounded bg-accent-soft px-1.5 py-0.5 text-[11.5px] text-accent"
            >
              <span class="truncate">关键词: {{ config.search?.trim() }}</span>
              <button
                v-oa-tip="'清除关键词'"
                type="button"
                aria-label="清除关键词"
                class="shrink-0 hover:text-ink"
                @click="clearKeyword"
              >
                <X class="h-3 w-3" />
              </button>
            </span>
            <span
              v-for="item in activeColEntries"
              :key="item.col.key"
              v-oa-tip="`${item.col.title}: ${item.summary}${item.conflict ? ' (0)' : ''}`"
              class="inline-flex max-w-full items-center gap-1 rounded px-1.5 py-0.5 text-[11.5px]"
              :class="item.conflict ? 'bg-warn-soft text-warn' : 'bg-accent-soft text-accent'"
            >
              <span class="truncate">
                {{ item.col.title }}: {{ item.summary }}<template v-if="item.conflict"> (0)</template>
              </span>
              <button
                v-oa-tip="`清除${item.col.title}筛选`"
                type="button"
                :aria-label="`清除${item.col.title}筛选`"
                class="shrink-0 hover:text-ink"
                @click="clearCol(item.col.key)"
              >
                <X class="h-3 w-3" />
              </button>
            </span>
          </div>
        </div>

        <!-- 全部可筛选展示列 -->
        <div class="flex flex-col gap-0.5">
          <div
            v-for="col in filterableCols"
            :key="col.key"
            data-test="filter-rail-col"
            :data-col-key="col.key"
            class="rounded-[6px] border border-transparent"
            :class="isColumnFilterActive(activeFilters[col.key]) ? 'bg-page/60' : ''"
          >
            <button
              v-oa-tip="col.title"
              type="button"
              class="flex w-full items-center justify-between gap-1 rounded-[5px] px-1.5 py-1.5 text-left text-[12.5px] transition-colors hover:bg-panel-2"
              :class="conflictSet.has(col.key)
                ? 'font-semibold text-warn'
                : isColumnFilterActive(activeFilters[col.key])
                  ? 'font-semibold text-accent'
                  : 'text-ink-2'"
              :aria-expanded="Boolean(expandedKeys[col.key])"
              @click="toggleCol(col.key)"
            >
              <span class="truncate">{{ col.title }}</span>
              <span class="flex shrink-0 items-center gap-1">
                <span
                  v-if="conflictSet.has(col.key)"
                  class="text-[11.5px] text-warn"
                >(0)</span>
                <span
                  v-else-if="activeFilters[col.key]?.values?.length"
                  class="rounded bg-accent-soft px-1 text-[11.5px] text-accent"
                >{{ activeFilters[col.key]?.values?.length }}</span>
                <ChevronDown
                  v-if="expandedKeys[col.key]"
                  class="h-3.5 w-3.5 opacity-60"
                />
                <ChevronRight
                  v-else
                  class="h-3.5 w-3.5 opacity-60"
                />
              </span>
            </button>

            <div
              v-if="expandedKeys[col.key]"
              class="flex flex-col gap-1 px-1.5 pb-2 pt-0.5"
            >
              <!-- 文本包含 -->
              <input
                v-if="isTextCol(col)"
                type="text"
                class="w-full rounded border border-line bg-bg px-1.5 py-1 text-[12px] text-ink outline-none focus:border-accent"
                :placeholder="`包含${col.title}…`"
                :value="activeFilters[col.key]?.contains ?? ''"
                @input="onContainsInput(col.key, ($event.target as HTMLInputElement).value)"
              >

              <!-- 数值区间 -->
              <div
                v-if="isRangeCol(col)"
                class="flex items-center gap-1"
              >
                <input
                  type="number"
                  class="w-0 flex-1 rounded border border-line bg-bg px-1.5 py-1 text-[12px] text-ink outline-none focus:border-accent"
                  placeholder="最小"
                  :value="activeFilters[col.key]?.min ?? ''"
                  @input="onBoundInput(col.key, 'min', ($event.target as HTMLInputElement).value)"
                >
                <span class="text-ink-3">-</span>
                <input
                  type="number"
                  class="w-0 flex-1 rounded border border-line bg-bg px-1.5 py-1 text-[12px] text-ink outline-none focus:border-accent"
                  placeholder="最大"
                  :value="activeFilters[col.key]?.max ?? ''"
                  @input="onBoundInput(col.key, 'max', ($event.target as HTMLInputElement).value)"
                >
              </div>

              <!-- 日期区间 -->
              <div
                v-if="isDateCol(col)"
                class="flex flex-col gap-1"
              >
                <input
                  type="date"
                  class="w-full rounded border border-line bg-bg px-1.5 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                  aria-label="开始日期"
                  :value="activeFilters[col.key]?.min ?? ''"
                  @input="onBoundInput(col.key, 'min', ($event.target as HTMLInputElement).value)"
                >
                <input
                  type="date"
                  class="w-full rounded border border-line bg-bg px-1.5 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                  aria-label="结束日期"
                  :value="activeFilters[col.key]?.max ?? ''"
                  @input="onBoundInput(col.key, 'max', ($event.target as HTMLInputElement).value)"
                >
              </div>

              <!-- 分面选项列表（enum / multi / text / date 月份） -->
              <template v-if="!isRangeCol(col) && config.facetLoader">
                <input
                  v-if="(facetOptions[col.key]?.length ?? 0) > 6 || (colSearch[col.key] ?? '') !== ''"
                  type="text"
                  class="w-full rounded border border-line bg-bg px-1.5 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                  placeholder="筛选项…"
                  :value="colSearch[col.key] ?? ''"
                  @input="onColSearchInput(col.key, ($event.target as HTMLInputElement).value)"
                >
                <div
                  v-if="facetLoading[col.key]"
                  class="py-1 text-center text-[11.5px] text-ink-3"
                >
                  加载中…
                </div>
                <div
                  v-else-if="!(facetOptions[col.key]?.length)"
                  class="py-1 text-center text-[11.5px] text-ink-3"
                >
                  无候选项
                </div>
                <div
                  v-else
                  class="flex max-h-[160px] flex-col gap-0.5 overflow-y-auto"
                >
                  <label
                    v-for="opt in facetOptions[col.key]"
                    :key="opt.value"
                    v-oa-tip="opt.label"
                    data-test="filter-rail-option"
                    class="flex cursor-pointer items-center gap-1.5 rounded px-1 py-0.5 text-[12px] hover:bg-panel-2"
                    :class="opt.count === 0 && isOptionSelected(col.key, opt.value)
                      ? 'text-warn'
                      : 'text-ink-2'"
                  >
                    <input
                      type="checkbox"
                      class="h-3.5 w-3.5 shrink-0 accent-accent"
                      :checked="isOptionSelected(col.key, opt.value)"
                      @change="toggleOption(col.key, opt.value, ($event.target as HTMLInputElement).checked)"
                    >
                    <span class="min-w-0 flex-1 truncate">{{ opt.label }}</span>
                    <span
                      class="shrink-0 text-[11.5px]"
                      :class="opt.count === 0 ? 'text-warn' : 'text-ink-3'"
                    >({{ opt.count }})</span>
                  </label>
                </div>
              </template>
            </div>
          </div>
        </div>
      </section>
    </div>
  </aside>
</template>
