// 基地门户「考勤看板」与「三合一统一录入弹窗」纯逻辑模型（ADR 0031 / 03 号工单）
// 1. 通用月份选择器（不限定时间范围，仅校验 YYYY-MM 合法性）。
// 2. 6 色月度大日历（正常 / 迟到早退 / 缺卡 / 请假调休 / 旷工 / 放休，格内无产量行）。
// 3. 每日出勤堆叠柱图（Top 5 折叠图例 + 展开 + 单项高亮）与纯图形环形饼图（超 5 项归并为「其他任务（N 项）」）。
// 4. 周汇总与打卡明细公共网格列定义（底部合计尾行 + 纯底色无胶囊）。
// 5. 三合一统一录入弹窗：四入口（批量录入 / 日历格 / 下班打卡 / 打卡明细）筛选锁定约束、
//    工时 0.5h 步长自动求和禁手填（≤ 24h）、可选填产量、审批通过锁定只读、驳回可重提、暂停/结束禁新增录入。
import type { GridColumn, GridTone } from '../../components/gridModel'
import type { BasePortalTaskRow, ProjectSyncStatus } from '../tasks/tasksModel'

export type AttendanceDayStatus = 'normal' | 'late' | 'miss' | 'leave' | 'absent' | 'rest'
export type EntryApprovalStatus = 'draft' | 'pending' | 'approved' | 'rejected'
export type UnifiedEntrySource = 'batch' | 'calendar' | 'clock_out' | 'detail'
export type AttendanceBoardViewMode = 'calendar' | 'detail'

export const HOUR_STEP = 0.5
export const MAX_DAILY_HOURS = 24

export const TASK_CHART_PALETTE: readonly string[] = [
  '#0b6fa8',
  '#2c7a62',
  '#d97706',
  '#4f46e5',
  '#0891b2',
  '#94a3b8',
]

export interface AttendanceStatusMeta {
  label: string
  bg: string
  border: string
  text: string
  tone: GridTone
  dashed?: boolean
}

export const ATTENDANCE_STATUS_META: Record<AttendanceDayStatus, AttendanceStatusMeta> = {
  normal: {
    label: '正常',
    bg: '#f4fbf8',
    border: '#2c7a62',
    text: '#1f6a52',
    tone: 'ok',
  },
  late: {
    label: '迟到 / 早退',
    bg: '#fef9e7',
    border: '#d97706',
    text: '#b45309',
    tone: 'warn',
  },
  miss: {
    label: '缺卡',
    bg: '#fff2f2',
    border: '#c0453c',
    text: '#b42318',
    tone: 'danger',
    dashed: true,
  },
  leave: {
    label: '请假 / 调休',
    bg: '#eef6fb',
    border: '#0b6fa8',
    text: '#0b6fa8',
    tone: 'info',
  },
  absent: {
    label: '旷工',
    bg: '#fde4e4',
    border: '#9b1c1c',
    text: '#9b1c1c',
    tone: 'danger',
  },
  rest: {
    label: '放休',
    bg: '#f4f6f8',
    border: '#cbd5e1',
    text: '#64748b',
    tone: 'muted',
  },
}

export const ENTRY_APPROVAL_LABELS: Record<EntryApprovalStatus, string> = {
  draft: '未提交',
  pending: '待审批',
  approved: '已通过',
  rejected: '已驳回',
}

export const ENTRY_SOURCE_LABELS: Record<UnifiedEntrySource, string> = {
  batch: '批量录入',
  calendar: '日历补录',
  clock_out: '下班打卡录入',
  detail: '打卡明细修改',
}

export interface AttendanceTaskSegment {
  taskId: string
  taskTitle: string
  projectId: string
  projectName: string
  projectCode: string
  projectStatus: ProjectSyncStatus
  unit: string
  hours: number
  yieldQty: number | null
  approvalStatus: EntryApprovalStatus
  rejectReason?: string
}

