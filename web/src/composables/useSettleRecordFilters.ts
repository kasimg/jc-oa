// 结算申请列表表头合并排序筛选状态（SettleRecordPanel 专用，照 useSettleBatchOps 分层守 800 行线）：
// 关键词 × 表头列交叉分面 × 项目模式「仅看已申请」切换，子签互切照既有约定重置并回第一页。
import { computed, ref, shallowRef, watch, type ComputedRef, type Ref } from 'vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { canDeleteApplyBatch } from '@/biz/settleDelete'
import type { ApplyBatchRow } from '@/biz/settleBatch'
import { SETTLE_RETURNED } from '@/biz/settle'
import { searchSettleRecords } from '@/biz/settleSearch'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import type { RecordTab } from '@/biz/settleTabs'
import { money } from '@/utils/format'

interface UseSettleRecordFiltersOpts {
  allBatches: ComputedRef<ApplyBatchRow[]>
  projects: readonly { id: string, name: string }[]
  projectId: () => string | undefined
  isProjectMode: () => boolean
  recordTab: Ref<RecordTab>
  page: Ref<number>
  selectedKeys: Ref<string[]>
  projName: (id: string) => string
  holds: (point: string) => boolean
  bills: Parameters<typeof canDeleteApplyBatch>[2]
}

export function useSettleRecordFilters(opts: UseSettleRecordFiltersOpts) {
  const keyword = ref('')
  const onlyApplied = shallowRef(true)

  const baseBatches = computed<ApplyBatchRow[]>(() => {
    let rows = opts.allBatches.value
    if (opts.isProjectMode() && onlyApplied.value) {
      rows = rows.filter((b) => b.rows.some((a) => a.state !== APPLY_STATES.draft && a.state !== SETTLE_RETURNED))
    }
    return searchSettleRecords(rows, keyword.value, opts.projects)
  })

  const applyCols = computed<OaCol<ApplyBatchRow>[]>(() => {
    const cols: OaCol<ApplyBatchRow>[] = []
    if (!opts.isProjectMode()) {
      cols.push({
        key: 'proj',
        title: '项目',
        filterType: 'enum',
        filterValue: (b) => opts.projName(b.rows[0]?.proj ?? '') || (b.rows[0]?.proj ?? ''),
        sortValue: (b) => opts.projName(b.rows[0]?.proj ?? ''),
      })
    }
    cols.push(
      {
        key: 'sup',
        title: '供应商',
        filterType: 'multi',
        text: (b) => (b.sups.length > 1 ? `${b.sups.length} 家` : (b.sups[0] ?? '')),
        filterValues: (b) => b.sups,
        sortValue: (b) => b.sups.join('、'),
      },
      {
        key: 'month',
        title: '结算周期',
        width: 'w-[110px]',
        filterType: 'multi',
        text: (b) => b.months.join('、'),
        filterValues: (b) => b.months,
        sortValue: (b) => b.months.join('、'),
      },
      {
        key: 'payMonth',
        title: '付款月份',
        width: 'w-[110px]',
        filterType: 'multi',
        text: (b) => b.payMonths.join('、'),
        filterValues: (b) => b.payMonths,
        sortValue: (b) => b.payMonths.join('、'),
      },
      {
        key: 'total',
        title: '金额合计（元）',
        num: true,
        width: 'w-[130px]',
        strong: true,
        filterType: 'num',
        text: (b) => money(b.total),
        filterValue: (b) => b.total,
        sortValue: (b) => b.total,
      },
      { key: 'pm', title: '发起人', width: 'w-[86px]', filterType: 'enum', filterValue: (b) => b.pm, sortValue: (b) => b.pm },
      {
        key: 'state',
        title: '状态',
        width: 'w-[128px]',
        filterType: 'enum',
        filterValue: (b) => b.state || '批内状态不一致',
        sortValue: (b) => b.state || '批内状态不一致',
      },
      {
        key: 'op',
        title: '操作',
        width: 'w-[110px]',
        type: 'actions',
        acts: (b) => {
          const acts: OaRowAct[] = [{ k: 'detail', t: '明细', icon: 'eye' }]
          if (canDeleteApplyBatch(b, opts.holds, opts.bills)) acts.push({ k: 'del', t: '删除', icon: 'trash', danger: true })
          return acts
        },
      },
    )
    return cols
  })

  const {
    colFilters,
    sort,
    filteredRows: filtered,
    conflictCols,
    facetLoader,
    hasActiveColFilters,
    filterEpoch,
    clearColFilters,
    resetAll,
  } = useTableHeaderFilter(() => baseBatches.value, () => applyCols.value, {
    topFilterKey: () => [keyword.value, opts.recordTab.value, opts.projectId(), onlyApplied.value],
  })

  const emptyText = computed(() => {
    if (opts.isProjectMode()) {
      return hasActiveColFilters.value || keyword.value.trim() ? '没有符合条件的结算申请' : '还没有结算申请'
    }
    if (keyword.value.trim() || hasActiveColFilters.value) return '没有符合条件的结算申请'
    if (opts.recordTab.value === 'mine') return '还没有你发起的结算申请'
    if (opts.recordTab.value === 'pending') return '没有轮到你处理的结算申请'
    if (opts.recordTab.value === 'biz') return '还没有你负责的商务结算申请'
    return '还没有结算申请'
  })

  function resetFilters(): void {
    keyword.value = ''
    clearColFilters()
  }

  // 结算记录内部视角子签互切照既有约定重置筛选/排序/勾选并回第一页
  watch(opts.recordTab, () => {
    keyword.value = ''
    resetAll()
    opts.page.value = 1
    opts.selectedKeys.value = []
  })

  return {
    keyword,
    onlyApplied,
    applyCols,
    colFilters,
    sort,
    filtered,
    conflictCols,
    facetLoader,
    filterEpoch,
    emptyText,
    resetFilters,
  }
}
