<script setup lang="ts">
// 我发起的 (员工中心 › 审批 › 我发起的): 服务端分页 + 表头合并排序筛选 + 交叉分面懒加载 + 极简顶栏搜索。
// 高基数单号/事由列支持前 200 项懒加载与按包含文本筛选; 详情轨迹复用 ApprovalDetailDrawer。
import { computed, shallowRef } from 'vue'
import ApprovalDetailDrawer from '@/components/ApprovalDetailDrawer.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useFilterRail, type FilterRailScopeItem } from '@/components/filterRailBridge'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  APPROVAL_MINE, approvalStatusLabel, dateRangeText, formTypeFilterLabel,
  loadMinePage, queryApprovalMineFacets, statusBadge, type ApprovalRow,
} from '@/data/approval'
import { toast } from '@/stores/toast'

const props = defineProps<{
  scopes?: FilterRailScopeItem[]
  activeScope?: string | null
  onSelectScope?: (key: string) => void
}>()

const kw = shallowRef('')
const detailId = shallowRef('')
const detailOpen = shallowRef(false)

function openTrace(row: ApprovalRow): void {
  detailId.value = row.id
  detailOpen.value = true
}

type MineRow = ApprovalRow

function mineIdOf(r: MineRow): string {
  return r.id
}

const mineCols: OaCol<MineRow>[] = [
  { key: 'id', title: '单号', strong: true, filterType: 'text', aclFields: ['id'] },
  { key: 'formTypeText', title: '类型', filterType: 'enum', filterLabel: formTypeFilterLabel, aclFields: ['formTypeText', 'formType'] },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', filterLabel: approvalStatusLabel, text: (r) => r.statusText, tone: (r) => statusBadge(r.status), aclFields: ['status', 'statusText'] },
  { key: 'reason', title: '事由', filterType: 'text', text: (r) => r.reason || '—', tdClass: 'max-w-[320px] truncate', tip: (r) => r.reason, aclFields: ['reason'] },
  { key: 'dateRange', title: '起止', filterType: 'date', text: dateRangeText, aclFields: ['dateRange', 'startDate', 'endDate'] },
  { key: 'createdAt', title: '提交时间', filterType: 'date', text: (r) => r.createdAt || '—', aclFields: ['createdAt'] },
  { key: 'op', title: '操作', type: 'actions', acts: (): OaRowAct[] => [{ k: 'trace', t: '详情轨迹', icon: 'eye' }] },
]

const {
  page,
  pageSize,
  colFilters,
  sort,
  filterEpoch,
  visibleCols,
  conflictCols,
  facetLoader,
  clearColFilters,
} = useServerTableFilter<MineRow>({
  cols: () => mineCols,
  total: () => APPROVAL_MINE.total,
  hiddenColumns: () => APPROVAL_MINE.hiddenColumns,
  topFilterKey: () => kw.value,
  initialPageSize: 50,
  immediate: true,
  loadPage: async (q) => {
    await loadMinePage({
      formType: '',
      status: '',
      kw: kw.value,
      colFilters: q.colFilters,
      sort: q.sort,
      page: q.page,
      size: q.pageSize,
    })
  },
  loadFacets: (colKey, facetKw, activeFilters) =>
    queryApprovalMineFacets({ kw: kw.value }, colKey, facetKw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取我的申请失败', 'err')
  },
})

function resetFilters(): void {
  kw.value = ''
  clearColFilters()
}

const hasFilterRail = useFilterRail(computed(() => ({
  scopes: props.scopes,
  activeScope: props.activeScope,
  onSelectScope: props.onSelectScope,
  searchEnabled: true,
  search: kw.value,
  searchPlaceholder: '搜单号 / 事由…',
  onUpdateSearch: (v: string) => { kw.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilters,
})))

function onMineAct(row: MineRow, key: string): void {
  if (key === 'trace') openTrace(row)
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:search="kw"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      search-enabled
      search-placeholder="搜单号 / 事由…"
      :cols="visibleCols"
      :rows="APPROVAL_MINE.rows"
      :total="APPROVAL_MINE.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="mineIdOf"
      :row-click="openTrace"
      empty-text="还没有发起过申请"
      @reset="resetFilters"
      @act="onMineAct"
    >
      <template #cell-op="{ row }">
        <button
          class="btn xs"
          type="button"
          @click.stop="openTrace(row)"
        >
          详情轨迹
        </button>
      </template>
    </ListPane>

    <ApprovalDetailDrawer
      v-model:open="detailOpen"
      :form-id="detailId"
      :can-review="false"
      :can-undo="true"
    />
  </div>
</template>
