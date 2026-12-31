// 左侧 182px 通用筛选栏桥接：经 provide/inject 将当前活跃页面的数据视角、关键词与列筛选配置注入主框架左侧。
// KeepAlive 下按组件生命周期自动激活与撤除：无筛选配置的页面（看板、详情、未迁移页）不占空位。
// 零 data/ 依赖，供工单 05~21 所有列表页通用复用。
import { computed, provide, type ComputedRef, type InjectionKey, type MaybeRefOrGetter } from 'vue'
import type { OaCol } from '@/components/oaTableTypes'
import { isColumnFilterActive, type ColumnFilterMap, type FacetLoader } from '@/biz/tableFilter'
import { bindBridgeEntry, createBridgeContext, type BridgeContext } from '@/components/layoutBridge'

export interface FilterRailScopeItem {
  key: string
  label: string
  shortLabel?: string
}

export interface FilterRailTarget {
  key: string
  label: string
  shortLabel?: string
  /** 该目标列表专属的可筛选列 */
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  cols?: OaCol<any>[]
  colFilters?: ColumnFilterMap
  conflictCols?: Set<string> | string[]
  facetLoader?: FacetLoader
  priorityCols?: string[]
  onUpdateColFilters?: (next: ColumnFilterMap) => void
  onClearAll?: () => void
}

export interface FilterRailSharedOption {
  value: string
  label: string
}

export interface FilterRailSharedFilter {
  key: string
  label: string
  kind?: 'select' | 'text' | 'date' | 'month' | 'range'
  value: string
  /** kind === 'range' 时的结束值 */
  valueEnd?: string
  placeholderStart?: string
  placeholderEnd?: string
  placeholder?: string
  options?: FilterRailSharedOption[]
  clearable?: boolean
  onUpdate?: (val: string) => void
  onUpdateEnd?: (val: string) => void
}

export interface FilterRailConfig {
  /** 上半区：数据视角选项（为空或未传时不渲染上半区） */
  scopes?: FilterRailScopeItem[]
  /** 当前激活的数据视角 key */
  activeScope?: string | null
  /** 供顶栏收起态紧凑入口显示的数据范围标签（缺省按 activeScope 从 scopes 匹配） */
  scopeLabel?: string
  /** 切换数据视角回调 */
  onSelectScope?: (key: string) => void

  /** 多目标列表分组集合（length > 1 时顶部自动渲染分段切换器） */
  targets?: FilterRailTarget[]
  /** 当前选中的目标列表 key（缺失或无效时回落首项） */
  activeTarget?: string | null
  /** 切换目标列表回调 */
  onSelectTarget?: (key: string) => void
  /** 跨表共享条件 / 看板全局条件分区标题（缺省：有 targets 为「共享条件」，否则「基础筛选」） */
  sharedLabel?: string
  /** 跨表共享条件（同步下发至全部关联列表或看板全局重算） */
  sharedFilters?: FilterRailSharedFilter[]

  /** 下半区：跨列关键词搜索 */
  searchEnabled?: boolean
  search?: string
  searchPlaceholder?: string
  onUpdateSearch?: (val: string) => void

  /** 下半区：与 OaTable 共用的列筛选、交叉分面与冲突状态 */
  // eslint-disable-next-line @typescript-eslint/no-explicit-any
  cols?: OaCol<any>[]
  colFilters?: ColumnFilterMap
  conflictCols?: Set<string> | string[]
  facetLoader?: FacetLoader
  /** 常用筛选项键排序（靠前优先展示） */
  priorityCols?: string[]
  onUpdateColFilters?: (next: ColumnFilterMap) => void
  onClearAll?: () => void
  /** 顶栏收起态紧凑入口显示的生效条件数（缺省按关键词 + 共享条件 + 活跃列筛选数自动计算） */
  activeCount?: number
}

