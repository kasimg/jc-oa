// 基地门户「排班管理」纯逻辑模型（06 号工单 / ADR 0031）：
// - 收口原 4 页重排班流程为「执行人 × 当月天数」单一公共网格
// - 前端完全隐去考勤组配置，按「整基地 × 自然月」一键铺排与单格调班
// - 权责硬拦截：仅基地负责人 / 总部兼管可编辑排班

import type { GridColumn, GridTone } from '../../components/gridModel'
import type { BasePortalRole } from '../../nav'

export type ShiftCode = 'day' | 'early' | 'late' | 'rest'

export type WeekTemplateKey = 'std' | 'single' | 'shift'

export interface ShiftDef {
  code: ShiftCode
  label: string
  shortLabel: string
  timeRange: string
  hours: number
  tone: GridTone
}

export const SHIFT_DEFS: Record<ShiftCode, ShiftDef> = {
  day: {
    code: 'day',
    label: '白班',
    shortLabel: '白',
    timeRange: '09:00 - 18:00',
    hours: 8,
    tone: 'ok',
  },
  early: {
    code: 'early',
    label: '早班',
    shortLabel: '早',
    timeRange: '08:00 - 17:00',
    hours: 8,
    tone: 'accent',
  },
  late: {
    code: 'late',
    label: '晚班',
    shortLabel: '晚',
    timeRange: '13:00 - 22:00',
    hours: 8,
    tone: 'info',
  },
  rest: {
    code: 'rest',
    label: '放休',
    shortLabel: '休',
    timeRange: '—',
    hours: 0,
    tone: 'muted',
  },
}

export const SHIFT_OPTIONS: readonly ShiftDef[] = [
  SHIFT_DEFS.day,
  SHIFT_DEFS.early,
  SHIFT_DEFS.late,
  SHIFT_DEFS.rest,
]

export interface WeekTemplateDef {
  key: WeekTemplateKey
  label: string
  desc: string
  /** 返回周一(1)..周日(7)对应的班次 */
  resolve: (isoWeekday: number) => ShiftCode
}

export const WEEK_TEMPLATES: readonly WeekTemplateDef[] = [
  {
    key: 'std',
    label: '标准双休',
    desc: '周一~周五白班，周六日放休',
    resolve: (w) => (w >= 1 && w <= 5 ? 'day' : 'rest'),
  },
  {
    key: 'single',
    label: '单休轮值',
    desc: '周一~周六白班，周日放休',
    resolve: (w) => (w >= 1 && w <= 6 ? 'day' : 'rest'),
  },
  {
    key: 'shift',
    label: '早晚轮班',
    desc: '周一~三早班，周四~六晚班，周日放休',
    resolve: (w) => {
      if (w >= 1 && w <= 3) return 'early'
      if (w >= 4 && w <= 6) return 'late'
      return 'rest'
    },
  },
]

export interface MonthDayMeta {
  day: number
  date: string
  isoWeekday: number
  weekdayLabel: string
  isWeekend: boolean
}

export interface ScheduleMember {
  userId: string
  empName: string
  empNo: string
  deptName: string
}

export interface ScheduleEntry {
  userId: string
  date: string
  shiftCode: ShiftCode
  plannedHours?: number
}

export interface ScheduleGridRow {
  userId: string
  empName: string
  empNo: string
  deptName: string
  cells: Record<string, ShiftCode>
  workDays: number
  plannedHours: number
}

export interface ScheduleMonthSummary {
  memberCount: number
  totalWorkDays: number
  totalPlannedHours: number
}

const WEEKDAY_LABELS = ['一', '二', '三', '四', '五', '六', '日'] as const

export function currentMonthKey(now = new Date()): string {
  const y = now.getFullYear()
  const m = String(now.getMonth() + 1).padStart(2, '0')
  return `${y}-${m}`
}

export function isValidMonthKey(ym: string): boolean {
  return /^\d{4}-(0[1-9]|1[0-2])$/.test(ym)
}

export function shiftMonthKey(ym: string, delta: number): string {
  if (!isValidMonthKey(ym)) return currentMonthKey()
  const [yStr, mStr] = ym.split('-')
  const dt = new Date(Date.UTC(Number(yStr), Number(mStr) - 1 + delta, 1))
  const y = dt.getUTCFullYear()
  const m = String(dt.getUTCMonth() + 1).padStart(2, '0')
  return `${y}-${m}`
}

export function getMonthDays(ym: string): MonthDayMeta[] {
  if (!isValidMonthKey(ym)) return []
  const [yStr, mStr] = ym.split('-')
  const year = Number(yStr)
  const month = Number(mStr)
  const total = new Date(Date.UTC(year, month, 0)).getUTCDate()
  const days: MonthDayMeta[] = []
  for (let d = 1; d <= total; d++) {
    const dt = new Date(Date.UTC(year, month - 1, d))
    const rawDay = dt.getUTCDay()
    const isoWeekday = rawDay === 0 ? 7 : rawDay
    const dd = String(d).padStart(2, '0')
    days.push({
      day: d,
      date: `${ym}-${dd}`,
      isoWeekday,
      weekdayLabel: WEEKDAY_LABELS[isoWeekday - 1] ?? '',
      isWeekend: isoWeekday >= 6,
    })
  }
  return days
}

