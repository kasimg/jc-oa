<script setup lang="ts">
// 月度计薪单面板 — /payroll 第四页签 (薪酬第二刀; 契约照 server PayrollMonthlyController + monthlies/monthly 读口)
// 批操作语义 = 组×年月整批流转 (计算→确认锁定, 取消确认回待计算; 非法转移与锁定拦截一律服务端原句上屏;
// V292 起「生成」下线, 整批计算按考勤组封账快照补建 —— 无单不再是拒因, 空批不拒)。
// 列表吃 GET /api/payroll/monthlies (组/年月/状态过滤 + 员工姓名 keyword 模糊 + 分页); 单人详情走抽屉 (固定列行内改值在抽屉里做)。
// 考勤类扣款项为引擎派生列、个税为手填列 (1b 刀: 财务申报后填额), 两者前端只展示不算数; attUnconfirmed 行打「考勤未确认」标注。
// 写反馈全走 submitWithToast 钦定收口; 读面失败照第一刀口径行内 toast 服务端原句。
// 列表签 (样式组件统一刀3): ListPane 一卡两段 (五项筛选走逃生槽保联动处理链, 查询/清空内建; 员工姓名 OaSearch 输入即查);
// 批操作钮上提薪酬页 #tab-actions (defineExpose 把手), 本面板只留列表面。
// 钦定样板 (仓根模板映射表引用): 确认类动作「消费形态」照此 —— 一个 confirmTarget 状态 + busy + ConfirmBox
// (必给 consequence: 点下去会怎样、能否撤) + runConfirm; 禁自造确认浮层; 原始值状态一律 shallowRef (红线 H1)。
// 取消确认例外 (V292): 工资条已发送月份须填理由 + 勾选已通知, ConfirmBox 装不了输入 → 同 Drawer 壳表单弹窗。
// 钦定样板 (仓根模板映射表引用): 列表筛选联动「选即查 + 上游清下游」照此 (组→年→月)。
import { computed, onMounted, reactive, shallowRef, watch } from 'vue'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import { useFilterRail, type FilterRailConfig } from '@/components/filterRailBridge'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PayrollMonthlyDetailDrawer from '@/components/PayrollMonthlyDetailDrawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import { money } from '@/utils/format'
import {
  SAL_MONTHLIES, SAL_MONTHLY_PERIODS, SAL_MONTHLY_STATS, SAL_SETTLE_WARNS, MONTHLY_STATUS_OPTIONS,
  cancelConfirmPayrollMonthlies, confirmPayrollMonthlies, calculatePayrollMonthlies, exportPayrollMonthlies,
  loadPayrollMonthlies, loadPayrollMonthlyPeriods, loadPayrollMonthlyStats, loadPayrollSettleWarns,
  monthlyStatusTone, periodMonthOptions, periodYearOptions, previousMonthOf, queryPayrollMonthliesFacets,
} from '@/data/payrollMonthly'
import { loadPayrollGroupOptions, SAL_GROUP_OPTIONS } from '@/data/payroll'
import { submitWithToast, toast } from '@/stores/toast'

// ──── 筛选与分页 (组 + 年月范围 + 员工姓名搜索 + 表头列筛选排序) ────
const now = new Date()
const prev = previousMonthOf(now)
const filters = reactive({
  groupId: '',
  year: String(prev.year),
  month: String(prev.month),
  keyword: '',
})
const batchBusy = shallowRef(false)
const groupOptions = SAL_GROUP_OPTIONS

function readFailText(e: unknown, fallback: string): string {
  return e instanceof Error && e.message ? e.message : fallback
}

