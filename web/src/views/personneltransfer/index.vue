<script setup lang="ts">
// 异动记录 /personneltransfer — 入职/转正/调动/离职四页签台账 (形态照目标站 p22~p24)
// 四页签同吃 GET /transfer/ledger?tab= (行形状随页签, 服务端分页 + keyword 模糊姓名/工号);
// 导出按当前页签出同构表头 xlsx (POST /transfer/ledger/export → 受控下载)。
// 「直属上级」为部门负责人派生 (空显「—」); 「数据资产」为行政资产在用计数文案。
// 本页纯台账只读: 办理动作在花名册/转正管理/离职管理页, 详情走员工详情页。
import { computed, onMounted, ref, watch } from 'vue'
import { Download } from 'lucide-vue-next'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import type { OaCol } from '@/components/OaTable.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  LEDGER_LIST, LEDGER_TABS, ensureLedgerBoot, exportLedgerWorkbook,
  loadLedgerPage, queryLedgerFacets,
  type LedgerChangeRow, type LedgerEntryRow, type LedgerFormalRow, type LedgerLeaveRow,
  type LedgerTabKey,
} from '@/data/personnelLedger'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { readWithToast, submitWithToast } from '@/stores/toast'

onMounted(() => {
  void ensureLedgerBoot()
})

const tab = ref<LedgerTabKey>('entry')
const keyword = ref('')
const exportBusy = ref(false)

type Common = { id: string }

function rowIdOf(r: Common): string {
  return r.id
}

const dash = (v: string | null): string => v || '—'

const entryCols: OaCol<LedgerEntryRow>[] = [
  { key: 'employeeName', title: '姓名', strong: true, text: (r) => dash(r.employeeName), filterType: 'text' },
  { key: 'entryDate', title: '确认入职日期', text: (r) => dash(r.entryDate), filterType: 'date' },
  { key: 'departmentName', title: '入职时部门', text: (r) => dash(r.departmentName), filterType: 'enum' },
  { key: 'positionName', title: '入职时职位', text: (r) => dash(r.positionName), filterType: 'enum' },
  { key: 'jobLevelName', title: '入职时职级', text: (r) => dash(r.jobLevelName), filterType: 'enum' },
  { key: 'leaderName', title: '入职时上级', text: (r) => dash(r.leaderName), filterType: 'text' },
  { key: 'operatorName', title: '操作者', text: (r) => dash(r.operatorName), filterType: 'text' },
]

const formalCols: OaCol<LedgerFormalRow>[] = [
  { key: 'employeeName', title: '姓名', strong: true, text: (r) => dash(r.employeeName), filterType: 'text' },
  { key: 'formalDate', title: '转正日期', text: (r) => dash(r.formalDate), filterType: 'date' },
  { key: 'probation', title: '试用期', text: (r) => (r.probationMonths === null ? '—' : `${r.probationMonths} 个月`), filterType: 'num' },
  { key: 'departmentName', title: '转正时部门', text: (r) => dash(r.departmentName), filterType: 'enum' },
  { key: 'positionName', title: '转正时职位', text: (r) => dash(r.positionName), filterType: 'enum' },
  { key: 'jobLevelName', title: '转正时职级', text: (r) => dash(r.jobLevelName), filterType: 'enum' },
  { key: 'leaderName', title: '转正时上级', text: (r) => dash(r.leaderName), filterType: 'text' },
  { key: 'note', title: '转正备注', text: (r) => dash(r.note), filterType: 'text' },
  { key: 'operatorName', title: '操作者', text: (r) => dash(r.operatorName), filterType: 'text' },
]

