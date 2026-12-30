// 服务端分页列表表头合并排序筛选组合式协作器 (ADR 0018 / Ticket 03)
// 零 data/ 依赖、零 Pinia 依赖，供主站与供应商门户服务端分页页共用（Ticket 03 / 08–12）。
import { computed, ref, shallowRef, watch, type ComputedRef, type Ref } from 'vue'
import {
  BLANK_FILTER_LABEL,
  BLANK_FILTER_VALUE,
  cleanColumnFilterMap,
  filterVisibleCols,
  isColHiddenByAcl,
  isColumnFilterActive,
  mergeSelectedConflictOptions,
  serializeColFilters,
  type ColumnFilterMap,
  type FacetLoader,
  type FacetResult,
  type TableSortState,
} from '@/biz/tableFilter'
import type { OaCol } from '@/components/oaTableTypes'
import { reqSeq } from '@/utils/reqSeq'

export interface ServerTableQuery {
  page: number
  pageSize: number
  colFilters: ColumnFilterMap
  sort: TableSortState
}

export interface UseServerTableFilterOpts<T> {
  /** 表格列定义（可含 aclFields） */
  cols: () => readonly OaCol<T>[]
  /** 后端返回的当前总数（用于识别 total===0 的交叉冲突态） */
  total: () => number
  /** 分页加载回调（由各域 data 层通过 reqSeq 落位状态） */
  loadPage: (query: ServerTableQuery) => Promise<void>
  /** 按列懒加载交叉分面回调 */
  loadFacets: FacetLoader
  /** 后端字段 ACL 隐藏列集合（hiddenColumns[readKey]） */
  hiddenColumns?: () => readonly string[]
  /** 顶栏上游条件指纹（如全局搜索、范围切换），变化时自动重置页码回 1、清空已勾选并重查 */
  topFilterKey?: () => unknown
  /** 初始每页条数，默认 20 */
  initialPageSize?: number
  /** 是否在挂载时立即拉取第一页（KeepAlive 页面一般由 useKeepAliveRefresh 触发，默认 false） */
  immediate?: boolean
  /** 加载失败回调（用于 toast 提示） */
  onError?: (err: unknown) => void
}