export interface AttendanceDayRecord {
  date: string
  /** 1 = 周一 ... 7 = 周日 */
  weekday: number
  status: AttendanceDayStatus
  clockInAt: string | null
  clockOutAt: string | null
  approvalStatus: EntryApprovalStatus
  rejectReason: string
  totalHours: number
  segments: AttendanceTaskSegment[]
  isRest: boolean
  isToday: boolean
  isFuture: boolean
}

export interface CalendarGridCell {
  key: string
  isBlank: boolean
  dateStr: string
  dayNum: number
  day: AttendanceDayRecord | null
}

export interface MonthlyKpiSummary {
  attendedDays: number
  workDays: number
  restDays: number
  lateDays: number
  missDays: number
  leaveDays: number
  absentDays: number
  totalHours: number
  avgHours: number
  pendingCount: number
  approvedCount: number
  rejectedCount: number
}

export interface TaskLegendItem {
  taskId: string
  label: string
  color: string
  totalHours: number
  isOther?: boolean
  mergedCount?: number
  mergedDetail?: string
}

export interface TaskLegendAndSeriesResult {
  allLegend: TaskLegendItem[]
  top5Legend: TaskLegendItem[]
  overflowLegend: TaskLegendItem[]
  donutSlices: TaskLegendItem[]
  totalHours: number
}

export interface WeeklySummaryItem {
  weekIndex: number
  label: string
  startDate: string
  endDate: string
  attendedDays: number
  workDays: number
  totalHours: number
  normalDays: number
  issueDays: number
}

export interface UnifiedEntryDraftLine {
  taskId: string
  taskTitle: string
  projectId: string
  projectName: string
  projectStatus: ProjectSyncStatus
  unit: string
  hours: number
  yieldQty: number | null
  approvalStatus: EntryApprovalStatus
  rejectReason: string
}

export interface UnifiedEntryModalState {
  source: UnifiedEntrySource
  dateLocked: boolean
  projectFilterLocked: boolean
  selectedDate: string
  selectedProjectIds: string[]
  isReadOnly: boolean
  readOnlyReason: string
  canResubmit: boolean
  clockInAt: string | null
  clockOutAt: string | null
  approvalStatus: EntryApprovalStatus
  rejectReason: string
  lines: UnifiedEntryDraftLine[]
}

export interface UnifiedEntryValidationResult {
  valid: boolean
  totalHours: number
  errors: string[]
  lineErrors: Record<string, string>
}

export interface AttendanceBoardMonthData {
  baseId: string
  month: string
  days: AttendanceDayRecord[]
  todayClockInAt: string | null
  todayClockOutAt: string | null
}

export interface PunchDetailRow {
  date: string
  weekdayText: string
  clockInText: string
  clockOutText: string
  status: AttendanceDayStatus
  statusText: string
  taskCount: number
  taskSummary: string
  totalHours: number
  totalYieldQty: number
  approvalStatus: EntryApprovalStatus
  approvalText: string
  rejectReason: string
  rawDay: AttendanceDayRecord
}

/** 通用月份校验（不限制起止年份，仅校验 YYYY-MM 合法格式） */
export function isValidMonthStr(ym: string): boolean {
  if (!/^\d{4}-\d{2}$/.test(ym)) return false
  const m = Number(ym.slice(5, 7))
  return m >= 1 && m <= 12
}

/** 获取指定月份自然日总数 */
export function getDaysInMonth(ym: string): number {
  const year = Number(ym.slice(0, 4))
  const month = Number(ym.slice(5, 7))
  return new Date(year, month, 0).getDate()
}

/** 计算指定日期星期几（1=周一 ... 7=周日） */
export function isoWeekdayOf(dateStr: string): number {
  const parts = dateStr.split('-').map(Number)
  const d = new Date(parts[0] ?? 2026, (parts[1] ?? 1) - 1, parts[2] ?? 1)
  const wd = d.getDay()
  return wd === 0 ? 7 : wd
}

export const WEEKDAY_SHORT = ['周一', '周二', '周三', '周四', '周五', '周六', '周日'] as const

/** 格式化打卡时间戳（严格保留精确到秒 YYYY-MM-DD HH:mm:ss） */
export function formatPunchTimestamp(raw: string | null | undefined): string {
  if (!raw) return '未打卡'
  const cleaned = String(raw).trim().replace('T', ' ').replace(/\.\d+.*$/, '').replace(/Z$/, '')
  return cleaned || '未打卡'
}

