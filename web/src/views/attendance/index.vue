<script setup lang="ts">
// 考勤统计 /attendance — 管理侧 (契约照 server com.jc.oa.hros.attendance; 刀1 拆分后只剩统计两页签)
// 「打卡与日结」按员工/日期区间查 GET /api/attendance/punches|dailies, 日汇总六档状态徽标配色,
// 单人区间重算 (ATT-1030~1033 拒因上屏) 与模拟补录打卡 (ATT-1020 同刻重复拒, 班段 1~3 ATT-1051);
// 「月报」见 AttendanceMonthlyPanel (月报表 + 单人/全组重算 + 单人明细抽屉, 吃 /monthlies|monthly)。
// 配置面拆去 /attendanceconfig (班次/考勤组/打卡方式/节假日), 假期余额拆去 /attendanceleave。
// 写动作全走 coding-write-modal 钦定壳 + submitWithToast, ATT-1xxx 后端原句 toast 上屏
// (data 层只抛异常, 视图不手写 try/catch toast); 按钮不做前端权限显隐 (红线 G 划界, 照 org/personnel/approval)。
// 列表走 OaTable/ListPane 统一壳 (列表控件统一刀 2026-11-09 刀1 样板): 页根 page-bounded 视口帽,
// 两表各自区内滚, 动作钮住列表上方紧凑钮行、业务钮不进筛选行; 两表均走服务端分页, 档位跟公共 TablePager。
import { computed, reactive, ref } from 'vue'
import { Plus, RefreshCw } from 'lucide-vue-next'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import PageHeader from '@/components/PageHeader.vue'
import type { OaCol } from '@/components/OaTable.vue'
import AttendancePunchModal from '@/components/AttendancePunchModal.vue'
import AttendanceMonthlyPanel from '@/components/AttendanceMonthlyPanel.vue'
import AttendanceMatrixPanel from '@/components/AttendanceMatrixPanel.vue'
import ReportSettlePanel from '@/components/ReportSettlePanel.vue'
import OaDateField from '@/components/OaDateField.vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ATT_DAILIES, ATT_EMPLOYEES, ATT_PUNCHES,
  dailyStatusBadge, ensureAttendanceBoot, loadAttendanceDailies,
  loadAttendanceEmployees, loadAttendancePunches, punchTypeBadge, recalcAttendanceDaily,
  type AttendanceDailyRow, type AttendancePunchRow,
} from '@/data/attendance'
import {
  dailyStatusLabel,
  punchTypeLabel,
  queryAttendanceDailyFacets,
  queryAttendancePunchFacets,
} from '@/data/attendanceHeaderFilter'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'

const auth = useAuthStore()

const TABS = [
  { key: 'punch', label: '打卡与日结' },
  { key: 'monthly', label: '月报' },
  { key: 'matrix', label: '人×日矩阵' },
  { key: 'settle', label: '日报结算' },
] as const
type TabKey = typeof TABS[number]['key']
const tab = ref<TabKey>('punch')
/** 日报结算签按查看点显隐 (无点不渲染, 真闸在后端 REPORT-1019) */
const visibleTabs = computed(() => TABS.filter((t) => t.key !== 'settle'
  || auth.hasPoint(PT['report.settle.view'])))
/** 月报面板重挂键: 露面刷新时翻一位, 面板随 :key 重挂 → onMounted 现拉 */
const monthlyEpoch = ref(0)
/** 日报结算面板重挂键 (同上) */
const settleEpoch = ref(0)

// ──── 页签 1: 打卡与日结 (共享日期区间 + 表头多列筛选) ────

const range = reactive({ from: '', to: '' })
const recalcBusy = ref(false)

const employeeNameById = computed(() => {
  const map = new Map<string, string>()
  for (const e of ATT_EMPLOYEES) map.set(e.id, e.name)
  return map
})

/** 员工列: 行内姓名优先, 缺了回落员工台账, 再缺显 id */
function empName(name: string, id: string): string {
  return name || employeeNameById.value.get(id) || id
}

/** 迟到/早退合并显示: 都为 0 → '—' */
function lateEarlyText(r: AttendanceDailyRow): string {
  const parts = [
    r.lateMinutes > 0 ? `迟到 ${r.lateMinutes} 分` : '',
    r.earlyMinutes > 0 ? `早退 ${r.earlyMinutes} 分` : '',
  ].filter(Boolean)
  return parts.length ? parts.join(' ') : '—'
}

function rowIdOf(r: { id: string }): string {
  return r.id
}

const dailyCols: OaCol<AttendanceDailyRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'enum', filterValue: (r) => r.employeeId, text: (r) => empName(r.employeeName, r.employeeId) },
  { key: 'workDate', title: '归属日', filterType: 'date' },
  { key: 'groupName', title: '考勤组', filterType: 'enum', filterValue: (r) => r.groupId, text: (r) => r.groupName || '—' },
  { key: 'statusText', title: '状态', type: 'badge', filterType: 'enum', filterValue: (r) => String(r.status), filterLabel: dailyStatusLabel, tone: (r) => dailyStatusBadge(r.status) },
  { key: 'lateEarly', title: '迟到/早退', filterType: 'text', text: lateEarlyText },
  { key: 'punchSpan', title: '首末卡', filterType: 'text', text: (r) => `${r.firstPunchAt || '—'} / ${r.lastPunchAt || '—'}` },
]

