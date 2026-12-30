<script setup lang="ts">
// 考勤管理「月报」页签 — 月报表分页 + 考勤组×月整组封账/解封 (V292 第二刀) + 单人/全组重算 + 单人明细抽屉 + 确认下发 + xlsx 导出
// 契约照 server com.jc.oa.hros.attendance (V292 整组封账):
//   读 GET /api/attendance/monthlies (年/月/考勤组/部门/仅异常筛选; 九档 + V199 min 契约列 请假min/加班min/公差min +
//     sealed/sealedAt 整组封账态),
//   GET /api/attendance/monthly (单人月明细抽屉);
//   写 POST /api/attendance/monthly/seal|unseal (只到考勤组×月维度, 点 attendance.monthly.seal; 解封理由必填)、
//     /monthly/confirm (行级代确认, 点 attendance.monthly.confirm) 、/adjust (行级改判, 未封账);
//   POST /monthly/recalc (单人行内) 与 /recalc-group (顶部「重算当前组」, 点 attendance.monthly.recalc;
//     组内有已确认成员时服务端先拒, 视图确认后带 acknowledgeConfirmed 重提);
//   POST /monthly/notify (顶部「一键下发」= 当前组全员邀请; 表内勾选批量 = 只发勾中人/催办未确认; 均带 groupId, 点 attendance.monthly.confirm);
//   POST /monthly/export → xlsx 两页 (N月 网格 + 年假统计) 受控下载。
// pending 补拉模式照 index.vue 打卡日结页签: 连续改筛选时在飞请求收尾后按最新条件补拉一次, 保证末次落表。
// 写动作全走 coding-write-modal: submitWithToast 收口, 拒因原句上屏, 成功刷新列表。
// 列表走 OaTable 服务端模式 (列表控件统一刀 2026-11-09 刀1): 行按钮收编 actions 列 ——
// 未封账行 明细/重算/改判/代确认, 已封账行只留明细 (锁月后端同样拒); 封账/解封上提为组×月表头动作。
import { computed, onMounted, reactive, ref, shallowRef, watch } from 'vue'
import { Bell, Download, MailCheck, RefreshCw } from 'lucide-vue-next'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import NotifyBadge from '@/components/NotifyBadge.vue'
import AttendanceMonthlyDetailDrawer from '@/components/AttendanceMonthlyDetailDrawer.vue'
import AttendanceMonthlyAdjustModal from '@/components/AttendanceMonthlyAdjustModal.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import { useServerTableFilter } from '@/composables/useServerTableFilter'
import {
  ATT_GROUP_OPTIONS, ATT_MONTHLIES, CONFIRM_STATES, confirmBadge, countMinutesText, hasMonthlyException,
  loadAttendanceGroupOptions,
  loadAttendanceMonthlies, MONTH_OPTIONS, recalcAttendanceMonthly,
  type AttendanceMonthlyQuery, type AttendanceMonthlyRow,
} from '@/data/attendance'
import {
  confirmStatusLabel,
  queryAttendanceMonthlyFacets,
  sealedLabel,
} from '@/data/attendanceHeaderFilter'
import {
  AttendanceGroupRecalcConfirmedError, confirmAttendanceMonthly, exportAttendanceMonthlyXlsx, minutesText,
  NOTIFY_ACTION, notifyAttendanceMonthly, recalcAttendanceMonthlyGroup, sealAttendanceGroupMonth,
} from '@/data/attendanceMonthly'
import {
  countMinutesTip, LATE_EARLY_COUNT_TIP, LEAVE_MINUTES_TIP, leaveBreakdownText,
} from '@/data/attendanceMonthlyView'
import { PT } from '@/permPoints'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const auth = useAuthStore()

// 默认年月 = 今天 (种子数据 2026-10, 打开即对账; todayText 单源不裸拼)
const now = todayText()
const monthly = reactive<AttendanceMonthlyQuery>({
  year: now.slice(0, 4),
  month: String(Number(now.slice(5, 7))),
  groupId: '',
  departmentId: '',
  hasException: '',
  page: 1,
  size: 20,
})
const yearInput = ref(monthly.year)

