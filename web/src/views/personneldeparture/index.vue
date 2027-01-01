<script setup lang="ts">
// 离职管理 /personneldeparture — 待离职 / 已离职 两页签 (契约照 server com.jc.oa.hros.personnel)
// 待离职吃 GET /leave/on-leave-list (状态 3 + 最近一张待确认离职单: 离职日/类型/原因/司龄);
// 已离职吃 GET /employees?workStatus=4 (行带最近离职单的离职日与类型), 两页签均服务端分页。
// 确认离职走 data/personnel 的 confirmLeaveForEmployee (3 → 4, 先拉详情取待确认单 id),
// 离职日未到被服务端拒 PER-1026 原句上屏; 本页不预拦日期, 口径单源后端。
import { computed, onMounted, ref, watch } from 'vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import type { RailSubTab } from '@/layouts/railLayout'
import ConfirmBox from '@/components/ConfirmBox.vue'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DepartureStatStrip from './DepartureStatStrip.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import PersonnelEmployeeDrawer from '@/components/PersonnelEmployeeDrawer.vue'
import PersonnelDepartureApplyModal from '@/components/PersonnelDepartureApplyModal.vue'
import PersonnelLeaveUpdateModal from '@/components/PersonnelLeaveUpdateModal.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { approvalStatusText, statusBadge } from '@/data/approval'
import {
  LEFT_LIST, ON_LEAVE_LIST, ensureDepartureBoot, loadDepartureStats,
  loadLeftPage, loadOnLeavePage, queryLeftEmployeeFacets, queryOnLeaveFacets, type OnLeaveRow,
} from '@/data/personnelFlows'
import {
  cancelLeaveForEmployee, confirmLeaveForEmployee, type PersonnelRow,
} from '@/data/personnel'
import { readWithToast, submitWithToast } from '@/stores/toast'
import { daysBetween, todayText } from '@/utils/format'

onMounted(() => {
  void ensureDepartureBoot()
})

// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 首挂数据拉取走 onMounted 原路 (boot =
// 待离职首页+统计一把灌), 这里跳过首挂; 再露面按当前页签按现筛选重拉 + 统计换水 (照切签口径)
let departSeen = false
useKeepAliveRefresh(() => {
  if (!departSeen) {
    departSeen = true
    return
  }
  void ensureDepartureBoot()
  void reloadActive()
  void readWithToast(() => loadDepartureStats(), '读取离职统计失败，请重试')
})

