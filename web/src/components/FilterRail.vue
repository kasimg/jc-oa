<script setup lang="ts">
// 左侧 200px 通用筛选栏（工单 05 通用底座，供 06~21 全部列表页复用）
// 上半区：数据视角（可配置列表，无视角时不占位）
// 下半区：跨列关键词搜索 + 已生效条件 + 全部可筛选展示列（常用优先，可滚动）
// 收起态：在左侧原位渲染 30px 竖向展开把手（展开图标 + 竖排「筛选」+ 生效条件数徽标）
// 与 OaTable 表头共用同一份 colFilters / facetLoader / conflictCols，双向同步。
import { computed, ref, watch } from 'vue'
import { ChevronDown, ChevronRight, PanelLeftClose, PanelLeftOpen, X } from 'lucide-vue-next'
import OaSearch from '@/components/OaSearch.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaRangeField from '@/components/OaRangeField.vue'
import {
  countFilterRailActive,
  resolveActiveTarget,
  type FilterRailConfig,
  type FilterRailSharedFilter,
} from '@/components/filterRailBridge'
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

const localTargetKey = ref<string>('')
const hasMultiTargets = computed<boolean>(() => (props.config.targets?.length ?? 0) > 1)
const currentTarget = computed(() =>
  resolveActiveTarget(
    props.config.activeTarget
      ? props.config
      : { ...props.config, activeTarget: localTargetKey.value || undefined },
  ),
)

function selectTarget(key: string): void {
  localTargetKey.value = key
  props.config.onSelectTarget?.(key)
}

function stateKeyOf(colKey: string): string {
  const t = currentTarget.value
  return t ? `${t.key}::${colKey}` : colKey
}

const expandedKeys = ref<Record<string, boolean>>({})
const facetOptions = ref<Record<string, FacetOption[]>>({})
const facetLabelCache = ref<Record<string, Record<string, string>>>({})
const facetLoading = ref<Record<string, boolean>>({})
const colSearch = ref<Record<string, string>>({})
const reqSeqMap: Record<string, number> = {}

const currentCols = computed(() => currentTarget.value?.cols ?? props.config.cols ?? [])
const currentPriorityCols = computed(() => currentTarget.value?.priorityCols ?? props.config.priorityCols ?? [])
const currentFacetLoader = computed(() => currentTarget.value?.facetLoader ?? props.config.facetLoader)

// eslint-disable-next-line @typescript-eslint/no-explicit-any
const filterableCols = computed<OaCol<any>[]>(() => {
  const raw = currentCols.value.filter((c) => c.filterable !== false && c.type !== 'actions')
  const priority = currentPriorityCols.value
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
  const c = currentTarget.value?.conflictCols ?? props.config.conflictCols
  if (!c) return new Set()
  return c instanceof Set ? c : new Set(c)
})

const activeFilters = computed<ColumnFilterMap>(() => currentTarget.value?.colFilters ?? props.config.colFilters ?? {})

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
    const cached = facetLabelCache.value[stateKeyOf(col.key)]
    const labels = f.values.map((v) => cached?.[v] ?? (col.filterLabel ? col.filterLabel(v) : v))
    parts.push(labels.length <= 2 ? labels.join('、') : `${labels.slice(0, 2).join('、')} +${labels.length - 2}`)
  }
  if (f.contains?.trim()) parts.push(`含「${f.contains.trim()}」`)
  if (f.min !== undefined && String(f.min).trim() !== '') parts.push(`≥${f.min}`)
  if (f.max !== undefined && String(f.max).trim() !== '') parts.push(`≤${f.max}`)
  return parts.join(' ') || '已筛选'
}

async function loadFacet(colKey: string): Promise<void> {
  const loader = currentFacetLoader.value
  if (!loader) return
  const sk = stateKeyOf(colKey)
  const token = (reqSeqMap[sk] = (reqSeqMap[sk] ?? 0) + 1)
  facetLoading.value = { ...facetLoading.value, [sk]: true }
  try {
    const res = await loader(colKey, colSearch.value[sk] ?? '', activeFilters.value)
    if (token !== reqSeqMap[sk]) return
    facetOptions.value = { ...facetOptions.value, [sk]: res.items }
    if (res.items.length) {
      const nextMap: Record<string, string> = { ...(facetLabelCache.value[sk] ?? {}) }
      for (const item of res.items) {
        if (item.label) nextMap[item.value] = item.label
      }
      facetLabelCache.value = { ...facetLabelCache.value, [sk]: nextMap }
    }
  } catch {
    // 静默容错，保留上一次选项以免闪空
  } finally {
    if (token === reqSeqMap[sk] && facetLoading.value[sk]) {
      facetLoading.value = { ...facetLoading.value, [sk]: false }
    }
  }
}

function isExpanded(colKey: string): boolean {
  return Boolean(expandedKeys.value[stateKeyOf(colKey)])
}

function toggleCol(colKey: string): void {
  const sk = stateKeyOf(colKey)
  const next = !expandedKeys.value[sk]
  expandedKeys.value = { ...expandedKeys.value, [sk]: next }
  if (next) void loadFacet(colKey)
}

