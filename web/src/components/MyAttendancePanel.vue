<script setup lang="ts">
// 我的考勤 (2026-11-05 员工门户并入刀, 自仓根 portal/src/views/MyAttendanceView.vue 平移;
// 2026-11-15 员工中心刀1 起 = 员工中心「考勤」一级签面板, 原独立路由 /my-attendance 重定向过来) —
// 今日考勤信息 + 我的排班/明细/月报/余额
// (2026-11-14 网页打卡关停: 自助打卡入口已撤, 补录走管理端; 身份闸在服务端: 会话反查员工档案, 前端零 id); 月度日汇总复用管理端读口,
// employeeId 吃总览回的服务端值 = 永远只查自己。
import { computed, onMounted, ref, shallowRef } from 'vue'
import OaSelect from '@/components/OaSelect.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import type { OaCol } from '@/components/OaTable.vue'
import {
  CONFIRM_STATES,
  confirmSelfMonthly,
  countMinutesText,
  fetchMyDailies,
  fetchMyScheduleLeaves,
  fetchMySchedules,
  fetchSelfLeaveBalance,
  fetchSelfMonthly,
  fetchSelfOverview,
  leaveDaysText,
  monthBoundsOf,
  myDailyStatusTone,
  weekDatesOf,
  type DailyRow,
  type LeaveBalanceRow,
  type MonthlySummary,
  type MySchedLeaveRow,
  type MySchedRow,
  type SelfOverview,
} from '@/data/selfAttendance'
import { yearCandidates } from '@/utils/format'
import { attendanceMonthOpts } from '@/data/filters/attendance'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const overview = ref<SelfOverview | null>(null)
const dailies = ref<DailyRow[]>([])
const loading = shallowRef(false)
const loadErr = shallowRef('')
const monthLabel = shallowRef('')

// 我的月报 (GET /self/monthly; 年/月可切, 默认服务端「今天」所在月)
const myYear = shallowRef('')
const myMonth = shallowRef('')
const monthly = ref<MonthlySummary | null>(null)
const monthLoading = shallowRef(false)
const monthErr = shallowRef('')
// 我的假期余额 (GET /self/leave-balance)
const balanceYear = shallowRef('')

function onBalanceYearChange(v: string): void {
  if (v === balanceYear.value) return
  balanceYear.value = v
  void reloadBalance()
}

/** 面板级动作把手 (ToolRow 退役): 「刷新」按钮住员工中心页头, 重拉逻辑留本面板 */
export interface MyAttendanceHandle { reload: () => void }
defineExpose<MyAttendanceHandle>({ reload })
const balances = ref<LeaveBalanceRow[]>([])
const balanceLoading = shallowRef(false)
const balanceErr = shallowRef('')
// 我的排班 (V148 刀4, GET /schedules): 本周 7 天网格, 锚在服务端「今天」所在周;
// employeeId 吃总览回的服务端值 = 永远只查自己 (同 dailies 口径)
const schedWeek = ref<string[]>([])
const schedMap = ref<Map<string, MySchedRow>>(new Map())
const schedLeaves = ref<MySchedLeaveRow[]>([])
const schedLoading = shallowRef(false)
const schedErr = shallowRef('')

/** 该日已批请假 (起止闭区间取首条; V149 网格「请假显假种」) */
function leaveAt(date: string): MySchedLeaveRow | null {
  return schedLeaves.value.find((r) => r.startDate <= date && r.endDate >= date) ?? null
}

const isConfirmed = computed(() => monthly.value?.confirmStatus === CONFIRM_STATES.confirmed)
/** 整组封账 (V292): 封账后本月不可再确认, 自助确认按钮收起 */
const isSealed = computed(() => monthly.value?.sealed === true)

// 年份候选: 服务端「今天」年为中心近 15 年 (utils 单源 yearCandidates, 覆盖演示 2026 与往月回看), 余额年度空串 = 全部年度
const yearOptions = computed(() => yearCandidates(overview.value?.workDate.slice(0, 4) || ''))

// 下拉换装 OaSelect (2026-11-05 统一刀, 值域 string): 余额年度下拉不出现「全部」选项,
// 空串语义收口清空钮 + placeholder「全部年度」 (空串原样透传读口); 月份选项在 data/filters
const yearSelectOpts = computed(() => yearOptions.value.map((y) => ({ v: y, t: `${y} 年` })))
const monthSelectOpts = attendanceMonthOpts
const balanceYearSelectOpts = computed(() => [...yearSelectOpts.value])

