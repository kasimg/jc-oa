<script setup lang="ts">
// 基地经营 /base-operating (V451 ticket 01):
// 一级菜单 + 基地切换器 + 实时基地人员花名册（绑定组织节点及下级部门在职人员，不含逐人工资）。
// 严守数据刷新第三定律 (useKeepAliveRefresh) 与 fail-closed 基地访问范围/权限点隔离。
import { computed, shallowRef, watch } from 'vue'
import { Building2, CalendarCheck2, FileSpreadsheet, ListTodo, Receipt, RefreshCw, ShieldAlert, Users, Wallet } from 'lucide-vue-next'
import BaseExpensePanel from '@/components/BaseExpensePanel.vue'
import BaseInternalSettlePanel from '@/components/BaseInternalSettlePanel.vue'
import BaseOperatingLedgerPanel from '@/components/BaseOperatingLedgerPanel.vue'
import BaseOperatingTaskPanel from '@/components/BaseOperatingTaskPanel.vue'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import BaseAttendanceTab from './BaseAttendanceTab.vue'
import BasePayrollTab from './BasePayrollTab.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  BASE_OPERATING_BOOT_TAG,
  OPERATING_BASES,
  OPERATING_ROSTER,
  loadOperatingBases,
  loadOperatingRoster,
  workStatusBadge,
  type OperatingRosterRow,
} from '@/data/baseOperating'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore()
const selectedBaseId = shallowRef('')
const keyword = shallowRef('')
const busy = shallowRef(false)

const canViewRoster = computed(() => auth.hasPoint(PT['baseoperating.view']))
const canViewLedger = computed(() => auth.hasPoint(PT['baseoperating.view']))
const canViewAttendance = computed(() => auth.hasAnyPoint([PT['baseoperating.view'], PT['baseoperating.payroll']]))
const canWriteAttendance = computed(() => auth.hasPoint(PT['baseoperating.payroll']))
const canViewTasks = computed(() => auth.hasAnyPoint([
  PT['baseoperating.view'],
  PT['baseoperating.task'],
]))
const canViewPayroll = computed(() => auth.hasAnyPoint([
  PT['baseoperating.payroll'],
  PT['baseoperating.payconfirm'],
]))
const canViewExpense = computed(() => auth.hasAnyPoint([
  PT['baseoperating.view'],
  PT['baseoperating.expense'],
  PT['baseoperating.payment'],
]))
const hasAnyOperatingPoint = computed(() => auth.hasAnyPoint([
  PT['baseoperating.view'],
  PT['baseoperating.task'],
  PT['baseoperating.expense'],
  PT['baseoperating.payment'],
  PT['baseoperating.payroll'],
  PT['baseoperating.payconfirm'],
]))

const baseOptions = computed(() =>
  OPERATING_BASES.map((b) => ({ v: b.id, t: `${b.baseName}（${b.code}）` })),
)
const selectedBaseName = computed(() =>
  OPERATING_BASES.find((b) => b.id === selectedBaseId.value)?.baseName ?? '',
)

const TABS = computed(() => [
  ...(canViewRoster.value ? [{ key: 'roster', label: '基地花名册' }] : []),
  ...(canViewAttendance.value ? [{ key: 'attendance', label: '考勤管理' }] : []),
  ...(canViewTasks.value ? [{ key: 'tasks', label: '基地任务' }] : []),
  ...(canViewTasks.value ? [{ key: 'internalSettle', label: '内部结算' }] : []),
  ...(canViewPayroll.value ? [{ key: 'payroll', label: '基地薪酬' }] : []),
  ...(canViewExpense.value ? [{ key: 'expense', label: '基地支出' }] : []),
  ...(canViewLedger.value ? [{ key: 'ledger', label: '经营台账' }] : []),
])
const activeTab = shallowRef('roster')
watch(TABS, (tabs) => {
  if (tabs.length && !tabs.some((t) => t.key === activeTab.value)) {
    activeTab.value = tabs[0]?.key ?? 'roster'
  }
}, { immediate: true })

const page = shallowRef(1)
const pageSize = shallowRef(20)

const rosterBase = computed(() => {
  const q = keyword.value.trim()
  if (!q) return OPERATING_ROSTER
  return OPERATING_ROSTER.filter((r) =>
    r.empNo.includes(q) || r.empName.includes(q) || r.deptName.includes(q) || r.positionName.includes(q))
})