export function normalizeShiftCode(raw: unknown): ShiftCode {
  if (raw === 'early' || raw === 'late' || raw === 'rest') return raw
  return 'day'
}

export function canEditSchedule(role: BasePortalRole): boolean {
  return role === 'base_manager' || role === 'hq_multi'
}

export function applyWeeklyTemplateForMonth(
  members: readonly ScheduleMember[],
  ym: string,
  templateKey: WeekTemplateKey,
): ScheduleEntry[] {
  const tpl = WEEK_TEMPLATES.find((t) => t.key === templateKey) ?? WEEK_TEMPLATES[0]!
  const days = getMonthDays(ym)
  const out: ScheduleEntry[] = []
  for (const m of members) {
    for (const day of days) {
      const shiftCode = tpl.resolve(day.isoWeekday)
      out.push({
        userId: m.userId,
        date: day.date,
        shiftCode,
        plannedHours: SHIFT_DEFS[shiftCode].hours,
      })
    }
  }
  return out
}

export function applyScheduleCellChange(
  entries: readonly ScheduleEntry[],
  payload: {
    userId: string
    date: string
    shiftCode: ShiftCode
    sealed: boolean
  },
): ScheduleEntry[] {
  if (payload.sealed) {
    throw new Error('该月份考勤已封账，禁止调整排班；如需调整请先反封账')
  }
  const plannedHours = SHIFT_DEFS[payload.shiftCode].hours
  let found = false
  const next = entries.map((e) => {
    if (e.userId === payload.userId && e.date === payload.date) {
      found = true
      return { ...e, shiftCode: payload.shiftCode, plannedHours }
    }
    return e
  })
  if (!found) {
    next.push({
      userId: payload.userId,
      date: payload.date,
      shiftCode: payload.shiftCode,
      plannedHours,
    })
  }
  return next
}

export function buildSchedulingRows(
  members: readonly ScheduleMember[],
  ym: string,
  entries: readonly ScheduleEntry[],
): ScheduleGridRow[] {
  const days = getMonthDays(ym)
  const map = new Map<string, ShiftCode>()
  for (const e of entries) {
    map.set(`${e.userId}__${e.date}`, normalizeShiftCode(e.shiftCode))
  }

  return members.map((m) => {
    const cells: Record<string, ShiftCode> = {}
    let workDays = 0
    let plannedHours = 0
    for (const day of days) {
      const fallback: ShiftCode = day.isWeekend ? 'rest' : 'day'
      const code = map.get(`${m.userId}__${day.date}`) ?? fallback
      cells[day.date] = code
      if (code !== 'rest') {
        workDays += 1
        plannedHours += SHIFT_DEFS[code].hours
      }
    }
    return {
      userId: m.userId,
      empName: m.empName,
      empNo: m.empNo,
      deptName: m.deptName,
      cells,
      workDays,
      plannedHours,
    }
  })
}

export function buildSchedulingColumns(ym: string): GridColumn<ScheduleGridRow>[] {
  const days = getMonthDays(ym)
  const dayCols: GridColumn<ScheduleGridRow>[] = days.map((d) => ({
    key: `d-${d.date}`,
    label: `${d.day}\n${d.weekdayLabel}`,
    width: 44,
    align: 'center',
    valueGetter: (row) => SHIFT_DEFS[row.cells[d.date] ?? 'rest'].shortLabel,
    cellTone: (row) => SHIFT_DEFS[row.cells[d.date] ?? 'rest'].tone,
    titleGetter: (row) => {
      const def = SHIFT_DEFS[row.cells[d.date] ?? 'rest']
      return `${row.empName} · ${d.date}（周${d.weekdayLabel}）：${def.label}（${def.timeRange}）· 点击调班`
    },
  }))

  return [
    {
      key: 'empName',
      label: '执行人',
      width: 132,
      align: 'left',
      sticky: 'left',
      stickyOffset: 0,
      totalLabel: '合计',
      valueGetter: (row) => row.empName,
    },
    ...dayCols,
    {
      key: 'workDays',
      label: '出勤天',
      width: 72,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (row) => row.workDays,
    },
    {
      key: 'plannedHours',
      label: '排班工时',
      width: 84,
      align: 'right',
      sticky: 'right',
      stickyOffset: 0,
      mono: true,
      sumTotal: true,
      valueGetter: (row) => row.plannedHours,
    },
  ]
}

export function computeScheduleMonthSummary(rows: readonly ScheduleGridRow[]): ScheduleMonthSummary {
  return rows.reduce<ScheduleMonthSummary>(
    (acc, row) => ({
      memberCount: acc.memberCount + 1,
      totalWorkDays: acc.totalWorkDays + row.workDays,
      totalPlannedHours: acc.totalPlannedHours + row.plannedHours,
    }),
    { memberCount: 0, totalWorkDays: 0, totalPlannedHours: 0 },
  )
}
