<script setup lang="ts">
// 全员/部门汇报列表: 服务端分页 + 表头单入口合并排序筛选与交叉分面 (ADR 0018 / Ticket 09)。
// 部门/全员可见范围严格由服务端按角色报告子树裁行，表头分面与主列表同范围。
import { computed, shallowRef } from 'vue'
import { Paperclip } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import WorkReportDetailDrawer from '@/components/WorkReportDetailDrawer.vue'
import { useFilterRail, type FilterRailScopeItem } from '@/components/filterRailBridge'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ALL_REPORTS, DEPT_REPORTS, REPORT_VIEWS, loadReportPage, queryReportFacets,
  type ReportSubKey, type WorkReportRow,
} from '@/data/report'
import { toast } from '@/stores/toast'

const props = defineProps<{
  view: Extract<ReportSubKey, 'dept' | 'all'>
  scopes?: FilterRailScopeItem[]
  activeScope?: string | null
  onSelectScope?: (key: string) => void
}>()

const state = computed(() => (props.view === REPORT_VIEWS.all ? ALL_REPORTS : DEPT_REPORTS))
const keyword = shallowRef('')

const detail = shallowRef<WorkReportRow | null>(null)
const detailOpen = shallowRef(false)
function openDetail(row: WorkReportRow): void {
  detail.value = row
  detailOpen.value = true
}

const listActs = (): OaRowAct[] => [{ k: 'view', t: '查看', icon: 'eye' }]
const cols: OaCol<WorkReportRow>[] = [
  { key: 'periodDate', title: '周期', width: 'w-[120px]', strong: true, filterType: 'date', text: (r) => r.periodDate || '—', tdClass: 'whitespace-nowrap', aclFields: ['periodDate'] },
  { key: 'reporterName', title: '提交人', width: 'w-[120px]', filterType: 'enum', text: (r) => r.reporterName || '—', tdClass: 'text-ink-2', aclFields: ['reporterName'] },
  { key: 'departmentName', title: '部门', width: 'w-[140px]', filterType: 'enum', text: (r) => r.departmentName || '—', tdClass: 'text-ink-2', aclFields: ['departmentName'] },
  { key: 'today', title: '今日工作', filterType: 'text', text: (r) => r.today || '—', tdClass: 'max-w-[360px]', aclFields: ['today'] },
  { key: 'receivers', title: '汇报给', width: 'w-[200px]', filterType: 'multi', filterValues: (r) => r.receivers.map((u) => u.name), aclFields: ['receivers'] },
  { key: 'attachments', title: '附件', width: 'w-[90px]', num: true, filterType: 'num', text: (r) => (r.attachments.length ? String(r.attachments.length) : '—'), filterValue: (r) => (r.attachments.length ? r.attachments.length : null), tdClass: 'text-ink-2', aclFields: ['attachments'] },
  { key: 'updatedAt', title: '更新时间', width: 'w-[150px]', filterType: 'date', text: (r) => r.updatedAt || '—', tdClass: 'whitespace-nowrap text-[12.5px] text-ink-2', aclFields: ['updatedAt'] },
  { key: 'acts', title: '操作', type: 'actions', width: 'w-[80px]', acts: listActs },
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
  hasActiveColFilters,
  reload,
  resetAll,
} = useServerTableFilter<WorkReportRow>({
  cols: () => cols,
  total: () => state.value.total,
  hiddenColumns: () => state.value.hiddenColumns,
  topFilterKey: () => [props.view, keyword.value],
  initialPageSize: 20,
  immediate: true,
  loadPage: (q) => loadReportPage({
    tab: props.view,
    keyword: keyword.value,
    page: q.page,
    size: q.pageSize,
    colFilters: q.colFilters,
    sort: q.sort,
  }),
  loadFacets: (colKey, kw, activeFilters) =>
    queryReportFacets({ tab: props.view, keyword: keyword.value }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取工作汇报失败，请重试', 'err')
  },
})

function onResetAll(): void {
  keyword.value = ''
  resetAll()
}

const hasFilterRail = useFilterRail(computed(() => ({
  scopes: props.scopes,
  activeScope: props.activeScope,
  onSelectScope: props.onSelectScope,
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '提交人 / 今日工作 / 明日计划',
  onUpdateSearch: (v: string) => { keyword.value = v; page.value = 1 },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: onResetAll,
})))

defineExpose({ reload })
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <ListPane
      v-model:page="page"
      v-model:page-size="pageSize"
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      header-filter
      :hide-top-bar="hasFilterRail"
      search-enabled
      search-placeholder="提交人 / 今日工作 / 明日计划"
      :cols="visibleCols"
      :rows="state.rows"
      :total="state.total"
      :conflict-cols="conflictCols"
      :facet-loader="facetLoader"
      :filter-epoch="filterEpoch"
      :has-extra-active="keyword.trim() !== ''"
      :row-key="(r: WorkReportRow) => r.id"
      :row-click="openDetail"
      @reset="onResetAll"
      @act="(_row: WorkReportRow, key: string) => key === 'view' && openDetail(_row)"
    >
      <template #empty>
        <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
          <Paperclip class="h-5 w-5 text-accent" />
        </div>
        <div class="mt-2.5 text-[13px] font-semibold text-ink">
          {{ view === 'all' ? '暂无工作汇报' : '本部门及下级暂无工作汇报' }}
        </div>
        <p
          v-if="view === 'dept'"
          class="mt-1 text-[12px] text-ink-3"
        >
          可见范围按角色配置的部门及下级部门实时计算
        </p>
        <button
          v-if="hasActiveColFilters || keyword.trim() !== ''"
          class="btn sm mt-2"
          type="button"
          @click="onResetAll"
        >
          清空全部筛选
        </button>
      </template>
      <template #cell-today="{ row }">
        <div class="truncate text-ink-2">
          {{ row.today }}
        </div>
        <div
          v-if="row.plan"
          class="truncate text-[12px] text-ink-3"
        >
          明日：{{ row.plan }}
        </div>
      </template>
      <template #cell-receivers="{ row }">
        <div class="flex flex-wrap gap-1">
          <span
            v-for="u in row.receivers"
            :key="u.id"
            class="tag-chip"
          >{{ u.name }}</span>
          <span
            v-if="!row.receivers.length"
            class="text-[12px] text-ink-3"
          >—</span>
        </div>
      </template>
    </ListPane>

    <WorkReportDetailDrawer
      v-model:open="detailOpen"
      :row="detail"
    />
  </div>
</template>