const changeCols: OaCol<LedgerChangeRow>[] = [
  { key: 'employeeName', title: '姓名', strong: true, text: (r) => dash(r.employeeName), filterType: 'text' },
  { key: 'taskTypeText', title: '调动类型', text: (r) => dash(r.taskTypeText), filterType: 'enum' },
  { key: 'effectiveDate', title: '生效日期', text: (r) => dash(r.effectiveDate), filterType: 'date' },
  { key: 'newDepartmentName', title: '调动后部门', text: (r) => dash(r.newDepartmentName), filterType: 'enum' },
  { key: 'oldDepartmentName', title: '调动前部门', text: (r) => dash(r.oldDepartmentName), filterType: 'enum' },
  { key: 'newPositionName', title: '调动后职位', text: (r) => dash(r.newPositionName), filterType: 'enum' },
  { key: 'oldPositionName', title: '调动前职位', text: (r) => dash(r.oldPositionName), filterType: 'enum' },
  { key: 'newJobLevelName', title: '调动后职级', text: (r) => dash(r.newJobLevelName), filterType: 'enum' },
  { key: 'oldJobLevelName', title: '调动前职级', text: (r) => dash(r.oldJobLevelName), filterType: 'enum' },
  { key: 'newLeaderName', title: '调动后上级', text: (r) => dash(r.newLeaderName), filterType: 'text' },
]

const leaveCols: OaCol<LedgerLeaveRow>[] = [
  { key: 'employeeName', title: '姓名', strong: true, text: (r) => dash(r.employeeName), filterType: 'text' },
  { key: 'leaveDate', title: '离职日期', text: (r) => dash(r.leaveDate), filterType: 'date' },
  { key: 'leaveTypeText', title: '离职类型', text: (r) => dash(r.leaveTypeText), filterType: 'enum' },
  { key: 'leaveReasonText', title: '离职原因', text: (r) => dash(r.leaveReasonText), tdClass: 'max-w-[160px] truncate', tip: (r) => r.leaveReasonText, filterType: 'enum' },
  { key: 'remark', title: '离职备注', text: (r) => dash(r.remark), tdClass: 'max-w-[160px] truncate', tip: (r) => r.remark, filterType: 'text' },
  { key: 'departmentName', title: '离职时部门', text: (r) => dash(r.departmentName), filterType: 'enum' },
  { key: 'positionName', title: '离职时职位', text: (r) => dash(r.positionName), filterType: 'enum' },
  { key: 'jobLevelName', title: '离职时职级', text: (r) => dash(r.jobLevelName), filterType: 'enum' },
  { key: 'leaderName', title: '离职时上级', text: (r) => dash(r.leaderName), filterType: 'text' },
  { key: 'assetText', title: '数据资产', text: (r) => dash(r.assetText), filterable: false, sortable: false },
]

/** 当前页签列/行/空态: 四签互斥共用一对分页状态, ListPane 单壳按签换列与行 */
const activeCols = computed<OaCol<LedgerEntryRow>[] | OaCol<LedgerFormalRow>[] | OaCol<LedgerChangeRow>[] | OaCol<LedgerLeaveRow>[]>(() => {
  if (tab.value === 'entry') return entryCols
  if (tab.value === 'formal') return formalCols
  if (tab.value === 'change') return changeCols
  return leaveCols
})

