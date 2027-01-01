// 基地门户「出勤时间月报」纯逻辑模型（06 号工单 / ADR 0031）：
// - 「执行人 × 当月天数」公共网格与通用月份选择器
// - 维护独立于审批状态的 6 色出勤状态底色（正常/迟到早退/缺卡/请假调休/旷工/放休），单元格无状态胶囊
// - 单格「修改出勤情况」强制必填改判原因留痕、0.5h 步长、0~24h 上限，绝不反写任务工时与产量/绩效
// - 权责硬拦截：仅基地负责人 / 总部兼管可改判、封账与反封账

import type { GridColumn, GridTone } from '../../components/gridModel'
import type { BasePortalRole } from '../../nav'
import { getMonthDays } from '../scheduling/schedulingModel'

export type MonthlyAttStatus = 'normal' | 'late' | 'miss' | 'leave' | 'absent' | 'rest'

export interface AttStatusMeta {
  code: MonthlyAttStatus
  label: string
  tone: GridTone
  defaultHours: number
}

/** 独立于审批状态的 6 色出勤状态（严格纯底色、无格内状态胶囊） */
export const ATTENDANCE_STATUS_META: Record<MonthlyAttStatus, AttStatusMeta> = {
  normal: { code: 'normal', label: '正常', tone: 'ok', defaultHours: 8 },
  late: { code: 'late', label: '迟到/早退', tone: 'warn', defaultHours: 7.5 },
  miss: { code: 'miss', label: '缺卡', tone: 'warn', defaultHours: 0 },
  leave: { code: 'leave', label: '请假/调休', tone: 'info', defaultHours: 0 },
  absent: { code: 'absent', label: '旷工', tone: 'danger', defaultHours: 0 },
  rest: { code: 'rest', label: '放休', tone: 'muted', defaultHours: 0 },
}

export const ATTENDANCE_STATUS_OPTIONS: readonly AttStatusMeta[] = [
  ATTENDANCE_STATUS_META.normal,
  ATTENDANCE_STATUS_META.late,
  ATTENDANCE_STATUS_META.miss,
  ATTENDANCE_STATUS_META.leave,
  ATTENDANCE_STATUS_META.absent,
  ATTENDANCE_STATUS_META.rest,
]

export interface MonthlyAttendanceMember {
  userId: string
  empName: string
  empNo: string
  deptName: string
}

export interface MonthlyAttendanceCell {
  userId: string
  date: string
  attStatus: MonthlyAttStatus
  approvedHours: number
  overridden: boolean
  overrideReason?: string
  operatorName?: string
  updatedAt?: string
}

export interface MonthlyAttendanceGridRow {
  userId: string
  empName: string
  empNo: string
  deptName: string
  cells: Record<string, MonthlyAttendanceCell>
  normalDays: number
  abnormalDays: number
  leaveDays: number
  approvedHours: number
}

/** 仅用于口径隔离校验/文档说明：月报改判绝不反写该快照结构 */
export interface TaskHoursSnapshot {
  userId: string
  date: string
  taskHours: number
  yieldQty: number
  perfAmount: number
}

export function normalizeMonthlyAttStatus(raw: unknown): MonthlyAttStatus {
  if (raw === 'late' || raw === 'miss' || raw === 'leave' || raw === 'absent' || raw === 'rest') {
    return raw
  }
  return 'normal'
}

export function canEditAttendanceMonthly(role: BasePortalRole): boolean {
  return role === 'base_manager' || role === 'hq_multi'
}

export function canSealAttendanceMonthly(role: BasePortalRole): boolean {
  return role === 'base_manager' || role === 'hq_multi'
}

export function validateOverridePayload(payload: {
  attStatus: MonthlyAttStatus
  approvedHours: number
  overrideReason: string
}): string | null {
  if (!payload.overrideReason || !payload.overrideReason.trim()) {
    return '请填写修改/改判原因（必填留痕）'
  }
  const h = Number(payload.approvedHours)
  if (!Number.isFinite(h) || h < 0 || h > 24) {
    return '核定出勤工时须在 0 至 24 小时之间'
  }
  if (Math.round(h * 2) !== h * 2) {
    return '核定出勤工时须按 0.5 小时步长填写'
  }
  return null
}

export function validateUnsealReason(reason: string): string | null {
  if (!reason || !reason.trim()) {
    return '反封账须填写原因'
  }
  return null
}

/**
 * 纯函数应用单格出勤改判：
 * - 仅修改出勤状态与月报核定工时，并写入改判原因留痕
 * - 绝不反写任务工时、产量审批记录或项目绩效金额
 */