// 筛选下拉换装 OaSelect (2026-11-05 全仓统一刀): 空串=未筛选语义照旧, 「全部」不作选项 (2026-11-07),
// 空态词面走 placeholder「全部考勤组/全部状态」; 年/月候选 = 有单期间台账 (筛选联动刀, 组→年→月单向下行)
const groupSelectOpts = computed(() => [
  ...groupOptions.map((g) => ({ v: g.id, t: g.name + (g.enabled ? '' : '（停用）') })),
])
const nowYear = String(now.getFullYear())
const nowMonth = String(now.getMonth() + 1)
// 选项 = 有单期间 ∪ 今年/今月: 今年/今月恒在 (新组首月也要能选上);
// 该组该年尚无单 = 首查场景, 十二个月全开; 已有单的年份仍只列有单月份 (+今月)
const yearSelectOpts = computed(() => {
  const years = new Set(periodYearOptions(SAL_MONTHLY_PERIODS, filters.groupId))
  years.add(nowYear)
  years.add(String(prev.year)) // 默认上月的年份恒在 (无单也要能显示选中)
  return [{ v: '', t: '年' }, ...[...years].sort((a, b) => Number(b) - Number(a)).map((y) => ({ v: y, t: `${y} 年` }))]
})
const monthSelectOpts = computed(() => {
  const months = new Set(periodMonthOptions(SAL_MONTHLY_PERIODS, filters.groupId, filters.year))
  if (months.size === 0) {
    for (let m = 1; m <= 12; m += 1) months.add(String(m))
  } else if (!filters.year || filters.year === nowYear) {
    months.add(nowMonth)
  }
  // 默认月只在默认年补入, 不漏进其他年份 (D22)
  if (filters.year === String(prev.year)) months.add(String(prev.month))
  return [{ v: '', t: '月' }, ...[...months].sort((a, b) => Number(a) - Number(b)).map((m) => ({ v: m, t: `${m} 月` }))]
})
// OaSelect 无 change 事件, 只发 update:model-value; 选即查, 上游变更清下游失效值 (组→年→月)
function onGroupChange(v: string): void {
  filters.groupId = v
  if (!periodYearOptions(SAL_MONTHLY_PERIODS, v).includes(filters.year)) {
    filters.year = ''
    filters.month = ''
  } else if (!periodMonthOptions(SAL_MONTHLY_PERIODS, v, filters.year).includes(filters.month)) {
    filters.month = ''
  }
}

function onYearChange(v: string): void {
  filters.year = v
  if (!periodMonthOptions(SAL_MONTHLY_PERIODS, filters.groupId, v).includes(filters.month)) filters.month = ''
}

function onMonthChange(v: string): void {
  filters.month = v
}

const mountedReady = shallowRef(false)
onMounted(async () => {
  const [periods, groups] = await Promise.allSettled([loadPayrollMonthlyPeriods(), loadPayrollGroupOptions()])
  if (periods.status === 'rejected') toast(readFailText(periods.reason, '读取计薪期间失败，请重试'), 'err')
  if (groups.status === 'rejected') toast(readFailText(groups.reason, '读取薪资组失败，请重试'), 'err')
  filters.groupId = SAL_GROUP_OPTIONS.find((g) => g.enabled)?.id ?? ''
  mountedReady.value = true
  await reload()
})

// ──── 导出 (Excel; 组+年月必选) ────

const exportBusy = shallowRef(false)
async function exportExcel(): Promise<void> {
  if (exportBusy.value) return
  exportBusy.value = true
  try {
    await exportPayrollMonthlies(
      filters.groupId,
      filters.year,
      filters.month,
      filters.keyword,
      colFilters.value,
      sort.value,
    )
    toast('月度计薪单已导出', 'ok')
  } catch (e) {
    toast(readFailText(e, '导出月表失败，请重试'), 'err')
  } finally {
    exportBusy.value = false
  }
}

// ──── 批操作 (组×年月; 三个条件齐了才可用, 整批流转判据全在后端) ────

/** 组×年月齐了批操作才可用 (页头钮判据经 defineExpose 暴露) */
const periodReady = computed(() => Boolean(filters.groupId && filters.year && filters.month))
/** 导出判据 = 组已选 (页头「更多」菜单项 disabled 用, 经 defineExpose 暴露) */
const groupId = computed(() => filters.groupId)

const selectedGroupName = (): string =>
  groupOptions.find((g) => g.id === filters.groupId)?.name ?? '所选考勤组'

function periodNums(): { year: number; month: number } {
  return { year: Number(filters.year), month: Number(filters.month) }
}