// 考勤组筛选下拉 (数据源单源: ATT_GROUP_OPTIONS 候选台账; 默认第一个启用组, 组切换即查)
const groupOpts = computed(() => ATT_GROUP_OPTIONS.map((g) => ({ v: g.id, t: g.name + (g.enabled ? '' : '（停用）') })))
const selectedGroupName = computed(() => ATT_GROUP_OPTIONS.find((g) => g.id === monthly.groupId)?.name ?? '')
const monthText = computed(() => (monthly.month ? `${monthly.year}-${String(Number(monthly.month)).padStart(2, '0')}` : monthly.year))
/** 当前读面是否整组已封账 (行自带组×月封账态; 空表 = 未封账, 封账由服务端前置校验点名拒) */
const sealedNow = computed(() => ATT_MONTHLIES.rows.length > 0 && ATT_MONTHLIES.rows.every((r) => r.sealed))

function onGroupChange(v: string): void {
  monthly.groupId = v
}

function commitYear(): void {
  monthly.year = yearInput.value.trim()
}

// 月份选择挂 OaSelect; 仅异常切为顶栏快捷胶囊
const monthOpts = [
  { v: '', t: '全年' },
  ...MONTH_OPTIONS.map((m) => ({ v: String(m.code), t: m.label })),
]
function onMonthChange(v: string): void {
  monthly.month = v
}
function toggleHasException(): void {
  monthly.hasException = monthly.hasException === 'true' ? '' : 'true'
}

function clearExtraFilter(): void {
  monthly.hasException = ''
}

/** 勾选集剔除已不在当前页的幽灵键 (重拉后旧行键无法取消勾选, 会让批量带上不可见的人) */
watch(() => ATT_MONTHLIES.rows, (rows) => {
  const live = new Set(rows.map((r) => r.employeeId))
  pickedEmployees.value = pickedEmployees.value.filter((k) => live.has(String(k)))
})

// ──── 单人月重算 (行内) ────
const rowBusy = shallowRef('')

/**
 * 单人重算: 该月存在人事改判时后端默认拒 ATT-1102 (防无声冲销人工终值) ——
 * 命中即弹 ConfirmBox 说清「会覆盖改判」, 用户确认后再带 overrideAdjust=true 重发。
 */
async function recalcRow(row: AttendanceMonthlyRow): Promise<void> {
  if (rowBusy.value) return
  rowBusy.value = row.employeeId
  const act = (override: boolean): Promise<void> => recalcAttendanceMonthly({
    employeeId: row.employeeId,
    year: String(row.statYear),
    month: String(row.statMonth),
    overrideAdjust: override || undefined,
  })
  const ok = await submitWithToast(() => act(false), '月汇总已重算')
  if (!ok && await askOverwriteAdjust(`${row.employeeName || row.employeeId} · ${row.statYear}-${String(row.statMonth).padStart(2, '0')}`)) {
    await submitWithToast(() => act(true), '月汇总已重算（改判已覆盖）')
  }
  rowBusy.value = ''
}

/** 改判覆盖确认 (单人/全组共用): 目标描述 + 显式覆盖才继续; null = 不覆盖 */
const overwriteTarget = shallowRef('')
let overwriteResolve: ((ok: boolean) => void) | null = null
function askOverwriteAdjust(target: string): Promise<boolean> {
  overwriteTarget.value = target
  return new Promise<boolean>((resolve) => {
    overwriteResolve = resolve
  })
}
function settleOverwrite(ok: boolean): void {
  overwriteResolve?.(ok)
  overwriteResolve = null
  overwriteTarget.value = ''
}

// ──── 整组封账/解封 (V292: 只到考勤组×月维度, 行级封账/财务落档已下线) ────
function ymOf(row: AttendanceMonthlyRow): { employeeId: string; year: string; month: string } {
  return { employeeId: row.employeeId, year: String(row.statYear), month: String(row.statMonth) }
}

/** 封账前确认 (干跑比对与四类前置全在服务端, 失败原句点名上屏) */
const sealOpen = shallowRef(false)
const sealBusy = shallowRef(false)
function askSeal(): void {
  if (!monthly.groupId || !monthly.year || !monthly.month || sealedNow.value || sealBusy.value) return
  sealOpen.value = true
}
async function runSeal(): Promise<void> {
  if (sealBusy.value || !monthly.groupId || !monthly.year || !monthly.month) return
  sealBusy.value = true
  const ok = await submitWithToast(
    () => sealAttendanceGroupMonth({ groupId: monthly.groupId, year: monthly.year, month: monthly.month }, { ...monthly }),
    '本月考勤已封账',
  )
  sealBusy.value = false
  if (ok) sealOpen.value = false
}

