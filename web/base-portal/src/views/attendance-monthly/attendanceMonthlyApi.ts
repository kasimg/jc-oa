// 基地门户「出勤时间月报」数据层（对接后端 /api/base-portal/attendance-monthly/*）
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import {
  normalizeMonthlyAttStatus,
  type MonthlyAttStatus,
  type MonthlyAttendanceCell,
} from './attendanceMonthlyModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

export interface MonthlyAttendanceBoardPayload {
  cells: MonthlyAttendanceCell[]
  sealed: boolean
  implicitGroupId: string
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

export async function fetchPortalAttendanceMonthly(
  baseId: string,
  ym: string,
): Promise<MonthlyAttendanceBoardPayload> {
  if (!baseId) throw new Error('请先选择基地')
  const qs = new URLSearchParams({ baseId, ym })
  const env = await get<Envelope<ReadShell>>(`/base-portal/attendance-monthly?${qs.toString()}`)
  const data = unwrap(env, '加载出勤时间月报')
  const rows = Array.isArray(data.rows) ? data.rows : []
  const sealed = rows.some((r) => Boolean(r.sealed))
  const implicitGroupId = text(rows[0]?.implicitGroupId)
  const cells: MonthlyAttendanceCell[] = rows
    .filter((r) => text(r.userId) && text(r.date || r.entryDate))
    .map((r) => ({
      userId: text(r.userId),
      date: text(r.date || r.entryDate),
      attStatus: normalizeMonthlyAttStatus(r.attStatus || r.attendanceStatus),
      approvedHours: num(r.approvedHours),
      overridden: Boolean(r.overridden),
      overrideReason: text(r.overrideReason) || undefined,
      operatorName: text(r.operatorName) || undefined,
      updatedAt: text(r.updatedAt) || undefined,
    }))
  return { cells, sealed, implicitGroupId }
}

export async function saveAttendanceMonthlyOverride(payload: {
  baseId: string
  ym: string
  userId: string
  date: string
  attStatus: MonthlyAttStatus
  approvedHours: number
  overrideReason: string
}): Promise<void> {
  const env = await post<Envelope<unknown>>(
    '/base-portal/attendance-monthly/override',
    payload,
  )
  unwrap(env, '保存出勤改判')
}

export async function sealAttendanceMonthly(payload: {
  baseId: string
  ym: string
}): Promise<void> {
  const env = await post<Envelope<unknown>>('/base-portal/attendance-monthly/seal', payload)
  unwrap(env, '月度考勤封账')
}

export async function unsealAttendanceMonthly(payload: {
  baseId: string
  ym: string
  reason: string
}): Promise<void> {
  const env = await post<Envelope<unknown>>('/base-portal/attendance-monthly/unseal', payload)
  unwrap(env, '月度考勤反封账')
}