/** 将数值精确保留 1 位小数（避免浮点误差） */
export function roundHours(value: number): number {
  return Math.round(value * 10) / 10
}

/** 构建周一至周日对齐的月度大日历单元格（含前导/尾随空白格） */
export function getMonthCalendarCells(
  month: string,
  days: readonly AttendanceDayRecord[],
): CalendarGridCell[] {
  if (!isValidMonthStr(month)) return []
  const byDate = new Map<string, AttendanceDayRecord>()
  for (const d of days) {
    byDate.set(d.date, d)
  }
  const totalDays = getDaysInMonth(month)
  const firstWeekday = isoWeekdayOf(`${month}-01`)
  const leadingBlanks = firstWeekday - 1

  const cells: CalendarGridCell[] = []
  for (let i = 0; i < leadingBlanks; i++) {
    cells.push({
      key: `blank-pre-${i}`,
      isBlank: true,
      dateStr: '',
      dayNum: 0,
      day: null,
    })
  }
  for (let d = 1; d <= totalDays; d++) {
    const dd = String(d).padStart(2, '0')
    const dateStr = `${month}-${dd}`
    cells.push({
      key: dateStr,
      isBlank: false,
      dateStr,
      dayNum: d,
      day: byDate.get(dateStr) ?? null,
    })
  }
  while (cells.length % 7 !== 0) {
    cells.push({
      key: `blank-post-${cells.length}`,
      isBlank: true,
      dateStr: '',
      dayNum: 0,
      day: null,
    })
  }
  return cells
}

/** 计算月度 KPI 摘要 */
export function computeMonthlyKpi(days: readonly AttendanceDayRecord[]): MonthlyKpiSummary {
  let attendedDays = 0
  let workDays = 0
  let restDays = 0
  let lateDays = 0
  let missDays = 0
  let leaveDays = 0
  let absentDays = 0
  let totalHours = 0
  let pendingCount = 0
  let approvedCount = 0
  let rejectedCount = 0

  for (const d of days) {
    if (d.isRest || d.status === 'rest') {
      restDays++
    } else {
      workDays++
    }
    if (d.totalHours > 0) {
      attendedDays++
      totalHours += d.totalHours
    }
    if (d.status === 'late') lateDays++
    if (d.status === 'miss') missDays++
    if (d.status === 'leave') leaveDays++
    if (d.status === 'absent') absentDays++
    if (d.approvalStatus === 'pending') pendingCount++
    if (d.approvalStatus === 'approved') approvedCount++
    if (d.approvalStatus === 'rejected') rejectedCount++
  }

  const roundedTotal = roundHours(totalHours)
  const avgHours = attendedDays > 0 ? roundHours(roundedTotal / attendedDays) : 0
  return {
    attendedDays,
    workDays,
    restDays,
    lateDays,
    missDays,
    leaveDays,
    absentDays,
    totalHours: roundedTotal,
    avgHours,
    pendingCount,
    approvedCount,
    rejectedCount,
  }
}

/**
 * 统计任务工时分布：
 * - 每日堆叠柱图：返回完整按工时倒序图例、Top 5 默认展示图例、超 5 项折叠图例
 * - 纯图形悬浮环形饼图：超 5 项自动将尾部合并为「其他任务（N 项）」
 */