/** 本次计算的缺数据提示 (「员工 · 项目：原因」; 新一次计算覆盖, 可手动收起) */
const calcWarnings = shallowRef<string[]>([])

async function runBatch(act: () => Promise<unknown>, okMsg: string): Promise<void> {
  if (batchBusy.value || !periodReady.value) return
  batchBusy.value = true
  await submitWithToast(act, okMsg)
  batchBusy.value = false
}

/** 整批计算 (1→2; V292 前置: 考勤组当月已封账; 批内有锁定单 SAL-1043 / 考勤未封账 SAL-1113 原句上屏) */
function calculate(): void {
  const { year, month } = periodNums()
  void runBatch(async () => {
    calcWarnings.value = (await calculatePayrollMonthlies(filters.groupId, year, month)).warnings
  }, '本月计薪单已计算')
}

// 确认锁定与取消确认走确认框 (整批状态流转影响全组, 后果要说清); ConfirmBox 只弹一次, 提交经 submitWithToast
// 钦定样板 (仓根模板映射表引用): ConfirmBox 消费形态照此 —— 一个 target 状态 + busy + runConfirm 三段。
const confirmTarget = shallowRef('')
const confirmBusy = shallowRef(false)

async function runConfirm(): Promise<void> {
  if (confirmBusy.value || !periodReady.value) return
  const { year, month } = periodNums()
  confirmBusy.value = true
  const ok = await submitWithToast(
    () => confirmPayrollMonthlies(filters.groupId, year, month), '本月计薪单已确认锁定',
  )
  if (ok) confirmTarget.value = ''
  confirmBusy.value = false
}

// ──── 取消确认 (V292: 工资条已发送月份须理由 + 勾选已通知; slipSent 取月度统计读面, 无统计按 false 不阻断) ────
const unlockOpen = shallowRef(false)
const unlockBusy = shallowRef(false)
const unlockForm = reactive({ reason: '', notifyAck: false })
const { isDirty: unlockDirty } = useFormDirty(unlockForm, unlockOpen)
const slipSent = computed(() => SAL_MONTHLY_STATS.row?.slipSent === true)
const unlockReady = computed(() => periodReady.value
  && (!slipSent.value || (unlockForm.reason.trim().length > 0 && unlockForm.notifyAck)))

function openConfirmUnlock(): void {
  if (!periodReady.value || batchBusy.value) return
  Object.assign(unlockForm, { reason: '', notifyAck: false })
  unlockOpen.value = true
}

async function runUnlock(): Promise<void> {
  if (unlockBusy.value || !unlockReady.value) return
  const { year, month } = periodNums()
  unlockBusy.value = true
  const ok = await submitWithToast(
    () => cancelConfirmPayrollMonthlies(filters.groupId, year, month, {
      reason: unlockForm.reason.trim() || undefined,
      notifyAck: unlockForm.notifyAck || undefined,
    }),
    '已取消确认，整批回到待计算',
  )
  unlockBusy.value = false
  if (ok) unlockOpen.value = false
}

// ──── 页头签级动作 (ListPane 化): 按钮从面板工具卡上提薪酬页 #tab-actions,
//      按钮文案/disabled 判据逐字保留, 开窗与确认逻辑留本面板 ────

export interface PayrollMonthlyHandle {
  readonly periodReady: boolean
  readonly groupId: string
  readonly batchBusy: boolean
  readonly exportBusy: boolean
  calculate(): void
  exportExcel(): Promise<void>
  openConfirmLock(): void
  openConfirmUnlock(): void
}

function openConfirmLock(): void {
  if (!periodReady.value || batchBusy.value) return
  confirmTarget.value = 'lock'
}

defineExpose({
  periodReady,
  groupId,
  batchBusy,
  exportBusy,
  calculate,
  exportExcel,
  openConfirmLock,
  openConfirmUnlock,
})

// ──── 统计头派生 (警示徽标只出 count>0; 模板内过滤收 computed) ────

const statHints = computed(() => SAL_MONTHLY_STATS.row?.hints.filter((x) => x.count > 0) ?? [])

// ──── 月结事前预警 (刀A-2; 定稿闸的事前版, SAL-1120/SAL-1113 同款查询): 组×年月齐了即拉,
//      两清单非空才出条; 读失败静默清空 (预警是辅助面, 主读面失败照 reload 原口径 toast) ────