const TABS = [
  { key: 'pending', label: '待离职' },
  { key: 'left', label: '已离职' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('pending')

type PendingRow = OnLeaveRow
type LeftRow = (typeof LEFT_LIST.rows)[number]

function rowIdOf(r: PendingRow | LeftRow): string {
  return r.id
}

const pendingCols: OaCol<PendingRow>[] = [
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'empNo', title: '工号', text: (r) => r.empNo || '—', filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.depName || '—', filterType: 'enum' },
  { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'hireDate', title: '入职日期', text: (r) => r.hireDate || '—', filterType: 'date' },
  { key: 'workAge', title: '司龄', text: (r) => r.workAge || '—', filterable: false, sortable: false },
  { key: 'leaveDate', title: '离职日期', filterType: 'date' },
  { key: 'leaveTypeText', title: '离职类型', text: (r) => r.leaveTypeText || '—', filterType: 'enum' },
  { key: 'leaveReason', title: '离职原因', tdClass: 'max-w-[180px] truncate', tip: (r) => (r.leaveReasonDesc ? `${r.leaveReasonText || ''}（${r.leaveReasonDesc}）` : r.leaveReasonText), filterType: 'enum' },
  { key: 'remark', title: '离职备注', text: (r) => r.remark || '—', tdClass: 'max-w-[180px] truncate', tip: (r) => r.remark, filterType: 'text' },
  { key: 'approval', title: '审批状态', filterType: 'enum' },
  {
    key: 'op',
    title: '操作',
    type: 'actions',
    acts: (r): OaRowAct[] => [
      { k: 'confirm', t: '确认离职', icon: 'check', primary: true },
      { k: 'update', t: '调整离职信息', icon: 'pencil', disabled: !r.leaveSlipId },
      { k: 'cancel', t: '取消离职', icon: 'undo' },
    ],
  },
]

const leftCols: OaCol<LeftRow>[] = [
  { key: 'empNo', title: '工号', text: (r) => r.empNo || '—', filterType: 'text' },
  { key: 'empName', title: '姓名', strong: true, filterType: 'text' },
  { key: 'departmentName', title: '部门', text: (r) => r.departmentName || '—', filterType: 'enum' },
  { key: 'positionName', title: '岗位', text: (r) => r.positionName || '—', filterType: 'enum' },
  { key: 'hireDate', title: '入职日期', text: (r) => r.hireDate || '—', filterType: 'date' },
  { key: 'leaveDate', title: '离职日期', text: (r) => r.leaveDate || '—', filterType: 'date' },
  { key: 'leaveTypeText', title: '离职类型', text: (r) => r.leaveTypeText || '—', filterType: 'enum' },
  { key: 'status', title: '状态', type: 'badge', text: (r) => r.workStatusText, tone: () => 'mute', filterType: 'enum' },
  { key: 'op', title: '操作', type: 'actions', acts: (): OaRowAct[] => [{ k: 'detail', t: '详情', icon: 'eye' }] },
]

const pendingKeyword = ref('')
const leftKeyword = ref('')

const pendingTable = useServerTableFilter<PendingRow>({
  cols: () => pendingCols,
  total: () => ON_LEAVE_LIST.total,
  topFilterKey: () => pendingKeyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await readWithToast(
      () => loadOnLeavePage({
        keyword: pendingKeyword.value,
        page: q.page,
        size: q.pageSize,
        colFilters: q.colFilters,
        sort: q.sort,
      }),
      '读取待离职列表失败，请重试',
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryOnLeaveFacets({ keyword: pendingKeyword.value }, colKey, kw, activeFilters),
})

const leftTable = useServerTableFilter<LeftRow>({
  cols: () => leftCols,
  total: () => LEFT_LIST.total,
  topFilterKey: () => leftKeyword.value,
  initialPageSize: 20,
  loadPage: async (q) => {
    await readWithToast(
      () => loadLeftPage({
        keyword: leftKeyword.value,
        page: q.page,
        size: q.pageSize,
        colFilters: q.colFilters,
        sort: q.sort,
      }),
      '读取已离职列表失败，请重试',
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryLeftEmployeeFacets({ keyword: leftKeyword.value }, colKey, kw, activeFilters),
})
leftTable.seedLabels('status', [['4', '已离职']])

/** 分段签清单 (计数走「· N」尾巴, 0 时藏 — 项目详情「结算申请 · 10」同款口径) */
const tabItems = computed(() => TABS.map((t) => {
  const n = t.key === 'pending' ? ON_LEAVE_LIST.total : LEFT_LIST.total
  return { key: t.key, label: n > 0 ? `${t.label} · ${n}` : t.label }
}))

async function reloadActive(): Promise<void> {
  if (tab.value === 'pending') await pendingTable.reload()
  else await leftTable.reload()
}

function clearPendingFilter(): void {
  pendingKeyword.value = ''
  pendingTable.resetAll()
}

function clearLeftFilter(): void {
  leftKeyword.value = ''
  leftTable.resetAll()
}

watch(tab, () => void reloadActive())

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => {
  if (tab.value === 'pending') {
    return {
      searchEnabled: true,
      search: pendingKeyword.value,
      searchPlaceholder: '搜索姓名 / 工号 / 手机…',
      cols: pendingTable.visibleCols.value,
      colFilters: pendingTable.colFilters.value,
      conflictCols: pendingTable.conflictCols.value,
      facetLoader: pendingTable.facetLoader,
      priorityCols: ['departmentName', 'positionName', 'leaveDate', 'leaveTypeText', 'approval'],
      onUpdateColFilters: (next) => { pendingTable.colFilters.value = next },
      onClearAll: clearPendingFilter,
    }
  }
  return {
    searchEnabled: true,
    search: leftKeyword.value,
    searchPlaceholder: '搜索姓名 / 工号 / 手机…',
    cols: leftTable.visibleCols.value,
    colFilters: leftTable.colFilters.value,
    conflictCols: leftTable.conflictCols.value,
    facetLoader: leftTable.facetLoader,
    priorityCols: ['departmentName', 'positionName', 'leaveDate', 'leaveTypeText'],
    onUpdateColFilters: (next) => { leftTable.colFilters.value = next },
    onClearAll: clearLeftFilter,
  }
}))

// ──── 待离职派生 ────

const today = ref(todayText())

function leaveDayText(leaveDate: string): string {
  if (!leaveDate) return '—'
  const days = daysBetween(today.value, leaveDate)
  if (days < 0) return `已到期 ${-days} 天`
  if (days === 0) return '今天'
  return `还有 ${days} 天`
}

function leaveDayClass(leaveDate: string): string {
  if (!leaveDate) return 'text-ink-3'
  const days = daysBetween(today.value, leaveDate)
  if (days < 0) return 'text-down'
  if (days <= 7) return 'text-warn'
  return 'text-ink-2'
}

// ──── 确认离职 ────

const confirmTarget = ref<OnLeaveRow | null>(null)
const confirmBusy = ref(false)

async function confirmLeave(): Promise<void> {
  const row = confirmTarget.value
  if (!row || confirmBusy.value) return
  confirmBusy.value = true
  if (await submitWithToast(() => confirmLeaveForEmployee(row.id), '离职已确认')) {
    confirmTarget.value = null
    await reloadBoth()
  }
  confirmBusy.value = false
}

async function reloadBoth(): Promise<void> {
  await Promise.all([
    pendingTable.reload(),
    leftTable.reload(),
    readWithToast(() => loadDepartureStats(), '读取离职统计失败，请重试'),
  ])
}

// ──── 发起离职 / 调整离职信息 / 取消离职 (形态照目标站 p20~p21) ────

const applyOpen = ref(false)

const updateOpen = ref(false)
const updateTarget = ref<OnLeaveRow | null>(null)

function openUpdate(row: OnLeaveRow): void {
  if (!row.leaveSlipId) return
  updateTarget.value = row
  updateOpen.value = true
}

const cancelTarget = ref<OnLeaveRow | null>(null)
const cancelBusy = ref(false)

async function cancelLeave(): Promise<void> {
  const row = cancelTarget.value
  if (!row || cancelBusy.value) return
  cancelBusy.value = true
  if (await submitWithToast(() => cancelLeaveForEmployee(row.id), '已取消离职')) {
    cancelTarget.value = null
    await reloadBoth()
  }
  cancelBusy.value = false
}

// ──── 列表动作处理 ────

function onPendingAct(row: PendingRow, key: string): void {
  if (key === 'confirm') confirmTarget.value = row
  else if (key === 'update') openUpdate(row)
  else if (key === 'cancel') cancelTarget.value = row
}

function onLeftAct(row: LeftRow, key: string): void {
  if (key === 'detail') openDetail(row)
}

// ──── 已离职详情 ────

const detailOpen = ref(false)
const detailRow = ref<PersonnelRow | null>(null)

function openDetail(row: PersonnelRow): void {
  detailRow.value = row
  detailOpen.value = true
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => [
  { id: 'departure-apply', label: '发起离职', primary: true, onClick: () => { applyOpen.value = true } },
]))
const subTabsInRail = useSubTabs(computed<RailSubTab[]>(() => tabItems.value.map((t) => ({
  name: `personneldeparture:${t.key}`,
  title: t.label,
  shortLabel: t.label.slice(0, 2),
  active: tab.value === t.key,
  onSelect: () => { tab.value = t.key },
}))))
</script>

<template>
  <div class="page-bounded">
    <!-- 中心子页自绘骨架 (两中心退役: TabCenter 对 personnel 退役): 标题 + 中心签 + 页级动作 -->
    <PageHeader
      v-if="!hasTopbarActions"
      title="员工管理"
    >
      <button
        class="btn primary"
        @click="applyOpen = true"
      >
        发起离职
      </button>
    </PageHeader>

    <DataLoadBanner
      tag="personnelDeparture"
      :retry="ensureDepartureBoot"
    />

    <!-- 页签 + 面板槽 (分段签视觉单源 Tabs.vue; 计数卡按所属签归位) -->
    <OptionalPageTabs
      :enabled="!subTabsInRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="tabItems"
      :active="tab"
      bounded
      @select="tab = $event"
    >
      <template v-if="tab === 'pending'">
        <!-- KPI 概览带 (子件 DepartureStatStrip): 与名单表分文件, 看板/概览件与表格壳不再同文件共现 -->
        <DepartureStatStrip :tab="tab" />

        <!-- 待离职列表 (表头筛选 + 极简顶栏) -->
        <ListPane
          v-model:search="pendingKeyword"
          v-model:col-filters="pendingTable.colFilters.value"
          v-model:sort="pendingTable.sort.value"
          v-model:page="pendingTable.page.value"
          v-model:page-size="pendingTable.pageSize.value"
          header-filter
          :hide-top-bar="hasFilterRail"
          :cols="pendingTable.visibleCols.value"
          :rows="ON_LEAVE_LIST.rows"
          :total="ON_LEAVE_LIST.total"
          :facet-loader="pendingTable.facetLoader"
          :conflict-cols="pendingTable.conflictCols.value"
          :filter-epoch="pendingTable.filterEpoch.value"
          :row-key="rowIdOf"
          empty-text="没有待离职员工；对在职员工发起离职后，会带着离职单出现在这里。"
          @reset="clearPendingFilter"
          @act="onPendingAct"
        >
          <template #cell-leaveDate="{ row }">
            <div class="text-ink-2">
              {{ row.leaveDate || '—' }}
            </div>
            <div
              class="text-[11.5px]"
              :class="leaveDayClass(row.leaveDate)"
            >
              {{ leaveDayText(row.leaveDate) }}
            </div>
          </template>
          <template #cell-leaveReason="{ row }">
            {{ row.leaveReasonText || '—' }}
            <span
              v-if="row.leaveReasonDesc && row.leaveReasonDesc !== row.leaveReasonText"
              class="text-ink-3"
            >（{{ row.leaveReasonDesc }}）</span>
          </template>
          <template #cell-approval="{ row }">
            <span
              v-if="row.approvalStatus !== null"
              class="badge"
              :class="statusBadge(row.approvalStatus)"
            >{{ approvalStatusText(row.approvalStatus) }}</span>
            <span
              v-else
              class="text-ink-3"
            >—</span>
          </template>
        </ListPane>
      </template>

      <template v-else-if="tab === 'left'">
        <DepartureStatStrip :tab="tab" />

        <!-- 已离职列表 (表头筛选 + 极简顶栏) -->
        <ListPane
          v-model:search="leftKeyword"
          v-model:col-filters="leftTable.colFilters.value"
          v-model:sort="leftTable.sort.value"
          v-model:page="leftTable.page.value"
          v-model:page-size="leftTable.pageSize.value"
          header-filter
          :hide-top-bar="hasFilterRail"
          :cols="leftTable.visibleCols.value"
          :rows="LEFT_LIST.rows"
          :total="LEFT_LIST.total"
          :facet-loader="leftTable.facetLoader"
          :conflict-cols="leftTable.conflictCols.value"
          :filter-epoch="leftTable.filterEpoch.value"
          :row-key="rowIdOf"
          empty-text="还没有已离职员工。"
          @reset="clearLeftFilter"
          @act="onLeftAct"
        />
      </template>
    </OptionalPageTabs>

    <PersonnelEmployeeDrawer
      v-model:open="detailOpen"
      :row="detailRow"
    />

    <ConfirmBox
      v-if="confirmTarget"
      title="确认离职"
      :consequence="`将确认「${confirmTarget.empName}」的离职单并置为「已离职」（状态 待离职 → 已离职）。`"
      ok-text="确认离职"
      ok-variant="primary"
      :busy="confirmBusy"
      @close="confirmTarget = null"
      @ok="confirmLeave"
    />

    <PersonnelDepartureApplyModal
      v-model:open="applyOpen"
      @done="reloadBoth"
    />

    <PersonnelLeaveUpdateModal
      v-model:open="updateOpen"
      :row="updateTarget"
      @done="reloadBoth"
    />

    <ConfirmBox
      v-if="cancelTarget"
      title="取消离职"
      :consequence="`将取消「${cancelTarget.empName}」的离职申请：待确认离职单置「已撤销」，员工回到发起离职前的状态。`"
      ok-text="取消离职"
      ok-variant="primary"
      :busy="cancelBusy"
      @close="cancelTarget = null"
      @ok="cancelLeave"
    />
  </div>
</template>