export function computeTaskLegendAndSeries(
  days: readonly AttendanceDayRecord[],
): TaskLegendAndSeriesResult {
  const map = new Map<string, { taskId: string; label: string; totalHours: number }>()
  for (const day of days) {
    for (const seg of day.segments) {
      const hours = Number(seg.hours) || 0
      if (hours <= 0) continue
      const existing = map.get(seg.taskId)
      if (existing) {
        existing.totalHours = roundHours(existing.totalHours + hours)
      } else {
        map.set(seg.taskId, {
          taskId: seg.taskId,
          label: seg.taskTitle || seg.projectName || seg.taskId,
          totalHours: roundHours(hours),
        })
      }
    }
  }

  const sorted = Array.from(map.values()).sort((a, b) => b.totalHours - a.totalHours)
  const allLegend: TaskLegendItem[] = sorted.map((item, idx) => ({
    taskId: item.taskId,
    label: item.label,
    color: TASK_CHART_PALETTE[idx % TASK_CHART_PALETTE.length] ?? '#94a3b8',
    totalHours: item.totalHours,
  }))

  const top5Legend = allLegend.slice(0, 5)
  const overflowLegend = allLegend.slice(5)

  let donutSlices: TaskLegendItem[]
  if (allLegend.length <= 5) {
    donutSlices = allLegend
  } else {
    const restSum = roundHours(overflowLegend.reduce((acc, item) => acc + item.totalHours, 0))
    const mergedDetail = overflowLegend.map((item) => `${item.label} ${item.totalHours}h`).join('、')
    donutSlices = [
      ...top5Legend,
      {
        taskId: '__other__',
        label: `其他任务（${overflowLegend.length} 项）`,
        color: '#94a3b8',
        totalHours: restSum,
        isOther: true,
        mergedCount: overflowLegend.length,
        mergedDetail,
      },
    ]
  }

  const totalHours = roundHours(allLegend.reduce((acc, item) => acc + item.totalHours, 0))
  return {
    allLegend,
    top5Legend,
    overflowLegend,
    donutSlices,
    totalHours,
  }
}

/** 按自然周（周一~周日）汇总工时与出勤状态 */
export function computeWeeklySummaries(days: readonly AttendanceDayRecord[]): WeeklySummaryItem[] {
  const sorted = [...days].sort((a, b) => a.date.localeCompare(b.date))
  if (sorted.length === 0) return []

  const weeks: WeeklySummaryItem[] = []
  let bucket: AttendanceDayRecord[] = []
  let prevWeekKey = ''

  const flush = (): void => {
    if (bucket.length === 0) return
    const idx = weeks.length + 1
    let attendedDays = 0
    let workDays = 0
    let totalHours = 0
    let normalDays = 0
    let issueDays = 0
    for (const d of bucket) {
      if (!d.isRest && d.status !== 'rest') workDays++
      if (d.totalHours > 0) {
        attendedDays++
        totalHours += d.totalHours
      }
      if (d.status === 'normal') normalDays++
      if (d.status === 'late' || d.status === 'miss' || d.status === 'absent') issueDays++
    }
    weeks.push({
      weekIndex: idx,
      label: `第 ${idx} 周`,
      startDate: bucket[0]!.date,
      endDate: bucket[bucket.length - 1]!.date,
      attendedDays,
      workDays,
      totalHours: roundHours(totalHours),
      normalDays,
      issueDays,
    })
    bucket = []
  }

  const mondayKeyOf = (dateStr: string): string => {
    const parts = dateStr.split('-').map(Number)
    const dt = new Date(parts[0] ?? 2026, (parts[1] ?? 1) - 1, parts[2] ?? 1)
    const wd = dt.getDay() === 0 ? 7 : dt.getDay()
    dt.setDate(dt.getDate() - (wd - 1))
    const y = dt.getFullYear()
    const m = String(dt.getMonth() + 1).padStart(2, '0')
    const d = String(dt.getDate()).padStart(2, '0')
    return `${y}-${m}-${d}`
  }

  for (const day of sorted) {
    const key = mondayKeyOf(day.date)
    if (prevWeekKey && key !== prevWeekKey) {
      flush()
    }
    prevWeekKey = key
    bucket.push(day)
  }
  flush()
  return weeks
}

/** 计算工时行自动合计（禁止手填总工时） */
export function sumEntryHours(lines: readonly { hours: number }[]): number {
  const sum = lines.reduce((acc, line) => acc + (Number.isFinite(line.hours) ? line.hours : 0), 0)
  return roundHours(sum)
}