watch(() => [filters.groupId, filters.year, filters.month], () => {
  void loadPayrollSettleWarns(filters.groupId, filters.year, filters.month).catch(() => {
    SAL_SETTLE_WARNS.tasks = []
    SAL_SETTLE_WARNS.attWarns = []
  })
}, { immediate: true })

const settleWarnTasks = computed(() => SAL_SETTLE_WARNS.tasks)
const attWarnText = computed(() => SAL_SETTLE_WARNS.attWarns.map((w) => w.reason).join('；'))

// ──── 单人详情抽屉 ────

const detailOpen = shallowRef(false)
const detailId = shallowRef('')
function openDetail(id: string): void {
  detailId.value = id
  detailOpen.value = true
}

/** 列表行期间文本 「2026 年 10 月」 */
function periodText(year: number, month: number): string {
  return `${year} 年 ${month} 月`
}

// ──── 列表 (OaTable 统一壳, 列表控件统一刀2批3: 服务端分页区内滚, 应发/实发吃全局色类 tdClass) ────

type MonthlyRow = (typeof SAL_MONTHLIES.rows)[number]

function monthlyId(r: MonthlyRow): string {
  return r.id
}

const monthlyCols: OaCol<MonthlyRow>[] = [
  { key: 'employeeName', title: '员工', strong: true, filterType: 'text' },
  { key: 'groupName', title: '考勤组', filterType: 'enum', text: (r) => r.groupName || '—' },
  { key: 'period', title: '计薪期间', filterType: 'month', text: (r) => periodText(r.statYear, r.statMonth) },
  { key: 'status', title: '状态', type: 'badge', filterType: 'enum', text: (r) => r.statusText, tone: (r) => monthlyStatusTone(r.status) },
  { key: 'grossAmount', title: '应发合计', num: true, filterType: 'num', text: (r) => money(r.grossAmount) },
  { key: 'taxAmount', title: '个税代扣', num: true, filterType: 'num', text: (r) => money(r.taxAmount), tdClass: 'text-down' },
  { key: 'netAmount', title: '实发合计', num: true, filterType: 'num', text: (r) => money(r.netAmount), tdClass: 'font-bold text-up' },
  { key: 'att', title: '考勤标注', filterType: 'enum', text: (r) => (r.attUnconfirmed ? '考勤未确认' : '已确认') },
  {
    key: 'op', title: '操作', type: 'actions', width: 'w-20',
    acts: () => [{ k: 'detail', t: '详情', icon: 'eye' }],
  },
]

const {
  page, pageSize, colFilters, sort, filterEpoch,
  visibleCols, conflictCols, facetLoader, seedLabels, reload, resetAll,
} = useServerTableFilter<MonthlyRow>({
  cols: () => monthlyCols,
  total: () => SAL_MONTHLIES.total,
  hiddenColumns: () => SAL_MONTHLIES.hiddenColumns['payroll.monthlies'] ?? [],
  topFilterKey: () => (mountedReady.value ? `${filters.groupId}|${filters.year}|${filters.month}|${filters.keyword}` : ''),
  immediate: false,
  loadPage: async (q) => {
    if (!mountedReady.value) return
    await Promise.all([
      loadPayrollMonthlies({
        groupId: filters.groupId,
        year: filters.year,
        month: filters.month,
        keyword: filters.keyword,
        page: q.page,
        size: q.pageSize,
        colFilters: q.colFilters,
        sort: q.sort,
      }),
      loadPayrollMonthlyStats(filters.groupId, filters.year, filters.month),
    ])
  },
  loadFacets: (colKey, kw, active) => queryPayrollMonthliesFacets(colKey, kw, active, {
    groupId: filters.groupId,
    year: filters.year,
    month: filters.month,
    keyword: filters.keyword,
  }),
  onError: (e) => toast(readFailText(e, '读取月度计薪单失败，请重试'), 'err'),
})

seedLabels('status', MONTHLY_STATUS_OPTIONS.map((s) => [String(s.code), s.label] as const))

