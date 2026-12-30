// 前端全量列表表头合并排序筛选组合式封装 (ADR 0018)
// 零 data/ 依赖、零 Pinia 依赖，供主站与供应商门户共用。
import { computed, ref, shallowRef, watch, type ComputedRef, type Ref } from 'vue'
import {
  computeClientFacets,
  detectClientConflicts,
  filterTableRows,
  isColumnFilterActive,
  sortTableRows,
  type ColumnFilterMap,
  type FacetLoader,
  type FilterableCol,
  type TableSortState,
} from '@/biz/tableFilter'

export interface UseTableHeaderFilterOpts<T> {
  /** 未激活排序时的业务默认序比较器 */
  defaultCompare?: (a: T, b: T) => number
  /** 顶栏上游条件指纹（如全局搜索词、数据集范围、指标卡状态），变化时递增 filterEpoch 触发回首页与清空勾选 */
  topFilterKey?: () => unknown
}

export function useTableHeaderFilter<T>(
  baseRows: () => readonly T[],
  cols: () => readonly FilterableCol<T>[],
  opts: UseTableHeaderFilterOpts<T> = {},
): {
  colFilters: Ref<ColumnFilterMap>
  sort: Ref<TableSortState>
  filteredRows: ComputedRef<T[]>
  conflictCols: ComputedRef<Set<string>>
  facetLoader: FacetLoader
  hasActiveColFilters: ComputedRef<boolean>
  filterEpoch: Ref<number>
  clearColFilters: () => void
  resetAll: () => void
} {
  const colFilters = ref<ColumnFilterMap>({})
  const sort = shallowRef<TableSortState>({ key: '', dir: '' })
  const filterEpoch = shallowRef(0)

  if (opts.topFilterKey) {
    watch(opts.topFilterKey, () => {
      filterEpoch.value += 1
    }, { flush: 'sync', deep: true })
  }

  const filteredRows = computed(() => {
    const filtered = filterTableRows(baseRows(), cols(), colFilters.value)
    return sortTableRows(filtered, cols(), sort.value, opts.defaultCompare)
  })

  const conflictCols = computed(() => detectClientConflicts(baseRows(), cols(), colFilters.value))

  const hasActiveColFilters = computed(() =>
    Object.values(colFilters.value).some((f) => isColumnFilterActive(f)))

  const facetLoader: FacetLoader = (colKey, keyword, activeFilters) =>
    Promise.resolve(computeClientFacets(baseRows(), cols(), colKey, keyword, activeFilters))

  function clearColFilters(): void {
    colFilters.value = {}
  }

  function resetAll(): void {
    colFilters.value = {}
    sort.value = { key: '', dir: '' }
  }

  return {
    colFilters,
    sort,
    filteredRows,
    conflictCols,
    facetLoader,
    hasActiveColFilters,
    filterEpoch,
    clearColFilters,
    resetAll,
  }
}