/** 构建三合一统一录入弹窗初始状态（四入口筛选锁定与审批状态约束） */
export function buildUnifiedEntryModalState(params: {
  source: UnifiedEntrySource
  targetDate: string
  projectIds?: readonly string[]
  dayRecord?: AttendanceDayRecord | null
  tasks: readonly BasePortalTaskRow[]
}): UnifiedEntryModalState {
  const { source, targetDate, projectIds, dayRecord, tasks } = params
  const isBatch = source === 'batch'
  const allProjectIds = Array.from(new Set(tasks.map((t) => t.projectId).filter(Boolean)))
  const selectedProjectIds = isBatch
    ? allProjectIds
    : projectIds && projectIds.length > 0
      ? [...projectIds]
      : dayRecord && dayRecord.segments.length > 0
        ? Array.from(new Set(dayRecord.segments.map((s) => s.projectId).filter(Boolean)))
        : allProjectIds

  const approvalStatus: EntryApprovalStatus = dayRecord?.approvalStatus ?? 'draft'
  const isReadOnly = approvalStatus === 'approved'
  const canResubmit = approvalStatus === 'rejected'
  const readOnlyReason = isReadOnly ? '当日记录已审批通过，锁定只读' : ''

  const segByTask = new Map<string, AttendanceTaskSegment>()
  if (dayRecord) {
    for (const seg of dayRecord.segments) {
      segByTask.set(seg.taskId, seg)
    }
  }

  const lines: UnifiedEntryDraftLine[] = tasks.map((task) => {
    const existing = segByTask.get(task.id)
    return {
      taskId: task.id,
      taskTitle: task.title,
      projectId: task.projectId,
      projectName: task.projectName,
      projectStatus: task.projectStatus,
      unit: task.unit || '件',
      hours: existing ? existing.hours : 0,
      yieldQty: existing ? existing.yieldQty : null,
      approvalStatus: existing ? existing.approvalStatus : approvalStatus,
      rejectReason: existing?.rejectReason ?? dayRecord?.rejectReason ?? '',
    }
  })

  return {
    source,
    dateLocked: !isBatch,
    projectFilterLocked: !isBatch,
    selectedDate: targetDate,
    selectedProjectIds,
    isReadOnly,
    readOnlyReason,
    canResubmit,
    clockInAt: dayRecord?.clockInAt ?? null,
    clockOutAt: dayRecord?.clockOutAt ?? null,
    approvalStatus,
    rejectReason: dayRecord?.rejectReason ?? '',
    lines,
  }
}

/** 校验统一录入表单：0.5h 步长、单日 ≤24h、产量可选填且非负、项目暂停/结束禁新增、已审批只读 */
export function validateUnifiedEntry(
  lines: readonly UnifiedEntryDraftLine[],
  options?: { isReadOnly?: boolean },
): UnifiedEntryValidationResult {
  const errors: string[] = []
  const lineErrors: Record<string, string> = {}

  if (options?.isReadOnly) {
    errors.push('当日记录已审批通过，锁定只读不可修改')
    return {
      valid: false,
      totalHours: sumEntryHours(lines),
      errors,
      lineErrors,
    }
  }

  let total = 0
  for (const line of lines) {
    const h = Number(line.hours)
    if (!Number.isFinite(h) || h < 0) {
      lineErrors[line.taskId] = '工时不能为负数'
      continue
    }
    if (h > 0) {
      if (line.projectStatus === 'paused') {
        lineErrors[line.taskId] = '所属项目已暂停，禁止新增录入'
      } else if (line.projectStatus === 'ended') {
        lineErrors[line.taskId] = '所属项目已结束，禁止新增录入'
      }
      if (Math.abs(h * 2 - Math.round(h * 2)) > 1e-6) {
        lineErrors[line.taskId] = '工时须按 0.5h 步长填写'
      }
    }
    if (line.yieldQty !== null && line.yieldQty !== undefined) {
      const y = Number(line.yieldQty)
      if (!Number.isFinite(y) || y < 0) {
        lineErrors[line.taskId] = '产量不能为负数'
      } else if (y > 0 && line.projectStatus !== 'in_progress') {
        lineErrors[line.taskId] =
          line.projectStatus === 'paused'
            ? '所属项目已暂停，禁止新增录入'
            : '所属项目已结束，禁止新增录入'
      }
    }
    total += Number.isFinite(h) ? h : 0
  }

  const totalHours = roundHours(total)
  if (totalHours > MAX_DAILY_HOURS) {
    errors.push(`单日总工时 ${totalHours}h 已超过上限 ${MAX_DAILY_HOURS}h`)
  }
  const hasLineErr = Object.keys(lineErrors).length > 0
  if (hasLineErr && errors.length === 0) {
    errors.push('请修正标红任务行的录入校验错误')
  }

  return {
    valid: errors.length === 0 && !hasLineErr,
    totalHours,
    errors,
    lineErrors,
  }
}