const actionOpen = shallowRef(false)
const actionMode = shallowRef<'adjust' | 'unseal'>('adjust')
const actionRow = shallowRef<AttendanceMonthlyRow | null>(null)
function openAdjust(row: AttendanceMonthlyRow): void {
  actionRow.value = row
  actionMode.value = 'adjust'
  actionOpen.value = true
}
/** 整组解封入口 (封账后显示; 理由必填 → POST /monthly/unseal) */
function openUnseal(): void {
  if (!monthly.groupId || !monthly.year || !monthly.month || !sealedNow.value) return
  actionRow.value = null
  actionMode.value = 'unseal'
  actionOpen.value = true
}

/** 行级代确认 (D28): 未封账且未确认行; 后端先兜底重算, 确认人 = 操作人 */
async function confirmRow(row: AttendanceMonthlyRow): Promise<void> {
  if (rowBusy.value || row.sealed) return
  rowBusy.value = row.employeeId
  await submitWithToast(() => confirmAttendanceMonthly(ymOf(row), { ...monthly }), '本月考勤已代确认')
  rowBusy.value = ''
}

// ──── 当前组月重算 (顶部; 封账月禁重算; 已确认者由服务端点名预检) ────
const groupBusy = shallowRef(false)
const recalcConfirm = shallowRef(false)
let recalcConfirmResolve: ((ok: boolean) => void) | null = null
/** 已确认预检确认 (服务端 ATT-1115 拒后): 用户看清「会退回未确认」才继续 */
function askRecalcConfirm(): Promise<boolean> {
  recalcConfirm.value = true
  return new Promise<boolean>((resolve) => {
    recalcConfirmResolve = resolve
  })
}
function settleRecalcConfirm(ok: boolean): void {
  recalcConfirmResolve?.(ok)
  recalcConfirmResolve = null
  recalcConfirm.value = false
}

/**
 * 重算当前组 (顶部按钮): 目标 = 顶部已选考勤组。服务端两道确认闸任一命中即逐轮弹框 ——
 * 已确认成员 (ATT-1115, 确认后带 acknowledgeConfirmed=true) 与人事改判 (ATT-1102, 确认后带
 * overrideAdjust=true); 两闸同时存在时逐轮重提, 各自确认一次。
 */
async function requestRecalcGroup(): Promise<void> {
  if (groupBusy.value || sealedNow.value) return
  if (!monthly.groupId || !monthly.year || !monthly.month) {
    toast('考勤组与年月未选全，未重算', 'warn')
    return
  }
  groupBusy.value = true
  let overridesAdjust = false
  let acknowledgesConfirmed = false
  try {
    for (let round = 0; round < 3; round++) {
      // 对象属性躲 TS 闭包置位后的 CFA 窄化 (type-aware no-unnecessary-condition)
      const confirmedGate = { hit: false }
      const ok = await submitWithToast(async () => {
        try {
          await recalcAttendanceMonthlyGroup(
            monthly.groupId, monthly.year, monthly.month, overridesAdjust, acknowledgesConfirmed,
          )
        } catch (e) {
          if (e instanceof AttendanceGroupRecalcConfirmedError) confirmedGate.hit = true
          throw e
        }
      }, '当前考勤组月汇总已重算')
      if (ok) return
      if (confirmedGate.hit) {
        // 已确认预检只放行一次: 已带 ack 仍命中 = 服务端状态在变, 不再递归弹框
        if (acknowledgesConfirmed || !await askRecalcConfirm()) return
        acknowledgesConfirmed = true
      } else {
        // 改判覆盖位 (ATT-1102 先例): 本轮弹覆盖确认, 已覆盖仍失败即弃
        if (overridesAdjust) return
        const target = `${selectedGroupName.value || '当前考勤组'} · ${monthly.year}-${String(Number(monthly.month)).padStart(2, '0')}`
        if (!await askOverwriteAdjust(target)) return
        overridesAdjust = true
      }
    }
  } finally {
    groupBusy.value = false
  }
}