const WEEKDAYS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

const todayLabel = computed(() => {
  const o = overview.value
  if (!o) return ''
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(o.workDate)
  if (!m) return o.workDate
  const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
  return `${o.workDate} ${WEEKDAYS[d.getDay()] ?? ''}`
})

/** 排班网格列头: yyyy-MM-dd → 「10-26 周一」 */
function dayLabel(date: string): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date)
  if (!m) return date
  const wd = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])).getDay()
  return `${m[2]}-${m[3]} ${WEEKDAYS[wd] ?? ''}`
}

const schedSeq = reqSeq()

async function reloadSchedules(): Promise<void> {
  const o = overview.value
  if (!o) return
  const my = schedSeq.next()
  schedLoading.value = true
  schedErr.value = ''
  const week = weekDatesOf(o.workDate)
  const from = week[0] ?? o.workDate
  const to = week[week.length - 1] ?? o.workDate
  try {
    const [rows, leaves] = await Promise.all([
      fetchMySchedules(o.employeeId, from, to),
      fetchMyScheduleLeaves(o.employeeId, from, to),
    ])
    if (!schedSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
    schedWeek.value = week
    schedMap.value = new Map(rows.map((r) => [r.workDate, r]))
    schedLeaves.value = leaves
  } catch (e) {
    if (!schedSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    schedWeek.value = []
    schedMap.value = new Map()
    schedLeaves.value = []
    // 拒因原句上屏不回落 (红线 A9: data 只抛, 视图显式展示)
    schedErr.value = e instanceof Error && e.message ? e.message : '读取我的排班失败'
  } finally {
    if (schedSeq.isLatest(my)) schedLoading.value = false // 晚到不关新请求的 loading
  }
}

const overviewSeq = reqSeq()

async function reload(): Promise<void> {
  const my = overviewSeq.next()
  loading.value = true
  loadErr.value = ''
  try {
    const o = await fetchSelfOverview()
    if (!overviewSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
    overview.value = o
    const { from, to } = monthBoundsOf(o.workDate)
    monthLabel.value = o.workDate.slice(0, 7)
    const page = await fetchMyDailies(o.employeeId, from, to)
    if (!overviewSeq.isLatest(my)) return // 竞态守卫: 日结晚到同判 (每段写前判)
    dailies.value = page.rows
    // 月报 / 余额默认锚在服务端「今天」的年月 (不吃浏览器时钟); 排班随每次刷新重拉 (无周切换器, 「刷新」即换周)
    if (!myYear.value) {
      myYear.value = o.workDate.slice(0, 4)
      myMonth.value = String(Number(o.workDate.slice(5, 7)))
      balanceYear.value = myYear.value
      await Promise.all([reloadMonthly(), reloadBalance()])
    }
    await reloadSchedules()
  } catch (e) {
    if (!overviewSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    overview.value = null
    dailies.value = []
    loadErr.value = e instanceof Error && e.message ? e.message : '读取考勤数据失败'
  } finally {
    if (overviewSeq.isLatest(my)) loading.value = false // 晚到不关新请求的 loading
  }
}

const monthlySeq = reqSeq()

async function reloadMonthly(): Promise<void> {
  if (!myYear.value || !myMonth.value) return
  const my = monthlySeq.next()
  monthLoading.value = true
  monthErr.value = ''
  try {
    const res = await fetchSelfMonthly(myYear.value, myMonth.value)
    if (!monthlySeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
    monthly.value = res.monthly
  } catch (e) {
    if (!monthlySeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    monthly.value = null
    // ATT-1037「本月尚无汇总」等拒因原句上屏 (红线 A9: data 只抛, 视图显式展示, 不回落)
    monthErr.value = e instanceof Error && e.message ? e.message : '读取我的月报失败'
  } finally {
    if (monthlySeq.isLatest(my)) monthLoading.value = false // 晚到不关新请求的 loading
  }
}

const balanceSeq = reqSeq()

async function reloadBalance(): Promise<void> {
  const my = balanceSeq.next()
  balanceLoading.value = true
  balanceErr.value = ''
  try {
    const rows = await fetchSelfLeaveBalance(balanceYear.value)
    if (!balanceSeq.isLatest(my)) return // 竞态守卫: 晚到响应丢弃, 不覆盖新筛选结果
    balances.value = rows
  } catch (e) {
    if (!balanceSeq.isLatest(my)) return // 竞态守卫: 晚到失败不挂新请求已清的错误横幅
    balances.value = []
    balanceErr.value = e instanceof Error && e.message ? e.message : '读取我的假期余额失败'
  } finally {
    if (balanceSeq.isLatest(my)) balanceLoading.value = false // 晚到不关新请求的 loading
  }
}

// ──── 列表列配置 (OaTable 统一壳, 列表控件统一刀2批2: 明细/余额两表前端切片带统一分页,
// 负剩余红字+已超休尾缀走 cell 槽) ────

const dailyPage = shallowRef(1)
const dailySize = shallowRef(20)

type DailyRow2 = DailyRow

function dailyIdOf(r: DailyRow2): string {
  return r.id
}

const dailyCols: OaCol<DailyRow2>[] = [
  { key: 'workDate', title: '日期', filterType: 'date' },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', filterValue: (r) => r.statusText, text: (r) => r.statusText, tone: (r) => myDailyStatusTone(r.status) },
  { key: 'lateMinutes', title: '迟到(分)', num: true, filterType: 'num', filterValue: (r) => r.lateMinutes, sortValue: (r) => r.lateMinutes },
  { key: 'earlyMinutes', title: '早退(分)', num: true, filterType: 'num', filterValue: (r) => r.earlyMinutes, sortValue: (r) => r.earlyMinutes },
  { key: 'firstPunchAt', title: '首卡', filterType: 'text', filterValue: (r) => r.firstPunchAt || '', text: (r) => r.firstPunchAt || '—' },
  { key: 'lastPunchAt', title: '末卡', filterType: 'text', filterValue: (r) => r.lastPunchAt || '', text: (r) => r.lastPunchAt || '—' },
]

const balancePage = shallowRef(1)
const balanceSize = shallowRef(20)

type BalanceRow2 = LeaveBalanceRow

function balanceIdOf(r: BalanceRow2): string {
  return r.id
}

const balanceCols: OaCol<BalanceRow2>[] = [
  { key: 'statYear', title: '年度', filterType: 'enum', filterValue: (r) => String(r.statYear) },
  { key: 'leaveTypeText', title: '假期类型', filterType: 'enum' },
  { key: 'grantedDays', title: '授予', num: true, filterType: 'num', filterValue: (r) => r.grantedDays, sortValue: (r) => r.grantedDays, text: (r) => `${r.grantedDays} 天` },
  { key: 'usedDays', title: '已用', num: true, filterType: 'num', filterValue: (r) => r.usedDays, sortValue: (r) => r.usedDays, text: (r) => `${r.usedDays} 天` },
  { key: 'remaining', title: '剩余', num: true, filterType: 'num', filterValue: (r) => r.remainingDays, sortValue: (r) => r.remainingDays },
  { key: 'remark', title: '备注', filterType: 'text', filterValue: (r) => r.remark || '', tdClass: 'max-w-[200px] truncate', tip: (r) => r.remark, text: (r) => r.remark || '—' },
]

// ──── 一页多列表左侧筛选域（工单 05）：targets = 考勤明细 / 假期余额，共享条件 = 关键词 + 年份 + 月份 ────
const activeRailTarget = shallowRef<'daily' | 'balance'>('daily')
const sharedSearch = shallowRef('')
const dailiesSeq = reqSeq()

async function reloadDailiesFor(year: string, month: string): Promise<void> {
  const o = overview.value
  if (!o || !year || !month) return
  const my = dailiesSeq.next()
  const ym = `${year}-${month.padStart(2, '0')}`
  const { from, to } = monthBoundsOf(`${ym}-01`)
  monthLabel.value = ym
  try {
    const page = await fetchMyDailies(o.employeeId, from, to)
    if (!dailiesSeq.isLatest(my)) return
    dailies.value = page.rows
  } catch {
    if (!dailiesSeq.isLatest(my)) return
    dailies.value = []
  }
}

function onSharedYearChange(v: string): void {
  if (v === myYear.value && v === balanceYear.value) return
  myYear.value = v
  balanceYear.value = v
  void reloadBalance()
  if (myYear.value && myMonth.value) {
    void reloadMonthly()
    void reloadDailiesFor(myYear.value, myMonth.value)
  }
}

function onSharedMonthChange(v: string): void {
  if (v === myMonth.value) return
  myMonth.value = v
  if (myYear.value && myMonth.value) {
    void reloadMonthly()
    void reloadDailiesFor(myYear.value, myMonth.value)
  }
}

const dailyBaseRows = computed<DailyRow2[]>(() => {
  const q = sharedSearch.value.trim().toLowerCase()
  if (!q) return dailies.value
  return dailies.value.filter((r) =>
    r.workDate.toLowerCase().includes(q)
    || r.statusText.toLowerCase().includes(q)
    || (r.firstPunchAt || '').toLowerCase().includes(q)
    || (r.lastPunchAt || '').toLowerCase().includes(q),
  )
})

const balanceBaseRows = computed<BalanceRow2[]>(() => {
  const q = sharedSearch.value.trim().toLowerCase()
  if (!q) return balances.value
  return balances.value.filter((r) =>
    r.leaveTypeText.toLowerCase().includes(q)
    || String(r.statYear).includes(q)
    || (r.remark || '').toLowerCase().includes(q),
  )
})

const dailyFilter = useTableHeaderFilter(
  () => dailyBaseRows.value,
  () => dailyCols,
  { topFilterKey: () => sharedSearch.value },
)

const balanceFilter = useTableHeaderFilter(
  () => balanceBaseRows.value,
  () => balanceCols,
  { topFilterKey: () => sharedSearch.value },
)

useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: sharedSearch.value,
  searchPlaceholder: '关键词搜明细/余额…',
  onUpdateSearch: (v) => { sharedSearch.value = v },
  activeTarget: activeRailTarget.value,
  onSelectTarget: (k) => { activeRailTarget.value = k === 'balance' ? 'balance' : 'daily' },
  sharedFilters: [
    {
      key: 'year',
      label: '年份',
      kind: 'select',
      value: myYear.value,
      options: yearSelectOpts.value.map((o) => ({ value: o.v, label: o.t })),
      onUpdate: onSharedYearChange,
    },
    {
      key: 'month',
      label: '月份',
      kind: 'select',
      value: myMonth.value,
      options: monthSelectOpts.map((o) => ({ value: o.v, label: o.t })),
      onUpdate: onSharedMonthChange,
    },
  ],
  targets: [
    {
      key: 'daily',
      label: '考勤明细',
      cols: dailyCols,
      colFilters: dailyFilter.colFilters.value,
      conflictCols: dailyFilter.conflictCols.value,
      facetLoader: dailyFilter.facetLoader,
      onUpdateColFilters: (next) => { dailyFilter.colFilters.value = next },
      onClearAll: () => {
        dailyFilter.clearColFilters()
        sharedSearch.value = ''
      },
    },
    {
      key: 'balance',
      label: '假期余额',
      cols: balanceCols,
      colFilters: balanceFilter.colFilters.value,
      conflictCols: balanceFilter.conflictCols.value,
      facetLoader: balanceFilter.facetLoader,
      onUpdateColFilters: (next) => { balanceFilter.colFilters.value = next },
      onClearAll: () => {
        balanceFilter.clearColFilters()
        sharedSearch.value = ''
      },
    },
  ],
})))

/** 确认本月考勤: 后端幂等 (已确认再确认无副作用), 故确认后按钮收起; 未封账前重算会让本人回未确认 */
async function onConfirm(): Promise<void> {
  if (!myYear.value || !myMonth.value) return
  const okd = await submitWithToast(
    async () => {
      const updated = await confirmSelfMonthly(myYear.value, myMonth.value)
      monthly.value = updated
      toast('本月考勤已确认', 'ok')
    },
    '',
  )
  if (okd) await reloadMonthly()
}

onMounted(() => { void reload() })
</script>

<template>
  <!-- 单根 + 收缩链: 嵌在员工中心页签内容区 (flex 列) 下, 根保持 min-h-0 让 OaTable 内滚; 面板不再自带视口帽 -->
  <div class="flex min-h-0 flex-col gap-4">
    <div
      v-if="loadErr"
      class="card py-16 text-center text-[13px] text-ink-3"
    >
      {{ loadErr }}
    </div>

    <template v-else-if="overview">
      <div class="card p-[18px]">
        <div class="flex items-center gap-2.5">
          <div>
            <strong class="text-ink">{{ overview.employeeName }}</strong>
            <span class="text-[12.5px] text-ink-3"> · {{ overview.groupName || '未分组' }}</span>
          </div>
          <div class="flex-1" />
          <div class="text-[12.5px] text-ink-3">
            今天是 {{ todayLabel }}
            <template v-if="overview.workdayToday">
              （工作日 {{ overview.workStartTime }}–{{ overview.workEndTime }}）
            </template>
            <template v-else>
              （非工作日）
            </template>
          </div>
        </div>
        <!-- 2026-11-14 网页打卡关停: 方式选择与打卡按钮已撤 (补录走管理端), 只留今日打卡状态事实展示 -->
        <div class="mt-3.5 flex flex-wrap items-center gap-x-6 gap-y-2">
          <span class="text-[12.5px] text-ink-3">
            上班卡
            <strong class="ml-1 text-[15px] text-ink">{{ overview.onPunchAt || '今日未打' }}</strong>
          </span>
          <span class="text-[12.5px] text-ink-3">
            下班卡
            <strong class="ml-1 text-[15px] text-ink">{{ overview.offPunchAt || '今日未打' }}</strong>
          </span>
        </div>
      </div>

      <!-- 我的排班 (V148 刀4): 本周 7 天网格, 管理端排班/铺排后在此查看 -->
      <div class="card mt-[18px] p-4">
        <div class="mb-3 flex items-center gap-2.5">
          <h2 class="m-0 flex-1 text-[15px] font-bold text-ink">
            我的排班
          </h2>
          <span
            v-if="schedWeek.length"
            class="text-[12.5px] text-ink-3"
          >{{ schedWeek[0] }} ~ {{ schedWeek[schedWeek.length - 1] }}</span>
          <span
            v-if="schedLoading"
            class="text-[12.5px] text-ink-3"
          >加载中…</span>
        </div>
        <div
          v-if="schedErr"
          class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
          data-test="sched-err"
        >
          {{ schedErr }}
        </div>
        <template v-else>
          <div
            class="month-grid"
            style="grid-template-columns: repeat(7, minmax(0, 1fr))"
            data-test="sched-week"
          >
            <div
              v-for="d in schedWeek"
              :key="d"
              class="cell"
              :style="d === overview?.workDate ? 'border-color: var(--color-up)' : ''"
            >
              <span class="k">{{ dayLabel(d) }}</span>
              <span
                class="v"
                data-test="sched-cell"
              >{{ leaveAt(d)?.leaveTypeText || schedMap.get(d)?.shiftName || '未排班' }}</span>
              <span
                v-if="!leaveAt(d) && schedMap.get(d)?.shiftSpan"
                class="text-[12px] text-ink-3"
              >{{ schedMap.get(d)?.shiftSpan }}</span>
            </div>
          </div>
          <div
            v-if="schedMap.size === 0 && !schedLoading"
            class="mt-2.5 text-[12.5px] text-ink-3"
            data-test="sched-empty"
          >
            本周还没有排班，等管理员排班后这里会显示每天的班次
          </div>
        </template>
      </div>

      <!-- 明细 = 列表签 (ListPane 一卡两段; 无筛选 —— 月份由页签与月报段持有) -->
      <div class="mt-[18px] flex min-h-0 flex-col">
        <div class="mb-2 text-[12.5px] text-ink-3">
          {{ monthLabel }} 我的考勤明细
        </div>
        <ListPane
          v-model:page="dailyPage"
          v-model:page-size="dailySize"
          v-model:col-filters="dailyFilter.colFilters.value"
          v-model:sort="dailyFilter.sort.value"
          header-filter
          :cols="dailyCols"
          :rows="dailyFilter.filteredRows.value"
          :row-key="dailyIdOf"
          :conflict-cols="dailyFilter.conflictCols.value"
          :facet-loader="dailyFilter.facetLoader"
          :filter-epoch="dailyFilter.filterEpoch.value"
          empty-text="本月暂无日汇总记录"
        />
      </div>

      <!-- 我的月报：年/月筛选 (选择即重拉), 九档数字 = KpiStrip strip 档下一行 (不放列表上方,
           本项目列表签禁上方统计卡；此处为内容卡, 与列表同列堆叠) + 确认本月 (确认后锁定) -->
      <div class="mt-[18px] flex flex-wrap items-center gap-2">
        <div class="text-[13px] font-bold text-ink">
          我的月报
        </div>
        <span
          v-if="monthly"
          class="badge"
          :class="isConfirmed ? 'up' : 'mute'"
          data-test="month-confirm-badge"
        >{{ monthly.confirmStatusText }}</span>
        <div class="flex-1" />
        <OaSelect
          v-model="myYear"
          style="width:auto"
          size="md"
          :options="yearSelectOpts"
          aria-label="月报年份"
          @update:model-value="reloadMonthly"
        />
        <OaSelect
          v-model="myMonth"
          style="width:auto"
          size="md"
          :options="monthSelectOpts"
          aria-label="月报月份"
          @update:model-value="reloadMonthly"
        />
      </div>

      <div
        v-if="monthErr"
        class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
        data-test="month-err"
      >
        {{ monthErr }}
      </div>
      <div
        v-else-if="monthLoading && !monthly"
        class="py-8 text-center text-[13px] text-ink-3"
      >
        加载中…
      </div>
      <div
        v-else-if="monthly"
        class="flex flex-wrap items-center gap-x-6 gap-y-2 rounded-[10px] border border-line bg-panel px-4 py-3"
        data-test="month-report"
      >
        <span class="text-[12.5px] text-ink-3">应出勤 <strong class="text-[15px] text-ink">{{ monthly.shouldDays }} 天</strong></span>
        <span class="text-[12.5px] text-ink-3">实出勤 <strong class="text-[15px] text-ink">{{ monthly.attendDays }} 天</strong></span>
        <span class="text-[12.5px] text-ink-3">迟到 <strong class="text-[15px] text-ink">{{ countMinutesText(monthly.lateCount, monthly.lateMinutes) }}</strong></span>
        <span class="text-[12.5px] text-ink-3">早退 <strong class="text-[15px] text-ink">{{ countMinutesText(monthly.earlyCount, monthly.earlyMinutes) }}</strong></span>
        <span class="text-[12.5px] text-ink-3">缺卡 <strong class="text-[15px] text-ink">{{ monthly.missCardCount || '—' }}</strong></span>
        <span class="text-[12.5px] text-ink-3">旷工 <strong class="text-[15px] text-ink">{{ monthly.absentDays ? monthly.absentDays + ' 天' : '—' }}</strong></span>
        <span class="text-[12.5px] text-ink-3">请假 <strong class="text-[15px] text-ink">{{ leaveDaysText(monthly.leaveDays) }}</strong></span>
        <span class="text-[12.5px] text-ink-3">加班 <strong class="text-[15px] text-ink">{{ monthly.overtimeCount ? monthly.overtimeCount + ' 次' : '—' }}</strong></span>
      </div>
      <div
        v-if="monthly && !monthErr"
        class="flex items-center gap-2.5"
      >
        <span
          v-if="isSealed"
          class="badge up"
          data-test="month-sealed-badge"
        >本月考勤已封账</span>
        <span
          v-else-if="isConfirmed"
          class="text-[12.5px] text-ink-3"
        >已确认（人事重算后会回到未确认）</span>
        <button
          v-else
          class="btn primary"
          type="button"
          data-test="month-confirm"
          :disabled="monthLoading"
          @click="onConfirm"
        >
          确认本月考勤
        </button>
      </div>

      <!-- 我的假期余额：年度切换置顶栏左 + 表头合并排序筛选 -->
      <div class="mt-[18px] flex min-h-0 flex-col">
        <ListPane
          v-model:page="balancePage"
          v-model:page-size="balanceSize"
          v-model:col-filters="balanceFilter.colFilters.value"
          v-model:sort="balanceFilter.sort.value"
          header-filter
          :cols="balanceCols"
          :rows="balanceFilter.filteredRows.value"
          :row-key="balanceIdOf"
          :conflict-cols="balanceFilter.conflictCols.value"
          :facet-loader="balanceFilter.facetLoader"
          :filter-epoch="balanceFilter.filterEpoch.value"
          empty-text="暂未授予任何假期额度"
        >
          <template #top-left>
            <OaSelect
              :model-value="balanceYear"
              style="width:auto"
              size="md"
              placeholder="全部年度"
              :options="balanceYearSelectOpts"
              aria-label="假期余额年度"
              @update:model-value="onBalanceYearChange"
            />
          </template>
          <template #cell-remaining="{ row }">
            <span
              :class="row.remainingDays < 0 ? 'text-down' : 'text-ink-2'"
              data-test="balance-remaining"
            >
              {{ row.remainingDays }} 天<template v-if="row.remainingDays < 0">（已超休）</template>
            </span>
          </template>
        </ListPane>
        <div
          v-if="balanceErr"
          class="rounded-[10px] border border-dashed border-line px-4 py-8 text-center text-[12.5px] text-ink-3"
          data-test="balance-err"
        >
          {{ balanceErr }}
        </div>
      </div>
    </template>

    <div
      v-else-if="loading"
      class="card py-16 text-center text-[13px] text-ink-3"
    >
      加载中…
    </div>
  </div>
</template>

<style scoped src="./MyAttendancePanel.css"></style>