/** 将日记录转换为打卡明细公共网格行 */
export function buildPunchDetailRows(days: readonly AttendanceDayRecord[]): PunchDetailRow[] {
  return [...days]
    .sort((a, b) => b.date.localeCompare(a.date))
    .map((day) => {
      const wdIdx = Math.max(0, Math.min(6, (day.weekday || isoWeekdayOf(day.date)) - 1))
      const totalYieldQty = roundHours(
        day.segments.reduce((acc, s) => acc + (s.yieldQty ?? 0), 0),
      )
      const taskSummary =
        day.segments.length === 0
          ? '—'
          : day.segments.map((s) => `${s.taskTitle} ${s.hours}h`).join(' / ')
      return {
        date: day.date,
        weekdayText: WEEKDAY_SHORT[wdIdx] ?? '—',
        clockInText: formatPunchTimestamp(day.clockInAt),
        clockOutText: formatPunchTimestamp(day.clockOutAt),
        status: day.status,
        statusText: ATTENDANCE_STATUS_META[day.status].label,
        taskCount: day.segments.length,
        taskSummary,
        totalHours: day.totalHours,
        totalYieldQty,
        approvalStatus: day.approvalStatus,
        approvalText: ENTRY_APPROVAL_LABELS[day.approvalStatus],
        rejectReason: day.rejectReason || '—',
        rawDay: day,
      }
    })
}

function approvalTone(status: EntryApprovalStatus): GridTone {
  if (status === 'approved') return 'ok'
  if (status === 'pending') return 'info'
  if (status === 'rejected') return 'danger'
  return 'muted'
}

/** 打卡明细公共网格列定义（严格复用 BasePortalGrid，底部合计尾行，纯底色无胶囊） */
export function buildPunchDetailColumns(): GridColumn<PunchDetailRow>[] {
  return [
    {
      key: 'date',
      label: '日期',
      width: 112,
      sticky: 'left',
      stickyOffset: 0,
      mono: true,
      totalLabel: '合计',
    },
    {
      key: 'weekdayText',
      label: '星期',
      width: 68,
      align: 'center',
    },
    {
      key: 'clockInText',
      label: '上班打卡',
      width: 158,
      align: 'center',
      mono: true,
    },
    {
      key: 'clockOutText',
      label: '下班打卡',
      width: 158,
      align: 'center',
      mono: true,
    },
    {
      key: 'status',
      label: '出勤状态',
      width: 105,
      align: 'center',
      valueGetter: (row) => row.statusText,
      cellTone: (row) => ATTENDANCE_STATUS_META[row.status].tone,
    },
    {
      key: 'totalHours',
      label: '总工时(h)',
      width: 96,
      align: 'right',
      mono: true,
      sumTotal: true,
    },
    {
      key: 'totalYieldQty',
      label: '当日产量',
      width: 96,
      align: 'right',
      mono: true,
      sumTotal: true,
    },
    {
      key: 'taskSummary',
      label: '分任务明细',
      minWidth: 220,
    },
    {
      key: 'approvalStatus',
      label: '审批状态',
      width: 96,
      align: 'center',
      sticky: 'right',
      stickyOffset: 0,
      valueGetter: (row) => row.approvalText,
      cellTone: (row) => approvalTone(row.approvalStatus),
      titleGetter: (row) => (row.approvalStatus === 'rejected' ? row.rejectReason : ''),
    },
  ]
}