const dailyFilter = useServerTableFilter<AttendanceDailyRow>({
  cols: () => dailyCols,
  total: () => ATT_DAILIES.total,
  topFilterKey: () => [range.from, range.to],
  immediate: false,
  loadPage: async (q) => {
    await loadAttendanceDailies({
      from: range.from,
      to: range.to,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    dailyFilter.seedLabels(
      'employeeName',
      ATT_DAILIES.rows
        .filter((r) => r.employeeId)
        .map((r) => [r.employeeId, empName(r.employeeName, r.employeeId)] as const),
    )
    dailyFilter.seedLabels(
      'groupName',
      ATT_DAILIES.rows
        .filter((r) => r.groupId && r.groupName)
        .map((r) => [r.groupId, r.groupName] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryAttendanceDailyFacets({ from: range.from, to: range.to }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取日汇总失败，请重试', 'err')
  },
})

const punchCols: OaCol<AttendancePunchRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'enum', filterValue: (r) => r.employeeId, text: (r) => empName(r.employeeName, r.employeeId) },
  { key: 'workDate', title: '归属日', filterType: 'date' },
  { key: 'punchTypeText', title: '类型', type: 'badge', filterType: 'enum', filterValue: (r) => String(r.punchType), filterLabel: punchTypeLabel, tone: (r) => punchTypeBadge(r.punchType) },
  { key: 'punchedAt', title: '打卡时刻', filterType: 'date' },
]

const punchFilter = useServerTableFilter<AttendancePunchRow>({
  cols: () => punchCols,
  total: () => ATT_PUNCHES.total,
  topFilterKey: () => [range.from, range.to],
  immediate: false,
  loadPage: async (q) => {
    await loadAttendancePunches({
      from: range.from,
      to: range.to,
      page: q.page,
      size: q.pageSize,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    punchFilter.seedLabels(
      'employeeName',
      ATT_PUNCHES.rows
        .filter((r) => r.employeeId)
        .map((r) => [r.employeeId, empName(r.employeeName, r.employeeId)] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryAttendancePunchFacets({ from: range.from, to: range.to }, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取打卡流水失败，请重试', 'err')
  },
})

/** 当日汇总或打卡流水只筛选单人时，供顶部「单人日结重算 / 模拟补卡」预填员工 */
const selectedEmployeeId = computed(() => {
  const dailyPicked = dailyFilter.colFilters.value.employeeName?.values
  if (dailyPicked && dailyPicked.length === 1) return dailyPicked[0] ?? ''
  const punchPicked = punchFilter.colFilters.value.employeeName?.values
  return punchPicked && punchPicked.length === 1 ? (punchPicked[0] ?? '') : ''
})

async function refreshPunchTab(): Promise<void> {
  await Promise.all([dailyFilter.reload(), punchFilter.reload()])
}

function clearDateRange(): void {
  range.from = ''
  range.to = ''
}

// KeepAlive 露面统一刷新 (含首启, 数据拉取只走 onActivated 不写 onMounted):
useKeepAliveRefresh(() => {
  void ensureAttendanceBoot()
  if (ATT_EMPLOYEES.length) void loadAttendanceEmployees().catch(() => {})
  if (tab.value === 'punch') {
    void refreshPunchTab()
  } else if (tab.value === 'monthly') {
    monthlyEpoch.value++
  } else if (tab.value === 'settle') {
    settleEpoch.value++
  }
})

/** 单人区间重算: 拒因 (未挂组 ATT-1033 / 区间闸等) 经 submitWithToast 原句上屏, 成功后双表重拉 */
async function recalc(): Promise<void> {
  if (recalcBusy.value || !selectedEmployeeId.value) return
  recalcBusy.value = true
  if (await submitWithToast(
    () => recalcAttendanceDaily({ employeeId: selectedEmployeeId.value, startDate: range.from, endDate: range.to }),
    '日结已重算',
  )) {
    await refreshPunchTab()
  }
  recalcBusy.value = false
}

const punchOpen = ref(false)
const punchEmployeeId = ref('')
function openPunch(): void {
  punchEmployeeId.value = selectedEmployeeId.value
  punchOpen.value = true
}

/** 切到「打卡与日结」签即按当前筛选重拉最新 (月报签随 v-else-if 重挂自拉, 不在此管) */
function switchTab(next: TabKey): void {
  tab.value = next
  if (next === 'punch') {
    void refreshPunchTab()
  }
}

useTopbarActions(computed<TopbarActionItem[]>(() => {
  if (tab.value !== 'punch') return []
  return [
    {
      id: 'recalc',
      label: recalcBusy.value ? '重算中…' : '单人日结重算',
      icon: RefreshCw,
      disabled: recalcBusy.value || !selectedEmployeeId.value || !range.from || !range.to,
      title: !selectedEmployeeId.value || !range.from || !range.to
        ? '需在列头筛选单名员工并选择起止日期'
        : '按所选区间重算该员工日汇总',
      onClick: () => { void recalc() },
    },
    {
      id: 'punch',
      label: '模拟补卡',
      icon: Plus,
      primary: true,
      onClick: openPunch,
    },
  ]
}))

useFilterRail(computed<FilterRailConfig>(() => {
  const isPunch = tab.value === 'punch'
  return {
    scopes: visibleTabs.value.map((t) => ({ key: t.key, label: t.label })),
    activeScope: tab.value,
    onSelectScope: (key) => { switchTab(key as TabKey) },
    searchEnabled: false,
    cols: isPunch ? dailyFilter.visibleCols.value : [],
    priorityCols: ['employeeName', 'groupName', 'statusText', 'workDate'],
    colFilters: isPunch ? dailyFilter.colFilters.value : {},
    conflictCols: isPunch ? dailyFilter.conflictCols.value : [],
    facetLoader: isPunch ? dailyFilter.facetLoader : undefined,
    onUpdateColFilters: isPunch ? (next) => { dailyFilter.colFilters.value = next } : undefined,
    onClearAll: isPunch ? () => { clearDateRange(); dailyFilter.resetAll(); punchFilter.resetAll() } : undefined,
  }
}))
</script>

<template>
  <div class="page-bounded">
    <PageHeader title="考勤" />

    <DataLoadBanner
      tag="attendance"
      :retry="ensureAttendanceBoot"
    />

    <!-- ============ 页签 1: 打卡与日结 ============ -->
    <template v-if="tab === 'punch'">
      <div class="flex flex-wrap items-center justify-between gap-2">
        <h2 class="text-[13.5px] font-semibold text-ink">
          日汇总
        </h2>
        <div class="flex items-center gap-1.5">
          <OaDateField
            v-model="range.from"
            class="h-9 iw-m text-[13px]"
          />
          <span class="text-[12.5px] text-ink-3">至</span>
          <OaDateField
            v-model="range.to"
            class="h-9 iw-m text-[13px]"
          />
          <button
            v-if="range.from || range.to"
            type="button"
            class="btn h-9"
            @click="clearDateRange"
          >
            清空日期
          </button>
        </div>
      </div>

      <ListPane
        v-model:page="dailyFilter.page.value"
        v-model:page-size="dailyFilter.pageSize.value"
        v-model:col-filters="dailyFilter.colFilters.value"
        v-model:sort="dailyFilter.sort.value"
        header-filter
        hide-top-bar
        :cols="dailyFilter.visibleCols.value"
        :rows="ATT_DAILIES.rows"
        :total="ATT_DAILIES.total"
        :row-key="rowIdOf"
        :conflict-cols="dailyFilter.conflictCols.value"
        :facet-loader="dailyFilter.facetLoader"
        :filter-epoch="dailyFilter.filterEpoch.value"
        :has-extra-active="Boolean(range.from || range.to)"
        empty-text="该筛选下暂无日结记录"
        @reset="clearDateRange"
      />

      <h2 class="text-[13.5px] font-semibold text-ink">
        打卡流水
      </h2>
      <ListPane
        v-model:page="punchFilter.page.value"
        v-model:page-size="punchFilter.pageSize.value"
        v-model:col-filters="punchFilter.colFilters.value"
        v-model:sort="punchFilter.sort.value"
        header-filter
        hide-top-bar
        :cols="punchFilter.visibleCols.value"
        :rows="ATT_PUNCHES.rows"
        :total="ATT_PUNCHES.total"
        :row-key="rowIdOf"
        :conflict-cols="punchFilter.conflictCols.value"
        :facet-loader="punchFilter.facetLoader"
        :filter-epoch="punchFilter.filterEpoch.value"
        empty-text="该筛选下暂无打卡记录"
      />
    </template>

    <!-- ============ 页签 2: 月报 (自成面板组件, 切到即挂载入; epoch 露面重挂拉最新) ============ -->
    <AttendanceMonthlyPanel
      v-else-if="tab === 'monthly'"
      :key="monthlyEpoch"
    />

    <!-- ============ 页签 3: 人×日矩阵 (刀 E; 面板自挂 useKeepAliveRefresh 露面重拉) ============ -->
    <AttendanceMatrixPanel v-else-if="tab === 'matrix'" />

    <!-- ============ 页签 4: 日报结算 (V287; 查看点显隐, 面板 epoch 露面重挂拉最新) ============ -->
    <ReportSettlePanel
      v-else-if="tab === 'settle'"
      :key="settleEpoch"
    />

    <!-- 弹窗 -->
    <AttendancePunchModal
      v-model:open="punchOpen"
      :preset-employee-id="punchEmployeeId"
      @saved="refreshPunchTab"
    />
  </div>
</template>