export interface FilterRailContext {
  config: ComputedRef<FilterRailConfig | null>
  scopeLabel: ComputedRef<string>
  activeCount: ComputedRef<number>
  setEntry: (token: symbol, order: number, config: FilterRailConfig | null) => void
  removeEntry: (token: symbol) => void
  nextOrder: () => number
}

const FILTER_RAIL_KEY: InjectionKey<BridgeContext<FilterRailConfig>> = Symbol('filter-rail')

/** 解析多目标列表配置下的当前激活目标（单列表无 targets 时返回 null） */
export function resolveActiveTarget(cfg: FilterRailConfig | null): FilterRailTarget | null {
  if (!cfg?.targets?.length) return null
  if (cfg.activeTarget) {
    const hit = cfg.targets.find((t) => t.key === cfg.activeTarget)
    if (hit) return hit
  }
  return cfg.targets[0] ?? null
}

/** 判定筛选栏是否至少包含一项有效内容（无视角、无搜索框、无共享条件、无任何可筛选列时不渲染占位） */
export function hasFilterRailContent(cfg: FilterRailConfig | null): boolean {
  if (!cfg) return false
  if ((cfg.scopes?.length ?? 0) > 0) return true
  if (cfg.searchEnabled) return true
  if ((cfg.sharedFilters?.length ?? 0) > 0) return true
  if (cfg.targets?.length) {
    if (cfg.targets.length > 1) return true
    return cfg.targets.some((t) => (t.cols ?? []).some((c) => c.filterable !== false && c.type !== 'actions'))
  }
  return (cfg.cols ?? []).some((c) => c.filterable !== false && c.type !== 'actions')
}

/** 统计当前生效的常规筛选条件数（关键词计 1 项 + 每个活跃共享条件计 1 项 + 各目标活跃列计 1 项） */
export function countFilterRailActive(cfg: FilterRailConfig | null): number {
  if (!cfg) return 0
  if (typeof cfg.activeCount === 'number') return cfg.activeCount
  let n = cfg.search && cfg.search.trim() !== '' ? 1 : 0
  if (cfg.sharedFilters?.length) {
    for (const sf of cfg.sharedFilters) {
      if ((sf.value && sf.value.trim() !== '') || (sf.valueEnd && sf.valueEnd.trim() !== '')) n += 1
    }
  }
  if (cfg.targets?.length) {
    for (const t of cfg.targets) {
      if (t.colFilters) {
        for (const f of Object.values(t.colFilters)) {
          if (isColumnFilterActive(f)) n += 1
        }
      }
    }
  } else if (cfg.colFilters) {
    for (const f of Object.values(cfg.colFilters)) {
      if (isColumnFilterActive(f)) n += 1
    }
  }
  return n
}

/** MainLayout 调用：创建筛选栏上下文并 provide 给子树页面 */
export function provideFilterRail(): FilterRailContext {
  const base = createBridgeContext<FilterRailConfig>()

  const scopeLabel = computed<string>(() => {
    const cfg = base.value.value
    if (!cfg) return ''
    if (cfg.scopeLabel) return cfg.scopeLabel
    if (cfg.scopes?.length && cfg.activeScope) {
      const hit = cfg.scopes.find((s) => s.key === cfg.activeScope)
      if (hit) return hit.shortLabel ?? hit.label
    }
    return ''
  })

  const activeCount = computed<number>(() => countFilterRailActive(base.value.value))

  provide(FILTER_RAIL_KEY, base)
  return {
    config: base.value,
    scopeLabel,
    activeCount,
    setEntry: base.setEntry,
    removeEntry: base.removeEntry,
    nextOrder: base.nextOrder,
  }
}

/** 业务页面调用：注册当前页面的左侧筛选栏配置（无 MainLayout 上下文时静默降级并返回 false） */
export function useFilterRail(source: MaybeRefOrGetter<FilterRailConfig | null>): boolean {
  return bindBridgeEntry(FILTER_RAIL_KEY, source, 'filter-rail-entry')
}