const rosterCols: OaCol<OperatingRosterRow>[] = [
  { key: 'empNo', title: '工号', width: 'w-[120px]', filterType: 'text', tdClass: 'font-mono text-[12.5px] text-ink-2', text: (r) => r.empNo || '—' },
  { key: 'empName', title: '姓名', width: 'w-[130px]', strong: true, filterType: 'enum' },
  { key: 'deptName', title: '所属部门', width: 'w-[180px]', filterType: 'enum', text: (r) => r.deptName || '—' },
  { key: 'positionName', title: '岗位', width: 'w-[140px]', filterType: 'enum', text: (r) => r.positionName || '—' },
  {
    key: 'workStatus',
    title: '在职状态',
    width: 'w-[100px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => r.workStatusText,
    text: (r) => r.workStatusText,
    tone: (r) => workStatusBadge(r.workStatus),
  },
  { key: 'hireDate', title: '入职日期', width: 'w-[120px]', filterType: 'date', tdClass: 'tabular-nums text-ink-2', text: (r) => r.hireDate || '—' },
  {
    key: 'hasAccount',
    title: '系统账号',
    width: 'w-[110px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => (r.hasAccount ? '已开通' : '未开通'),
    text: (r) => (r.hasAccount ? '已开通' : '未开通'),
    tone: (r) => (r.hasAccount ? 'up' : 'mute'),
  },
]

const rosterFilter = useTableHeaderFilter<OperatingRosterRow>(() => rosterBase.value, () => rosterCols)

async function reloadRoster(): Promise<void> {
  if (!selectedBaseId.value || !canViewRoster.value) {
    OPERATING_ROSTER.splice(0, OPERATING_ROSTER.length)
    return
  }
  await loadOperatingRoster(selectedBaseId.value).catch(() => {})
}

async function reload(): Promise<void> {
  if (busy.value || !hasAnyOperatingPoint.value) return
  busy.value = true
  await loadOperatingBases()
  if (!OPERATING_BASES.some((b) => b.id === selectedBaseId.value)) {
    selectedBaseId.value = OPERATING_BASES[0]?.id ?? ''
  }
  if (canViewRoster.value && activeTab.value === 'roster') {
    await reloadRoster()
  }
  busy.value = false
}

function onSelectBase(nextId: string): void {
  selectedBaseId.value = nextId
  page.value = 1
  if (canViewRoster.value && activeTab.value === 'roster') {
    void reloadRoster()
  }
}

function onSelectTab(nextTab: string): void {
  activeTab.value = nextTab
  if (nextTab === 'roster' && canViewRoster.value) {
    void reloadRoster()
  }
}

function clearFilters(): void {
  keyword.value = ''
  rosterFilter.clearColFilters()
  page.value = 1
}

const TAB_RAIL_META: Record<string, { shortLabel: string; icon: typeof Users }> = {
  roster: { shortLabel: '花名册', icon: Users },
  attendance: { shortLabel: '考勤', icon: CalendarCheck2 },
  tasks: { shortLabel: '任务', icon: ListTodo },
  internalSettle: { shortLabel: '内结', icon: FileSpreadsheet },
  payroll: { shortLabel: '薪酬', icon: Wallet },
  expense: { shortLabel: '支出', icon: Receipt },
  ledger: { shortLabel: '台账', icon: Building2 },
}

const hasSubTabsRail = useSubTabs(computed(() => TABS.value.map((t) => ({
  name: `base-operating:${t.key}`,
  title: t.label,
  shortLabel: TAB_RAIL_META[t.key]?.shortLabel ?? t.label.slice(0, 4),
  icon: TAB_RAIL_META[t.key]?.icon,
  active: activeTab.value === t.key,
  onSelect: () => onSelectTab(t.key),
}))))

const hasFilterRail = useFilterRail(computed<FilterRailConfig | null>(() => (
  activeTab.value === 'roster' && canViewRoster.value
    ? {
      searchEnabled: true,
      search: keyword.value,
      searchPlaceholder: '搜工号 / 姓名 / 部门 / 岗位…',
      onUpdateSearch: (v) => { keyword.value = v; page.value = 1 },
      cols: rosterCols,
      colFilters: rosterFilter.colFilters.value,
      conflictCols: rosterFilter.conflictCols.value,
      facetLoader: rosterFilter.facetLoader,
      priorityCols: ['deptName', 'workStatus', 'hasAccount'],
      onUpdateColFilters: (next) => { rosterFilter.colFilters.value = next; page.value = 1 },
      onClearAll: clearFilters,
    }
    : null
)))

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => (
  hasAnyOperatingPoint.value
    ? [{
      id: 'base-operating-refresh',
      label: '刷新',
      icon: RefreshCw,
      disabled: busy.value,
      loading: busy.value,
      onClick: () => { void reload() },
    }]
    : []
)))