// ──── 导出 xlsx (两页: N月 人×日网格 + 年假统计, 对齐考勤月报模板) ────
const exportBusy = shallowRef(false)
async function exportXlsx(): Promise<void> {
  if (exportBusy.value) return
  exportBusy.value = true
  await submitWithToast(() => exportAttendanceMonthlyXlsx({
    ...monthly,
    colFilters: monthlyFilter.colFilters.value,
    sort: monthlyFilter.sort.value,
  }), '月报 xlsx 已导出')
  exportBusy.value = false
}

// ──── 月度确认下发 (V149: 一键 = 当前组全员邀请; 批量 = 组内只发勾中人; 桥接缺失跳过, 返回投递人数) ────
const notifyBusy = shallowRef(false)

/** 顶部「一键下发」: 只发当前选中考勤组 (不再整月全组通发; 封账组后端拒, 前端同判禁用) */
async function notifyConfirm(): Promise<void> {
  if (notifyBusy.value || sealedNow.value || !monthly.groupId) return
  notifyBusy.value = true
  await submitWithToast(() => notifyAttendanceMonthly(monthly.year, monthly.month, NOTIFY_ACTION.send, monthly.groupId), '确认邀请已下发')
  notifyBusy.value = false
}

/** 批量下发确认: 组内只发勾中的员工, 成功文案带实际投递人数 (submitWithToast 只回 boolean, 人数经闭包取) */
async function notifyPicked(): Promise<void> {
  if (notifyBusy.value || sealedNow.value || !monthly.groupId || !pickedEmployees.value.length) return
  notifyBusy.value = true
  const ids = pickedEmployees.value.map((k) => String(k))
  let sent = 0
  const ok = await submitWithToast(async () => {
    sent = await notifyAttendanceMonthly(monthly.year, monthly.month, NOTIFY_ACTION.send, monthly.groupId, ids)
  }, '')
  if (ok) {
    toast(`已向 ${sent} 人下发`)
    pickedEmployees.value = []
  }
  notifyBusy.value = false
}

/** 提醒未确认: 组内勾中人交给后端过滤, 已确认者不发 (前端不筛; 封账组禁用) */
async function remindPicked(): Promise<void> {
  if (notifyBusy.value || sealedNow.value || !monthly.groupId || !pickedEmployees.value.length) return
  notifyBusy.value = true
  const ids = pickedEmployees.value.map((k) => String(k))
  let sent = 0
  const ok = await submitWithToast(async () => {
    sent = await notifyAttendanceMonthly(monthly.year, monthly.month, NOTIFY_ACTION.remind, monthly.groupId, ids)
  }, '')
  if (ok) {
    toast(`已向 ${sent} 人发送确认提醒`)
    pickedEmployees.value = []
  }
  notifyBusy.value = false
}

// ──── 单人明细抽屉 ────
const detailOpen = shallowRef(false)
const detailEmp = shallowRef('')
const detailYear = shallowRef('')
const detailMonth = shallowRef('')
function openDetail(row: AttendanceMonthlyRow): void {
  detailEmp.value = row.employeeId
  detailYear.value = String(row.statYear)
  detailMonth.value = String(row.statMonth)
  detailOpen.value = true
}

// ──── 月报表列 (九档 + 请假/加班/公差 min + 封账态; 迟到/早退「次(分)」合并显示) ────
const dashOr = (n: number): string => (n ? String(n) : '—')

/**
 * 行按钮: 动作集合吃后端 nextActions (V292 单一判据); 缺省 (老数据/未下发) 回落态推。
 * 未封账 明细/重算/改判/代确认 (代确认仅未确认行), 已封账 只留明细。
 */
const ROW_ACT_META: Record<string, OaRowAct> = {
  detail: { k: 'detail', t: '明细', icon: 'eye' },
  recalc: { k: 'recalc', t: '重算', icon: 'refresh', title: '按月报现行规则重算本月（存在人事改判时会先要求确认覆盖；重算会让已确认者退回未确认）' },
  adjust: { k: 'adjust', t: '改判', icon: 'pencil', title: '人工改一列计数并留痕；改判即该月终值，未封账月重算会跳过' },
  confirm: { k: 'confirm', t: '代确认', icon: 'check', title: '代员工确认本月考勤（后端先兜底重算，确认人 = 操作人）；已封账不可代确认' },
}