const {
  page,
  pageSize: size,
  colFilters,
  sort,
  filterEpoch,
  loading: listBusy,
  visibleCols,
  conflictCols,
  facetLoader,
  reload,
  resetAll,
} = useServerTableFilter<LedgerEntryRow | LedgerFormalRow | LedgerChangeRow | LedgerLeaveRow>({
  cols: () => activeCols.value as OaCol<LedgerEntryRow | LedgerFormalRow | LedgerChangeRow | LedgerLeaveRow>[],
  total: () => LEDGER_LIST.total,
  topFilterKey: () => [tab.value, keyword.value],
  initialPageSize: 20,
  loadPage: async (q) => {
    await readWithToast(
      () => loadLedgerPage({
        tab: tab.value,
        keyword: keyword.value,
        page: q.page,
        size: q.pageSize,
        colFilters: q.colFilters,
        sort: q.sort,
      }),
      '读取异动台账失败，请重试',
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryLedgerFacets({ tab: tab.value, keyword: keyword.value }, colKey, kw, activeFilters),
})

// 切换页签时清空列筛选与排序，防止上一页签的列键撞下一签白名单 (TF-1002)
watch(tab, () => {
  colFilters.value = {}
  sort.value = { key: '', dir: '' }
})

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (boot =
// 台账首页一把灌), 这里跳过首挂; 再露面按当前页签按现筛选重拉 (照切签口径)
let ledgerSeen = false
useKeepAliveRefresh(() => {
  if (!ledgerSeen) {
    ledgerSeen = true
    return
  }
  void ensureLedgerBoot()
  void reload()
})

function clearFilter(): void {
  keyword.value = ''
  resetAll()
}

async function exportCurrentTab(): Promise<void> {
  if (exportBusy.value) return
  exportBusy.value = true
  await submitWithToast(
    () => exportLedgerWorkbook(tab.value, keyword.value, colFilters.value, sort.value),
    '异动记录已导出',
  )
  exportBusy.value = false
}

// 行形状随页签 (data 层单列表存联合, 视图按当前页签收窄)
const entryRows = computed(() => (tab.value === 'entry' ? LEDGER_LIST.rows as LedgerEntryRow[] : []))
const formalRows = computed(() => (tab.value === 'formal' ? LEDGER_LIST.rows as LedgerFormalRow[] : []))
const changeRows = computed(() => (tab.value === 'change' ? LEDGER_LIST.rows as LedgerChangeRow[] : []))
const leaveRows = computed(() => (tab.value === 'leave' ? LEDGER_LIST.rows as LedgerLeaveRow[] : []))

const activeRows = computed(() => {
  if (tab.value === 'entry') return entryRows.value
  if (tab.value === 'formal') return formalRows.value
  if (tab.value === 'change') return changeRows.value
  return leaveRows.value
})
const activeEmptyText = computed(() => {
  if (tab.value === 'entry') return '还没有入职记录；员工确认入职后会在这里留下入职时点快照。'
  if (tab.value === 'formal') return '还没有转正记录；办理转正确认后会在这里留下转正时点快照。'
  if (tab.value === 'change') return '还没有调动记录；异动单确认生效后会在这里留下前后对照快照。'
  return '还没有离职记录；离职单确认后会在这里留下离职时点快照与数据资产计数。'
})

useTopbarActions(computed<TopbarActionItem[]>(() => [
  {
    id: 'transfer-export',
    label: exportBusy.value ? '导出中…' : '导出',
    icon: Download,
    primary: true,
    disabled: exportBusy.value || listBusy.value,
    loading: exportBusy.value,
    onClick: () => { void exportCurrentTab() },
  },
]))

const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => LEDGER_TABS.map((t) => ({
  name: `personneltransfer:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))

useFilterRail(computed(() => ({
  scopes: LEDGER_TABS.map((t) => ({ key: t.key, label: t.label, shortLabel: t.label.slice(0, 2) })),
  activeScope: tab.value,
  onSelectScope: (k: string) => { tab.value = k as LedgerTabKey },
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索员工姓名 / 工号',
  onUpdateSearch: (v: string) => { keyword.value = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearFilter,
})))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (两中心退役: TabCenter 对 personnel 退役): 标题 + 中心签 + 页级动作 -->
    <PageHeader title="员工管理" />

    <DataLoadBanner
      tag="personnelTransfer"
      :retry="ensureLedgerBoot"
    />

    <!-- 页签 + 面板槽 (分段签视觉单源 Tabs.vue) -->
    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="LEDGER_TABS"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <!-- 异动台账 (ListPane 一卡两段: 筛选条 + 表格同卡; 四签互斥共用一对分页状态) -->
      <ListPane
        v-model:search="keyword"
        v-model:col-filters="colFilters"
        v-model:sort="sort"
        v-model:page="page"
        v-model:page-size="size"
        header-filter
        hide-top-bar
        :cols="visibleCols"
        :rows="activeRows"
        :total="LEDGER_LIST.total"
        :facet-loader="facetLoader"
        :conflict-cols="conflictCols"
        :filter-epoch="filterEpoch"
        :row-key="rowIdOf"
        :empty-text="activeEmptyText"
        @reset="clearFilter"
      />
    </OptionalPageTabs>
  </div>
</template>