useKeepAliveRefresh(() => {
  void reload()
})
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="基地经营">
      <div
        v-if="OPERATING_BASES.length"
        class="flex items-center gap-2"
      >
        <Building2 class="h-4 w-4 text-ink-3" />
        <OaSelect
          :model-value="selectedBaseId"
          class="w-[220px]"
          size="md"
          placeholder="选择基地"
          :options="baseOptions"
          @update:model-value="onSelectBase"
        />
      </div>
      <button
        v-if="hasAnyOperatingPoint && !hasTopbarActions"
        class="btn"
        :disabled="busy"
        @click="reload"
      >
        <RefreshCw
          class="h-4 w-4"
          :class="busy ? 'animate-spin' : ''"
        />刷新
      </button>
    </PageHeader>

    <DataLoadBanner
      :tag="BASE_OPERATING_BOOT_TAG"
      :retry="reload"
    />

    <div
      v-if="!hasAnyOperatingPoint"
      class="card card-pad mt-2 flex min-h-0 flex-col items-center text-center"
    >
      <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-down-soft">
        <ShieldAlert class="h-5 w-5 text-down" />
      </div>
      <div class="mt-3 text-[15px] font-semibold text-ink">
        未获得基地经营功能权限
      </div>
      <p class="mt-1 text-[12.5px] text-ink-3">
        当前账号尚未获授基地经营功能权限
      </p>
    </div>

    <div
      v-else-if="!busy && !OPERATING_BASES.length"
      class="card card-pad mt-2 flex min-h-0 flex-col items-center text-center"
    >
      <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-warn-soft">
        <Building2 class="h-5 w-5 text-warn" />
      </div>
      <div class="mt-3 text-[15px] font-semibold text-ink">
        暂无可访问的已启用基地
      </div>
      <p class="mt-1 text-[12.5px] text-ink-3">
        当前账号名下尚无已启用基地经营核算且有权访问的基地
      </p>
    </div>

    <OptionalPageTabs
      v-else-if="TABS.length"
      :enabled="!hasSubTabsRail"
      wrapper-class="flex min-h-0 flex-1 flex-col gap-4"
      :tabs="TABS"
      :active="activeTab"
      bounded
      @select="onSelectTab"
    >
      <BaseAttendanceTab
        v-if="activeTab === 'attendance' && canViewAttendance"
        :base-id="selectedBaseId"
        :can-write="canWriteAttendance"
      />
      <BasePayrollTab
        v-if="activeTab === 'payroll' && canViewPayroll"
        :base-id="selectedBaseId"
      />
      <ListPane
        v-if="activeTab === 'roster' && canViewRoster"
        v-model:search="keyword"
        v-model:page="page"
        v-model:page-size="pageSize"
        v-model:col-filters="rosterFilter.colFilters.value"
        :hide-top-bar="hasFilterRail"
        header-filter
        search-enabled
        search-placeholder="搜工号 / 姓名 / 部门 / 岗位…"
        :cols="rosterCols"
        :rows="rosterBase"
        :row-key="(r: OperatingRosterRow) => r.empId"
        empty-text="当前基地绑定组织下暂无在职基地人员"
        @reset="clearFilters"
      >
        <template #empty>
          <template v-if="!busy">
            <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
              <Users class="h-5 w-5 text-accent" />
            </div>
            <div class="mt-2.5 text-[13px] font-semibold text-ink">
              暂无在职基地人员
            </div>
            <p class="mt-1 text-[12px] text-ink-3">
              花名册实时读取该基地绑定组织节点及下级部门的在职人员（不含已离职）
            </p>
          </template>
        </template>
      </ListPane>
      <BaseOperatingTaskPanel
        v-if="activeTab === 'tasks' && canViewTasks"
        :base-id="selectedBaseId"
      />
      <BaseInternalSettlePanel
        v-if="activeTab === 'internalSettle' && canViewTasks"
        :base-id="selectedBaseId"
      />
      <BaseExpensePanel
        v-if="activeTab === 'expense' && canViewExpense"
        :base-id="selectedBaseId"
        :base-name="selectedBaseName"
      />
      <BaseOperatingLedgerPanel
        v-if="activeTab === 'ledger' && canViewLedger"
        :base-id="selectedBaseId"
      />
    </OptionalPageTabs>

    <div
      v-else
      class="card card-pad mt-2 flex min-h-0 flex-col items-center text-center"
    >
      <div class="mx-auto grid h-11 w-11 place-items-center rounded-[9px] bg-accent-soft">
        <ShieldAlert class="h-5 w-5 text-accent" />
      </div>
      <div class="mt-3 text-[15px] font-semibold text-ink">
        当前账号未授予基地经营查看与花名册权限
      </div>
      <p class="mt-1 text-[12.5px] text-ink-3">
        仅持有专项业务权限（如财务付款或薪酬发放确认）时，不开放基地人员花名册查看
      </p>
    </div>
  </div>
</template>