function refreshExpandedFacets(): void {
  for (const col of filterableCols.value) {
    if (expandedKeys.value[stateKeyOf(col.key)]) void loadFacet(col.key)
  }
}

watch(
  [
    () => currentTarget.value?.key,
    () => activeFilters.value,
    () => props.config.search,
    () => props.config.activeScope,
    () => props.config.sharedFilters?.map((s) => s.value).join('|'),
  ],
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
  const updater = currentTarget.value?.onUpdateColFilters ?? props.config.onUpdateColFilters
  updater?.(next)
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

function onBoundInput(colKey: string, field: 'min' | 'max', raw: string): void {
  const cur = activeFilters.value[colKey] ?? {}
  const val = raw.trim()
  const next: ColumnFilter = { ...cur, [field]: val || undefined }
  if (next[field] === undefined) delete next[field]
  updateColFilter(colKey, next)
}

function onColSearchInput(colKey: string, raw: string): void {
  const sk = stateKeyOf(colKey)
  colSearch.value = { ...colSearch.value, [sk]: raw }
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
  const targetClear = currentTarget.value?.onClearAll
  if (targetClear) {
    targetClear()
    return
  }
  if (props.config.onClearAll) {
    props.config.onClearAll()
    return
  }
  props.config.onUpdateSearch?.('')
  const updater = currentTarget.value?.onUpdateColFilters ?? props.config.onUpdateColFilters
  updater?.({})
}

function onSearchUpdate(v: string): void {
  props.config.onUpdateSearch?.(v)
}

function onSharedUpdate(sf: FilterRailSharedFilter, val: string): void {
  sf.onUpdate?.(val)
}

function onSharedEndUpdate(sf: FilterRailSharedFilter, val: string): void {
  sf.onUpdateEnd?.(val)
}

const sharedSectionTitle = computed<string>(() =>
  props.config.sharedLabel ?? (props.config.targets?.length ? '共享条件' : '基础筛选'),
)

// eslint-disable-next-line @typescript-eslint/no-explicit-any
function isRangeCol(col: OaCol<any>): boolean {
  const t = colFilterTypeOf(col)
  return t === 'num'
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
    class="sticky top-0 z-[var(--z-chrome)] flex h-screen w-[200px] shrink-0 flex-col border-r border-line bg-bg text-[12.5px]"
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
      <!-- 多目标列表分段切换器（仅 targets.length > 1 时渲染） -->
      <section
        v-if="hasMultiTargets"
        data-test="filter-rail-targets"
        class="shrink-0 border-b border-line px-2 py-2"
        aria-label="目标列表"
      >
        <div class="grid grid-flow-col auto-cols-fr gap-0.5 rounded-[6px] bg-panel-2 p-0.5">
          <button
            v-for="target in config.targets"
            :key="target.key"
            v-oa-tip="target.label"
            type="button"
            data-test="filter-rail-target"
            :data-target-key="target.key"
            :aria-pressed="target.key === currentTarget?.key"
            class="truncate rounded-[5px] px-1.5 py-1 text-center text-[12px] leading-snug transition-colors"
            :class="target.key === currentTarget?.key
              ? 'bg-bg font-semibold text-accent shadow-xs'
              : 'text-ink-2 hover:text-ink'"
            @click="selectTarget(target.key)"
          >
            {{ target.shortLabel ?? target.label }}
          </button>
        </div>
      </section>

      <!-- 顶部：唯一的列表全局搜索（置于数据视角、已选条件和字段筛选之上） -->
      <section
        v-if="config.searchEnabled"
        class="shrink-0 border-b border-line px-2 py-2"
        aria-label="列表全局搜索"
      >
        <div data-test="filter-rail-search">
          <OaSearch
            :model-value="config.search ?? ''"
            :size="34"
            width="fill"
            clearable
            :placeholder="config.searchPlaceholder ?? '关键词搜索…'"
            @update:model-value="onSearchUpdate"
          />
        </div>
      </section>

      <!-- 跨表共享条件 / 看板全局条件 -->
      <section
        v-if="config.sharedFilters?.length"
        data-test="filter-rail-shared"
        class="shrink-0 border-b border-line px-2 py-2"
        :aria-label="sharedSectionTitle"
      >
        <div class="mb-1 px-1 text-[12px] font-semibold text-ink-3">
          {{ sharedSectionTitle }}
        </div>
        <div class="flex flex-col gap-1.5">
          <div
            v-for="sf in config.sharedFilters"
            :key="sf.key"
          >
            <div
              v-if="sf.kind === 'range'"
              class="flex flex-col gap-1 text-[12px] text-ink-2"
              :data-shared-key="sf.key"
            >
              <span class="px-0.5 truncate">{{ sf.label }}</span>
              <OaRangeField
                kind="date"
                size="sm"
                :compact="true"
                :start="sf.value"
                :end="sf.valueEnd ?? ''"
                :placeholder-start="sf.placeholderStart"
                :placeholder-end="sf.placeholderEnd"
                @update:start="onSharedUpdate(sf, $event)"
                @update:end="onSharedEndUpdate(sf, $event)"
              />
            </div>
            <div
              v-else-if="sf.kind === 'date' || sf.kind === 'month'"
              class="flex flex-col gap-1 text-[12px] text-ink-2"
              :data-shared-key="sf.key"
            >
              <span class="px-0.5 truncate">{{ sf.label }}</span>
              <OaDateField
                :kind="sf.kind"
                :placeholder="sf.placeholder"
                :model-value="sf.value"
                :data-test="`filter-${sf.key}`"
                @update:model-value="onSharedUpdate(sf, $event)"
              />
            </div>
            <label
              v-else
              class="flex items-center gap-1.5 text-[12px] text-ink-2"
            >
              <span class="w-9 shrink-0 truncate">{{ sf.label }}</span>
              <select
                v-if="(sf.kind ?? 'select') === 'select'"
                :aria-label="sf.label"
                :data-test="`filter-${sf.key}`"
                :data-shared-key="sf.key"
                class="h-7 w-0 flex-1 rounded border border-line bg-bg px-1.5 text-[12px] text-ink outline-none focus:border-accent"
                :value="sf.value"
                @change="onSharedUpdate(sf, ($event.target as HTMLSelectElement).value)"
              >
                <option
                  v-if="sf.clearable"
                  value=""
                >
                  {{ sf.placeholder || '全部' }}
                </option>
                <option
                  v-for="opt in sf.options"
                  :key="opt.value"
                  :value="opt.value"
                >
                  {{ opt.label }}
                </option>
              </select>
              <input
                v-else
                type="text"
                :aria-label="sf.label"
                :data-test="`filter-${sf.key}`"
                :data-shared-key="sf.key"
                class="h-7 w-0 flex-1 rounded border border-line bg-bg px-1.5 text-[12px] text-ink outline-none focus:border-accent"
                :placeholder="sf.placeholder ?? ''"
                :value="sf.value"
                @input="onSharedUpdate(sf, ($event.target as HTMLInputElement).value)"
              >
            </label>
          </div>
        </div>
      </section>

      <!-- 数据视角 -->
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

      <!-- 下半区：已选条件 + 可筛选列 -->
      <section
        class="flex min-h-0 flex-1 flex-col gap-2 px-2 py-2"
        aria-label="筛选条件"
      >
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
              :aria-expanded="isExpanded(col.key)"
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
                  v-if="isExpanded(col.key)"
                  class="h-3.5 w-3.5 opacity-60"
                />
                <ChevronRight
                  v-else
                  class="h-3.5 w-3.5 opacity-60"
                />
              </span>
            </button>

            <div
              v-if="isExpanded(col.key)"
              class="flex flex-col gap-1 px-1.5 pb-2 pt-0.5"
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

              <!-- 日期区间（自绘紧凑单月连选） -->
              <div
                v-if="isDateCol(col)"
                class="flex flex-col gap-1"
              >
                <OaRangeField
                  :kind="colFilterTypeOf(col) === 'month' ? 'month' : 'date'"
                  size="sm"
                  :compact="true"
                  :start="activeFilters[col.key]?.min !== undefined ? String(activeFilters[col.key]?.min) : ''"
                  :end="activeFilters[col.key]?.max !== undefined ? String(activeFilters[col.key]?.max) : ''"
                  @update:start="onBoundInput(col.key, 'min', $event)"
                  @update:end="onBoundInput(col.key, 'max', $event)"
                />
              </div>

              <!-- 分面选项列表（text / enum / multi 统一常显「筛选项…」输入；输入仅查候选项，勾选才筛表） -->
              <template v-if="!isRangeCol(col) && currentFacetLoader">
                <input
                  v-if="!isDateCol(col) || (facetOptions[stateKeyOf(col.key)]?.length ?? 0) > 6 || (colSearch[stateKeyOf(col.key)] ?? '') !== ''"
                  type="text"
                  data-test="filter-rail-option-search"
                  class="w-full rounded border border-line bg-bg px-1.5 py-0.5 text-[12px] text-ink outline-none focus:border-accent"
                  placeholder="筛选项…"
                  :value="colSearch[stateKeyOf(col.key)] ?? ''"
                  @input="onColSearchInput(col.key, ($event.target as HTMLInputElement).value)"
                >
                <div
                  v-if="facetLoading[stateKeyOf(col.key)]"
                  class="py-1 text-center text-[11.5px] text-ink-3"
                >
                  加载中…
                </div>
                <div
                  v-else-if="!(facetOptions[stateKeyOf(col.key)]?.length)"
                  class="py-1 text-center text-[11.5px] text-ink-3"
                >
                  无候选项
                </div>
                <div
                  v-else
                  class="flex max-h-[160px] flex-col gap-0.5 overflow-y-auto"
                >
                  <label
                    v-for="opt in facetOptions[stateKeyOf(col.key)]"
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