function monthlyActs(row: AttendanceMonthlyRow): OaRowAct[] {
  const busy = rowBusy.value === row.employeeId
  const keys = row.nextActions.length ? row.nextActions : actsFallback(row)
  return keys
    // 已封账月只留明细 (下发/重算/改判/代确认全由后端拒, 前端同判隐藏)
    .filter((k) => !row.sealed || k === 'detail')
    .map((k) => ROW_ACT_META[k])
    .filter((a): a is OaRowAct => Boolean(a))
    // 代确认挂 attendance.monthly.confirm 点闸 (后端 nextActions 不带权限面)
    .filter((a) => a.k !== 'confirm' || auth.hasPoint(PT['attendance.monthly.confirm']))
    .map((a) => (a.k === 'detail' ? a : { ...a, disabled: busy }))
}

/** nextActions 未下发时的态推回落 (老后端兼容; 新后端恒下发) */
function actsFallback(row: AttendanceMonthlyRow): string[] {
  if (row.sealed) return ['detail']
  const keys = ['detail', 'recalc', 'adjust']
  if (row.confirmStatus === CONFIRM_STATES.unconfirmed) keys.push('confirm')
  return keys
}

function onMonthlyAct(row: AttendanceMonthlyRow, k: string): void {
  if (k === 'detail') openDetail(row)
  else if (k === 'recalc') void recalcRow(row)
  else if (k === 'adjust') openAdjust(row)
  else if (k === 'confirm') void confirmRow(row)
}

const monthlyCols: OaCol<AttendanceMonthlyRow>[] = [
  { key: 'employee', title: '员工', strong: true, filterType: 'enum', filterValue: (r) => r.employeeId, text: (r) => r.employeeName || r.employeeId }, // cell-employee 槽: 异常红点 + 姓名
  { key: 'ym', title: '年月', filterType: 'month', text: (r) => `${r.statYear}-${String(r.statMonth).padStart(2, '0')}` },
  { key: 'shouldDays', title: '应出勤', num: true, filterType: 'num', text: (r) => `${r.shouldDays} 天` },
  { key: 'attendDays', title: '实出勤', num: true, filterType: 'num', text: (r) => `${r.attendDays} 天` },
  { key: 'late', title: '迟到', num: true, filterType: 'num', filterValue: (r) => r.lateCount, thTip: LATE_EARLY_COUNT_TIP, text: (r) => countMinutesText(r.lateCount, r.lateMinutes), tip: (r) => countMinutesTip(r.lateCount, r.lateMinutes) },
  { key: 'early', title: '早退', num: true, filterType: 'num', filterValue: (r) => r.earlyCount, thTip: LATE_EARLY_COUNT_TIP, text: (r) => countMinutesText(r.earlyCount, r.earlyMinutes), tip: (r) => countMinutesTip(r.earlyCount, r.earlyMinutes) },
  { key: 'missCardCount', title: '缺卡', num: true, filterType: 'num', text: (r) => dashOr(r.missCardCount) },
  { key: 'absentDays', title: '旷工', num: true, filterType: 'num', text: (r) => (r.absentDays ? `${r.absentDays} 天` : '—') },
  {
    key: 'leaveMinutes',
    title: '请假/min',
    num: true,
    filterType: 'num',
    thTip: LEAVE_MINUTES_TIP,
    text: (r) => dashOr(r.leaveMinutes),
    // 刀 B: tip 消费后端 leaveBreakdown (全假种, 含年假), 不在前端重新聚合; 空表 = 该月未按新口径重算
    tip: (r) => leaveBreakdownText(r.leaveBreakdown),
  },
  {
    key: 'overtimeMinutes',
    title: '加班/min',
    num: true,
    filterType: 'num',
    thTip: '入账加班分钟（审批通过且下班卡已有，1:1 转调休）',
    text: (r) => dashOr(r.overtimeMinutes),
    tip: (r) => (r.overtimePayMinutes ? `封账折加班补助 ${minutesText(r.overtimePayMinutes)}` : ''),
  },
  { key: 'tripMinutes', title: '公差/min', num: true, filterType: 'num', thTip: '公差分钟（出差/外出审批通过）', text: (r) => dashOr(r.tripMinutes) },
  {
    key: 'confirmStatusText',
    title: '确认',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => String(r.confirmStatus),
    filterLabel: confirmStatusLabel,
    tone: (r) => confirmBadge(r.confirmStatus),
    text: (r) => r.confirmStatusText || '未确认',
  },
  {
    key: 'sealed',
    title: '封账',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => String(Boolean(r.sealed)),
    filterLabel: sealedLabel,
    thTip: '考勤组×月整组封账：封账后锁定本月考勤并允许计薪（解封需填理由）',
    tone: (r) => (r.sealed ? 'up' : 'mute'),
    text: (r) => (r.sealed ? '已封账' : '未封账'),
    tip: (r) => (r.sealedAt ? `封账 ${r.sealedAt}` : ''),
  },
  { key: 'op', title: '操作', type: 'actions', acts: monthlyActs },
]