export function useServerTableFilter<T>(
  opts: UseServerTableFilterOpts<T>,
): {
  page: Ref<number>
  pageSize: Ref<number>
  selected: Ref<(string | number)[]>
  colFilters: Ref<ColumnFilterMap>
  sort: Ref<TableSortState>
  filterEpoch: Ref<number>
  loading: Ref<boolean>
  loadError: Ref<string>
  visibleCols: ComputedRef<OaCol<T>[]>
  conflictCols: ComputedRef<Set<string>>
  facetLoader: FacetLoader
  hasActiveColFilters: ComputedRef<boolean>
  reload: () => Promise<void>
  clearColFilters: () => void
  resetAll: () => void
  seedLabels: (colKey: string, pairs: ReadonlyArray<readonly [string, string]>) => void
} {
  const page = ref(1)
  const pageSize = ref(opts.initialPageSize ?? 20)
  const selected = ref<(string | number)[]>([])
  const colFilters = ref<ColumnFilterMap>({})
  const sort = shallowRef<TableSortState>({ key: '', dir: '' })
  const filterEpoch = shallowRef(0)
  const loading = shallowRef(false)
  const loadError = shallowRef('')

  const listSeq = reqSeq()
  const lastLoadedTotal = shallowRef<number | null>(null)
  const zeroCountFacetCols = shallowRef<Set<string>>(new Set())
  const labelCache = new Map<string, Map<string, string>>()
  const labelVersion = shallowRef(0)

  function getCachedLabel(colKey: string, value: string): string | undefined {
    return labelCache.get(colKey)?.get(value)
  }

  function resolveLabel(colKey: string, value: string, col?: OaCol<T>): string {
    if (value === BLANK_FILTER_VALUE) return BLANK_FILTER_LABEL
    const targetCol = col ?? opts.cols().find((c) => c.key === colKey)
    const fromCol = targetCol?.filterLabel?.(value)
    if (fromCol && fromCol !== value) return fromCol
    return getCachedLabel(colKey, value) ?? fromCol ?? value
  }

  function seedLabels(colKey: string, pairs: ReadonlyArray<readonly [string, string]>): void {
    let colMap = labelCache.get(colKey)
    if (!colMap) {
      colMap = new Map<string, string>()
      labelCache.set(colKey, colMap)
    }
    let changed = false
    for (const [v, label] of pairs) {
      if (!v || v === BLANK_FILTER_VALUE || !label) continue
      if (colMap.get(v) !== label) {
        colMap.set(v, label)
        changed = true
      }
    }
    if (changed) labelVersion.value += 1
  }

  const visibleCols = computed<OaCol<T>[]>(() => {
    void labelVersion.value
    const filtered = filterVisibleCols(opts.cols(), opts.hiddenColumns?.())
    return filtered.map((col) => ({
      ...col,
      filterLabel: (v: string) => resolveLabel(col.key, v, col),
    }))
  })

  const filterSig = computed(() => serializeColFilters(colFilters.value) ?? '')
  const sortSig = computed(() => (sort.value.key && sort.value.dir ? `${sort.value.key}:${sort.value.dir}` : ''))
  const topSig = computed(() => (opts.topFilterKey ? JSON.stringify(opts.topFilterKey()) : ''))

  // 筛选或顶栏条件变更: 同步归首页并清空已勾选，防不可见行误进批量操作
  watch([filterSig, topSig], () => {
    filterEpoch.value += 1
    page.value = 1
    if (selected.value.length > 0) selected.value = []
    if (zeroCountFacetCols.value.size > 0) zeroCountFacetCols.value = new Set()
  }, { flush: 'sync' })

  // 仅排序变更: 归首页但保留已勾选行
  watch(sortSig, () => {
    page.value = 1
  }, { flush: 'sync' })

  // 若后端字段 ACL 隐藏了正在筛选/排序的列，自动剔除以免继续向后端请求无权列
  if (opts.hiddenColumns) {
    watch(opts.hiddenColumns, (hidden) => {
      if (!hidden.length) return
      const allCols = opts.cols()
      const nextFilters: ColumnFilterMap = { ...colFilters.value }
      let changed = false
      for (const col of allCols) {
        if (!isColHiddenByAcl(hidden, col.key, col.aclFields)) continue
        if (col.key in nextFilters) {
          delete nextFilters[col.key]
          changed = true
        }
        if (sort.value.key === col.key) {
          sort.value = { key: '', dir: '' }
        }
      }
      if (changed) colFilters.value = nextFilters
    })
  }

  async function reload(): Promise<void> {
    const seq = listSeq.next()
    loading.value = true
    loadError.value = ''
    const cleaned = cleanColumnFilterMap(colFilters.value)
    const sortSnapshot: TableSortState = sort.value.key && sort.value.dir
      ? { ...sort.value }
      : { key: '', dir: '' }
    try {
      await opts.loadPage({
        page: page.value,
        pageSize: pageSize.value,
        colFilters: cleaned,
        sort: sortSnapshot,
      })
      if (!listSeq.isLatest(seq)) return
      lastLoadedTotal.value = opts.total()
    } catch (e) {
      if (!listSeq.isLatest(seq)) return
      loadError.value = e instanceof Error && e.message ? e.message : '读取列表失败，请重试'
      opts.onError?.(e)
    } finally {
      if (listSeq.isLatest(seq)) loading.value = false
    }
  }

  watch([page, pageSize, filterSig, sortSig, topSig], () => {
    void reload()
  }, { immediate: opts.immediate ?? false })

  const facetLoader: FacetLoader = async (colKey, keyword, activeFilters): Promise<FacetResult> => {
    const cleanFilters = cleanColumnFilterMap(activeFilters)
    const res = await opts.loadFacets(colKey, keyword, cleanFilters)
    seedLabels(
      colKey,
      res.items.map((item) => [item.value, item.label] as const),
    )

    const selectedVals = cleanFilters[colKey]?.values ?? []
    const items = mergeSelectedConflictOptions(
      res.items,
      selectedVals,
      (v) => resolveLabel(colKey, v),
      keyword,
    )

    if (keyword.trim() === '') {
      const countMap = new Map(res.items.map((item) => [item.value, item.count]))
      const hasZero = selectedVals.some((v) => (countMap.get(v) ?? 0) === 0)
      const prevHasZero = zeroCountFacetCols.value.has(colKey)
      if (hasZero !== prevHasZero) {
        const nextZero = new Set(zeroCountFacetCols.value)
        if (hasZero) nextZero.add(colKey)
        else nextZero.delete(colKey)
        zeroCountFacetCols.value = nextZero
      }
    }

    return {
      items,
      totalDistinct: res.totalDistinct,
      truncated: res.truncated,
    }
  }

  const activeColKeys = computed(() => Object.keys(cleanColumnFilterMap(colFilters.value)))
  const hasActiveColFilters = computed(() =>
    Object.values(colFilters.value).some((f) => isColumnFilterActive(f)))

  const conflictCols = computed<Set<string>>(() => {
    const out = new Set<string>()
    const activeSet = new Set(activeColKeys.value)
    for (const k of zeroCountFacetCols.value) {
      if (activeSet.has(k)) out.add(k)
    }
    if (lastLoadedTotal.value === 0 && activeColKeys.value.length > 0) {
      for (const k of activeColKeys.value) out.add(k)
    }
    return out
  })

  function clearColFilters(): void {
    colFilters.value = {}
  }

  function resetAll(): void {
    colFilters.value = {}
    sort.value = { key: '', dir: '' }
  }

  return {
    page,
    pageSize,
    selected,
    colFilters,
    sort,
    filterEpoch,
    loading,
    loadError,
    visibleCols,
    conflictCols,
    facetLoader,
    hasActiveColFilters,
    reload,
    clearColFilters,
    resetAll,
    seedLabels,
  }
}