export function applyMonthlyOverride(
  cells: readonly MonthlyAttendanceCell[],
  payload: {
    userId: string
    date: string
    attStatus: MonthlyAttStatus
    approvedHours: number
    overrideReason: string
    operatorName: string
    sealed: boolean
  },
): MonthlyAttendanceCell[] {
  if (payload.sealed) {
    throw new Error('该月份考勤已封账，锁定只读不可修改；如需调整请先反封账')
  }
  const err = validateOverridePayload(payload)
  if (err) {
    throw new Error(err)
  }
  const nextCell: MonthlyAttendanceCell = {
    userId: payload.userId,
    date: payload.date,
    attStatus: payload.attStatus,
    approvedHours: Number(payload.approvedHours),
    overridden: true,
    overrideReason: payload.overrideReason.trim(),
    operatorName: payload.operatorName,
    updatedAt: new Date().toISOString(),
  }
  let found = false
  const next = cells.map((c) => {
    if (c.userId === payload.userId && c.date === payload.date) {
      found = true
      return nextCell
    }
    return c
  })
  if (!found) {
    next.push(nextCell)
  }
  return next
}

function formatHourCompact(hours: number): string {
  if (!Number.isFinite(hours)) return '0'
  if (Number.isInteger(hours)) return String(hours)
  return hours.toFixed(1)
}

export function buildMonthlyAttendanceRows(
  members: readonly MonthlyAttendanceMember[],
  ym: string,
  cells: readonly MonthlyAttendanceCell[],
): MonthlyAttendanceGridRow[] {
  const days = getMonthDays(ym)
  const map = new Map<string, MonthlyAttendanceCell>()
  for (const c of cells) {
    map.set(`${c.userId}__${c.date}`, c)
  }

  return members.map((m) => {
    const rowCells: Record<string, MonthlyAttendanceCell> = {}
    let normalDays = 0
    let abnormalDays = 0
    let leaveDays = 0
    let approvedHours = 0

    for (const d of days) {
      const hit = map.get(`${m.userId}__${d.date}`)
      const cell: MonthlyAttendanceCell = hit ?? {
        userId: m.userId,
        date: d.date,
        attStatus: d.isWeekend ? 'rest' : 'normal',
        approvedHours: d.isWeekend ? 0 : 8,
        overridden: false,
      }
      rowCells[d.date] = cell
      approvedHours += cell.approvedHours
      if (cell.attStatus === 'normal') normalDays += 1
      else if (cell.attStatus === 'leave') leaveDays += 1
      else if (cell.attStatus === 'late' || cell.attStatus === 'miss' || cell.attStatus === 'absent') {
        abnormalDays += 1
      }
    }

    return {
      userId: m.userId,
      empName: m.empName,
      empNo: m.empNo,
      deptName: m.deptName,
      cells: rowCells,
      normalDays,
      abnormalDays,
      leaveDays,
      approvedHours,
    }
  })
}

export function buildMonthlyAttendanceColumns(ym: string): GridColumn<MonthlyAttendanceGridRow>[] {
  const days = getMonthDays(ym)
  const dayCols: GridColumn<MonthlyAttendanceGridRow>[] = days.map((d) => ({
    key: `d-${d.date}`,
    label: `${d.day}\n${d.weekdayLabel}`,
    width: 44,
    align: 'center',
    mono: true,
    valueGetter: (row) => {
      const cell = row.cells[d.date]
      if (!cell) return ''
      if (cell.attStatus === 'rest') return '休'
      return formatHourCompact(cell.approvedHours)
    },
    cellTone: (row) => {
      const cell = row.cells[d.date]
      return ATTENDANCE_STATUS_META[cell?.attStatus ?? 'rest'].tone
    },
    titleGetter: (row) => {
      const cell = row.cells[d.date]
      if (!cell) return ''
      const meta = ATTENDANCE_STATUS_META[cell.attStatus]
      const base = `${row.empName} · ${d.date}（周${d.weekdayLabel}）｜出勤：${meta.label} · 核定工时：${formatHourCompact(cell.approvedHours)}h`
      if (cell.overridden && cell.overrideReason) {
        return `${base}｜改判原因：${cell.overrideReason}${cell.operatorName ? `（${cell.operatorName}）` : ''}`
      }
      return `${base}｜点击修改出勤情况`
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
      key: 'normalDays',
      label: '正常',
      width: 58,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (row) => row.normalDays,
    },
    {
      key: 'abnormalDays',
      label: '异常',
      width: 58,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (row) => row.abnormalDays,
    },
    {
      key: 'leaveDays',
      label: '请假',
      width: 58,
      align: 'right',
      mono: true,
      sumTotal: true,
      valueGetter: (row) => row.leaveDays,
    },
    {
      key: 'approvedHours',
      label: '核定工时',
      width: 84,
      align: 'right',
      sticky: 'right',
      stickyOffset: 0,
      mono: true,
      sumTotal: true,
      valueGetter: (row) => formatHourCompact(row.approvedHours),
    },
  ]
}