const monthlyFilter = useServerTableFilter<AttendanceMonthlyRow>({
  cols: () => monthlyCols,
  total: () => ATT_MONTHLIES.total,
  topFilterKey: () => [monthly.year, monthly.month, monthly.groupId, monthly.hasException],
  immediate: false,
  loadPage: async (q) => {
    monthly.page = q.page
    monthly.size = q.pageSize
    await loadAttendanceMonthlies({
      ...monthly,
      colFilters: q.colFilters,
      sort: q.sort,
    })
    monthlyFilter.seedLabels(
      'employee',
      ATT_MONTHLIES.rows
        .filter((r) => r.employeeId && r.employeeName)
        .map((r) => [r.employeeId, r.employeeName] as const),
    )
  },
  loadFacets: (colKey, kw, activeFilters) =>
    queryAttendanceMonthlyFacets(monthly, colKey, kw, activeFilters),
  onError: (e) => {
    toast(e instanceof Error && e.message ? e.message : '读取月报表失败，请重试', 'err')
  },
})

const pickedEmployees = monthlyFilter.selected

/**
 * 行键 = 员工档案 id (批量下发/催办直接按人); 全年视图同一员工跨月多行会撞键,
 * 故全年的键退化为月行 id, 且勾选列只在单月视图出现 (下发接口本就要求年月)。
 */
function rowIdOf(r: AttendanceMonthlyRow): string {
  return monthly.month ? r.employeeId : r.id
}

/** 进页: 组候选换水 (数据源单源) → 默认第一个启用组 → 首查; 候选失败照读面口径 toast 不阻断 */
async function boot(): Promise<void> {
  try {
    await loadAttendanceGroupOptions()
    monthly.groupId = ATT_GROUP_OPTIONS.find((g) => g.enabled)?.id ?? ''
  } catch (e) {
    toast(e instanceof Error && e.message ? e.message : '读取考勤组失败，请重试', 'err')
  }
  await monthlyFilter.reload()
}

const hasTopbarActions = useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    {
      id: 'att-mon-export',
      label: exportBusy.value ? '导出中…' : '导出 xlsx',
      icon: Download,
      disabled: exportBusy.value || !monthly.year || !monthly.month,
      onClick: () => { void exportXlsx() },
    },
  ]
  if (auth.hasPoint(PT['attendance.monthly.confirm'])) {
    items.push({
      id: 'att-mon-notify',
      label: notifyBusy.value ? '下发中…' : '一键下发',
      icon: MailCheck,
      disabled: notifyBusy.value || !monthly.groupId || !monthly.year || !monthly.month || sealedNow.value,
      onClick: () => { void notifyConfirm() },
    })
  }
  items.push({
    id: 'att-mon-recalc',
    label: groupBusy.value ? '重算中…' : '重算当前组',
    icon: RefreshCw,
    primary: true,
    disabled: groupBusy.value || sealedNow.value || !monthly.groupId || !monthly.year || !monthly.month,
    onClick: requestRecalcGroup,
  })
  return items
}))

