<script setup lang="ts">
// 待我审批 (员工中心 › 审批 › 待我审批): 服务端分页 + 表头合并排序筛选 + 交叉分面懒加载 + 极简顶栏搜索。
// 行动作与详情抽屉复用 ApprovalDetailDrawer (can-review 出批单区, 写后 refreshAfterWrite 自闭环)。
import { computed, shallowRef } from 'vue'
import ApprovalDetailDrawer from '@/components/ApprovalDetailDrawer.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useFilterRail, type FilterRailScopeItem } from '@/components/filterRailBridge'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  APPROVAL_TODO, dateRangeText, formTypeFilterLabel, loadTodoPage,
  queryApprovalTodoFacets, type ApprovalRow,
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

function openReview(row: ApprovalRow): void {
  detailId.value = row.id
  detailOpen.value = true
}

type TodoRow = ApprovalRow

function todoIdOf(r: TodoRow): string {
  return r.id
}

const todoCols: OaCol<TodoRow>[] = [
  { key: 'formTypeText', title: '类型', strong: true, filterType: 'enum', filterLabel: formTypeFilterLabel, aclFields: ['formTypeText', 'formType'] },
  { key: 'reason', title: '事由', filterType: 'text', text: (r) => r.reason || '—', tdClass: 'max-w-[320px] truncate', tip: (r) => r.reason, aclFields: ['reason'] },
  { key: 'applicantName', title: '发起人', filterType: 'enum', text: (r) => r.applicantName || '—', aclFields: ['applicantName', 'applicantUserId'] },
  { key: 'dateRange', title: '日期', filterType: 'date', text: dateRangeText, aclFields: ['dateRange', 'startDate', 'endDate'] },
  { key: 'createdAt', title: '提交时间', filterType: 'date', text: (r) => r.createdAt || '—', aclFields: ['createdAt'] },
  { key: 'op', title: '操作', type: 'actions', acts: (): OaRowAct[] => [{ k: 'review', t: '审批处理', icon: 'clipboardCheck', primary: true }] },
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
  seedLabels,
  clearColFilters,
} = useServerTableFilter<TodoRow>({
  cols: () => todoCols,
  total: () => APPROVAL_TODO.total,
  hiddenColumns: () => APPROVAL_TODO.hiddenColumns,
  topFilterKey: () => kw.value,
  initialPageSize: 50,
  immediate: true,
  loadPage: async (q) => {
    await loadTodoPage({
      formType: '',
      status: '',
      kw: kw.value,
      colFilters: q.colFilters,
      sort: q.sort,
      page: q.page,
      size: q.pageSize,
    })
    seedLabels('applicantName', APPROVAL_TODO.rows
      .filter((r) => r.applicantUserId && r.applicantName)
      .map((r) => [r.applicantUserId, r.applicantName] as const))
  },
  loadFacets: (colKey, facetKw, activeFilters) =>
    queryApprovalTodoFacets({ kw: kw.value }, colKey, facetKw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取待我审批失败', 'err')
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
  searchPlaceholder: '搜单号 / 事由 / 发起人…',
  onUpdateSearch: (v: string) => { kw.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: resetFilters,
})))

function onTodoAct(row: TodoRow, key: string): void {
  if (key === 'review') openReview(row)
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
      search-placeholder="搜单号 / 事由 / 发起人…"
      :cols="visibleCols"
      :rows="APPROVAL_TODO.rows"
      :total="APPROVAL_TODO.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="todoIdOf"
      :row-click="openReview"
      empty-text="没有等你做的事"
      @reset="resetFilters"
      @act="onTodoAct"
    >
      <template #cell-op="{ row }">
        <button
          class="btn xs primary"
          type="button"
          data-test="open-review"
          @click.stop="openReview(row)"
        >
          审批处理
        </button>
      </template>
    </ListPane>

    <ApprovalDetailDrawer
      v-model:open="detailOpen"
      :form-id="detailId"
      :can-review="true"
      :can-undo="false"
    />
  </div>
</template>