function clearFilter(): void {
  Object.assign(filters, { groupId: '', year: '', month: '', keyword: '' })
  resetAll()
}

const hasFilterRail = useFilterRail(computed<FilterRailConfig>(() => ({
  searchEnabled: true,
  search: filters.keyword,
  searchPlaceholder: '搜索员工姓名…',
  onUpdateSearch: (v) => { filters.keyword = v },
  cols: visibleCols.value,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next },
  onClearAll: clearFilter,
})))

function onMonthlyAct(row: MonthlyRow, key: string): void {
  if (key === 'detail') openDetail(row.id)
}
</script>

<template>
  <div class="flex min-h-0 flex-col gap-4">
    <!-- 统计头 (组×月: 在职/新入职/转正/离职/调薪 + 模板名; 刀5) -->
    <div
      v-if="SAL_MONTHLY_STATS.row"
      class="card flex flex-wrap items-center gap-x-6 gap-y-1.5 px-4 py-2.5 text-[12.5px] text-ink-2"
    >
      <span class="font-semibold text-ink">{{ SAL_MONTHLY_STATS.row.templateName || '工资汇总表' }}</span>
      <span>在职 <b class="text-ink">{{ SAL_MONTHLY_STATS.row.empCount }}</b></span>
      <span>新入职 <b class="text-ink">{{ SAL_MONTHLY_STATS.row.newNum }}</b></span>
      <span>转正 <b class="text-ink">{{ SAL_MONTHLY_STATS.row.formalNum }}</b></span>
      <span>离职 <b class="text-ink">{{ SAL_MONTHLY_STATS.row.leavedNum }}</b></span>
      <span>调薪 <b class="text-ink">{{ SAL_MONTHLY_STATS.row.salaryChangeNum }}</b></span>
      <span
        v-for="h in statHints"
        :key="h.label"
        class="badge warn"
      >{{ h.label }} {{ h.count }}</span>
    </div>
    <!-- 月结事前预警两条 (刀A-2; 定稿闸的事前版: ①量结 SAL-1120 未点结任务清单, 点任务名进
         填报总览 ②封账 SAL-1133 考勤组当月未封账名单; 清单空 = 该组本月不触发此闸, 条不渲染) -->
    <Banner
      v-if="settleWarnTasks.length"
      tone="warn"
    >
      <div>
        本期有 {{ settleWarnTasks.length }} 个任务未点结（超量绩效列绑定了这些项目，整批计算会被量结闸拦下）：
      </div>
      <div class="flex flex-wrap gap-x-4">
        <RouterLink
          v-for="t in settleWarnTasks"
          :key="t.taskId"
          :to="`/base-fill/${t.taskId}`"
          class="text-accent hover:underline"
        >
          {{ t.title }}
        </RouterLink>
      </div>
    </Banner>
    <Banner
      v-if="attWarnText"
      tone="warn"
    >
      <div>
        考勤组当月未封账 {{ SAL_SETTLE_WARNS.attWarns.length }} 人（整批计算会被考勤封账闸拦下）：
      </div>
      <div>{{ attWarnText }}</div>
    </Banner>
    <Banner
      v-if="SAL_SETTLE_WARNS.settleWarn"
      tone="warn"
    >
      <div>{{ SAL_SETTLE_WARNS.settleWarn }}</div>
    </Banner>
    <!-- 本次计算的缺数据提示 (有项目没算: 缺入职日期 / 没绑基数项等, 补齐后重算) -->
    <Banner
      v-if="calcWarnings.length"
      tone="warn"
    >
      <div>算完了，但有些项目没算（记为 0），补齐资料后重新计算：</div>
      <div
        v-for="w in calcWarnings"
        :key="w"
      >
        {{ w }}
      </div>
      <template #actions>
        <button
          class="btn xs"
          @click="calcWarnings = []"
        >
          收起
        </button>
      </template>
    </Banner>

    <div
      v-if="hasFilterRail"
      class="flex flex-wrap items-center gap-2"
    >
      <OaSelect
        :model-value="filters.groupId"
        class="iw-m"
        size="md"
        placeholder="全部考勤组"
        :options="groupSelectOpts"
        @update:model-value="onGroupChange"
      />
      <OaSelect
        :model-value="filters.year"
        class="iw-s"
        size="md"
        :options="yearSelectOpts"
        @update:model-value="onYearChange"
      />
      <OaSelect
        :model-value="filters.month"
        class="iw-s"
        size="md"
        :options="monthSelectOpts"
        @update:model-value="onMonthChange"
      />
    </div>

    <ListPane
      v-model:search="filters.keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      :hide-top-bar="hasFilterRail"
      header-filter
      search-enabled
      search-placeholder="搜索员工姓名…"
      :has-extra-active="Boolean(filters.groupId || filters.year || filters.month)"
      :cols="visibleCols"
      :rows="SAL_MONTHLIES.rows"
      :total="SAL_MONTHLIES.total"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="monthlyId"
      empty-text="该筛选下还没有计薪单"
      @reset="clearFilter"
      @act="onMonthlyAct"
    >
      <template #top-left>
        <OaSelect
          :model-value="filters.groupId"
          class="iw-m"
          size="md"
          placeholder="全部考勤组"
          :options="groupSelectOpts"
          @update:model-value="onGroupChange"
        />
        <OaSelect
          :model-value="filters.year"
          class="iw-s"
          size="md"
          :options="yearSelectOpts"
          @update:model-value="onYearChange"
        />
        <OaSelect
          :model-value="filters.month"
          class="iw-s"
          size="md"
          :options="monthSelectOpts"
          @update:model-value="onMonthChange"
        />
      </template>
      <template #cell-att="{ row }">
        <span
          v-if="row.attUnconfirmed"
          v-oa-tip="'该员工当月考勤月报未确认，考勤类扣款项按现值计算，数值可能被后续重算翻动'"
          class="badge warn"
        >考勤未确认</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
    </ListPane>

    <PayrollMonthlyDetailDrawer
      v-model:open="detailOpen"
      :monthly-id="detailId"
    />

    <ConfirmBox
      v-if="confirmTarget"
      title="整批确认锁定"
      :consequence="`将把「${selectedGroupName()}」本期全部计薪单从「已计算」置为「已确认锁定」。`
        + (calcWarnings.length
          ? `注意：最近一次计算有 ${calcWarnings.length} 条缺数据警告（记 0）；这些列锁定后要改需整批退回待计算，警告明细见顶部黄条。`
          : '')"
      ok-text="确认锁定"
      :busy="confirmBusy"
      @close="confirmTarget = ''"
      @ok="runConfirm"
    />

    <!-- 取消确认 (V292): 工资条已发送月份须填理由 + 勾选已在内部群通知 (服务端同判) -->
    <Drawer
      :open="unlockOpen"
      size="sm"
      module="finance"
      title="取消确认"
      :dirty="unlockDirty"
      :busy="unlockBusy"
      @close="unlockOpen = false"
    >
      <template #subtitle>
        将把「{{ selectedGroupName() }}」本期全部已锁定计薪单退回「待计算」；解锁后须重算再确认。
      </template>
      <OaModalCard>
        <div class="space-y-3.5">
          <OaFormField
            label="理由"
            :required="slipSent"
          >
            <OaTextarea
              v-model="unlockForm.reason"
              maxlength="200"
              :placeholder="slipSent ? '如：工资条金额需更正，已与员工沟通后撤回' : '可不填'"
            />
          </OaFormField>
          <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
            <input
              v-model="unlockForm.notifyAck"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >
            已在内部群通知相关员工<span
              v-if="slipSent"
              class="text-down"
            >*</span>
          </label>
          <p
            v-if="slipSent"
            class="text-[11.5px] text-ink-3"
          >
            当月工资条已发送给本组员工：取消确认须填写理由并勾选已通知，提交后相关员工会收到站内信与 App 推送。
          </p>
        </div>
      </OaModalCard>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="unlockOpen = false"
          >
            取消
          </button>
          <button
            class="btn primary"
            :disabled="unlockBusy || !unlockReady"
            @click="runUnlock"
          >
            {{ unlockBusy ? '提交中…' : '确认解锁' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