onMounted(() => {
  void boot()
})
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col gap-3">
    <!-- 组×月封账态 + 批量下发/催办动作条 -->
    <div
      v-if="(monthly.year && monthly.month && monthly.groupId) || pickedEmployees.length"
      class="card flex flex-none flex-wrap items-center gap-3 px-4 py-2.5 text-[12.5px] text-ink-2"
    >
      <template v-if="monthly.year && monthly.month && monthly.groupId">
        <div
          class="flex flex-wrap items-center gap-2"
          data-test="seal-head"
        >
          <span class="font-semibold text-ink">{{ selectedGroupName || '考勤组' }} · {{ monthText }}</span>
          <span
            class="badge"
            :class="sealedNow ? 'up' : 'mute'"
            data-test="seal-badge"
          >{{ sealedNow ? '已封账' : '未封账' }}</span>
          <button
            v-if="auth.hasPoint(PT['attendance.monthly.seal']) && !sealedNow"
            v-oa-tip="'封账后将锁定本月考勤并允许计薪（该组本月无在册成员时不可封账）'"
            class="btn sm"
            :disabled="sealBusy || !ATT_MONTHLIES.rows.length"
            data-test="seal-btn"
            @click="askSeal"
          >
            封账本月
          </button>
          <button
            v-if="auth.hasPoint(PT['attendance.monthly.seal']) && sealedNow"
            v-oa-tip="'整组解封本月考勤（理由必填；解封不清各人确认状态）'"
            class="btn sm"
            data-test="unseal-btn"
            @click="openUnseal"
          >
            解封
          </button>
        </div>
      </template>

      <div
        v-if="pickedEmployees.length"
        class="ml-auto flex flex-wrap items-center gap-2 rounded-[9px] bg-info-soft px-3 py-1"
      >
        <span class="font-semibold text-ink">已选 {{ pickedEmployees.length }} 人</span>
        <button
          class="btn sm"
          :disabled="!pickedEmployees.length || notifyBusy || sealedNow || !monthly.groupId"
          :title="sealedNow
            ? '本月已封账，不可再下发确认邀请'
            : (!monthly.groupId ? '未选定考勤组，暂不能下发' : `向当前组勾选的 ${pickedEmployees.length} 人发送确认邀请（未绑定账号的员工跳过）`)"
          @click="notifyPicked"
        >
          <MailCheck class="mr-1 h-3.5 w-3.5" />{{ notifyBusy ? '下发中…' : '批量下发确认' }}
        </button>
        <button
          v-oa-tip="sealedNow
            ? '本月已封账，不可再发送提醒'
            : (!monthly.groupId ? '未选定考勤组，暂不能发送提醒' : '向当前组勾选人员中尚未确认的员工发送提醒（已确认的自动跳过）')"
          class="btn sm"
          :disabled="!pickedEmployees.length || notifyBusy || sealedNow || !monthly.groupId"
          @click="remindPicked"
        >
          <Bell class="mr-1 h-3.5 w-3.5" />提醒未确认
        </button>
        <button
          class="text-[12.5px] font-semibold text-accent"
          @click="pickedEmployees = []"
        >
          取消选择
        </button>
      </div>
    </div>

    <ListPane
      v-model:page="monthlyFilter.page.value"
      v-model:page-size="monthlyFilter.pageSize.value"
      v-model:selected="pickedEmployees"
      v-model:col-filters="monthlyFilter.colFilters.value"
      v-model:sort="monthlyFilter.sort.value"
      header-filter
      :cols="monthlyFilter.visibleCols.value"
      :rows="ATT_MONTHLIES.rows"
      :total="ATT_MONTHLIES.total"
      :row-key="rowIdOf"
      :selectable="Boolean(monthly.groupId) && Boolean(monthly.month) && !sealedNow && auth.hasPoint(PT['attendance.monthly.confirm'])"
      :conflict-cols="monthlyFilter.conflictCols.value"
      :facet-loader="monthlyFilter.facetLoader"
      :filter-epoch="monthlyFilter.filterEpoch.value"
      :has-extra-active="monthly.hasException === 'true'"
      empty-text="该筛选下暂无月汇总"
      @reset="clearExtraFilter"
      @act="onMonthlyAct"
    >
      <template #top-left>
        <div class="flex flex-wrap items-center gap-2">
          <input
            v-model="yearInput"
            class="inp h-9 iw-s text-[13px]"
            type="number"
            placeholder="年份"
            @change="commitYear"
            @keyup.enter="commitYear"
          >
          <OaSelect
            class="iw-s"
            size="md"
            :options="monthOpts"
            :model-value="monthly.month"
            @update:model-value="onMonthChange"
          />
          <OaSelect
            class="iw-m"
            size="md"
            placeholder="全部考勤组"
            :options="groupOpts"
            :model-value="monthly.groupId"
            @update:model-value="onGroupChange"
          />
          <button
            type="button"
            class="btn sm"
            :class="monthly.hasException === 'true' ? 'primary' : ''"
            @click="toggleHasException"
          >
            仅异常
          </button>
        </div>
      </template>

      <template
        v-if="!hasTopbarActions"
        #top-right
      >
        <div class="flex flex-wrap items-center gap-2">
          <button
            class="btn sm"
            :disabled="exportBusy || !monthly.year || !monthly.month"
            :title="!monthly.year || !monthly.month ? '未选定年份与月份，暂不能导出' : '导出 xlsx 两页：人×日网格 + 年假统计（对齐考勤月报模板）'"
            @click="exportXlsx"
          >
            <Download class="mr-1 h-3.5 w-3.5" />{{ exportBusy ? '导出中…' : '导出 xlsx' }}
          </button>
          <button
            v-if="auth.hasPoint(PT['attendance.monthly.confirm'])"
            class="btn sm"
            :disabled="notifyBusy || !monthly.groupId || !monthly.year || !monthly.month || sealedNow"
            :title="sealedNow
              ? '本月已封账，不可再下发确认邀请'
              : (!monthly.groupId
                ? '未选定考勤组，暂不能下发'
                : (!monthly.year || !monthly.month ? '未选定年份与月份，暂不能下发' : '向当前考勤组所选年月月报成员发送确认邀请'))"
            @click="notifyConfirm"
          >
            <MailCheck class="mr-1 h-3.5 w-3.5" />{{ notifyBusy ? '下发中…' : '一键下发' }}
          </button>
          <button
            class="btn sm blue"
            :disabled="groupBusy || sealedNow || !monthly.groupId || !monthly.year || !monthly.month"
            :title="sealedNow
              ? '本月已封账，不可再重算（先解封）'
              : (!monthly.groupId
                ? '未选定考勤组，暂不能重算'
                : (!monthly.year || !monthly.month ? '未选定年份与月份，暂不能重算' : '对当前考勤组按所选年月重算月汇总'))"
            @click="requestRecalcGroup"
          >
            <RefreshCw class="mr-1 h-3.5 w-3.5" />{{ groupBusy ? '重算中…' : '重算当前组' }}
          </button>
        </div>
      </template>

      <template #cell-employee="{ row }">
        <NotifyBadge
          v-if="hasMonthlyException(row)"
          class="mr-1 align-middle"
          title="含异常档"
        />
        {{ row.employeeName || row.employeeId }}
      </template>
    </ListPane>

    <AttendanceMonthlyDetailDrawer
      v-model:open="detailOpen"
      :employee-id="detailEmp"
      :year="detailYear"
      :month="detailMonth"
    />
    <AttendanceMonthlyAdjustModal
      v-model:open="actionOpen"
      :row="actionRow"
      :mode="actionMode"
      :query="monthly"
      :group-id="monthly.groupId"
      :group-name="selectedGroupName"
      :year="monthly.year"
      :month="monthly.month"
    />

    <!-- 整组封账确认 (V292: 干跑比对/前置校验在服务端, 失败原句点名上屏) -->
    <ConfirmBox
      v-if="sealOpen"
      title="确认封账"
      consequence="封账后将锁定本月考勤并允许计薪"
      ok-text="确认封账"
      :busy="sealBusy"
      @close="sealOpen = false"
      @ok="runSeal"
    />
    <!-- 重算当前组涉已确认者: 服务端 ATT-1115 拒绝后, 用户确认退回未确认再带 ack 重提 (D12/D15) -->
    <ConfirmBox
      v-if="recalcConfirm"
      title="重算会退回已确认人员"
      consequence="该组有已确认人员，重算将退回未确认，确认继续？"
      ok-text="确认重算"
      @close="settleRecalcConfirm(false)"
      @ok="settleRecalcConfirm(true)"
    />
    <!-- 改判覆盖确认 (刀 B 防错⑫): 重算被 ATT-1102 拒后, 用户显式覆盖才继续 -->
    <ConfirmBox
      v-if="overwriteTarget"
      title="重算会覆盖人事改判"
      :consequence="`「${overwriteTarget}」存在人事改判。重算按现行规则重算该范围，改判的人工终值会被冲销（留痕仍可查）。`"
      ok-text="覆盖并重算"
      @close="settleOverwrite(false)"
      @ok="settleOverwrite(true)"
    />
  </div>
</template>
