// 基地门户「排班管理」数据层（对接后端 /api/base-portal/schedules/*）
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import {
  normalizeShiftCode,
  type ScheduleEntry,
  type ShiftCode,
  type WeekTemplateKey,
} from './schedulingModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

export interface ScheduleBoardPayload {
  entries: ScheduleEntry[]
  sealed: boolean
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

export async function fetchPortalSchedules(
  baseId: string,
  ym: string,
): Promise<ScheduleBoardPayload> {
  if (!baseId) throw new Error('请先选择基地')
  const qs = new URLSearchParams({ baseId, ym })
  const env = await get<Envelope<ReadShell>>(`/base-portal/schedules?${qs.toString()}`)
  const data = unwrap(env, '加载排班数据')
  const rows = Array.isArray(data.rows) ? data.rows : []
  const sealed = rows.some((r) => Boolean(r.sealed))
  const entries: ScheduleEntry[] = rows
    .filter((r) => text(r.userId) && text(r.date || r.scheduleDate))
    .map((r) => ({
      userId: text(r.userId),
      date: text(r.date || r.scheduleDate),
      shiftCode: normalizeShiftCode(r.shiftCode),
      plannedHours: num(r.plannedHours),
    }))
  return { entries, sealed }
}

export async function saveBatchScheduleTemplate(payload: {
  baseId: string
  ym: string
  templateKey: WeekTemplateKey
  userIds: string[]
}): Promise<{ savedCount: number }> {
  const env = await post<Envelope<{ savedCount?: number }>>(
    '/base-portal/schedules/batch-template',
    payload,
  )
  const data = unwrap(env, '一键铺排本月排班')
  return { savedCount: num(data?.savedCount) }
}

export async function saveScheduleCell(payload: {
  baseId: string
  ym: string
  userId: string
  date: string
  shiftCode: ShiftCode
}): Promise<void> {
  const env = await post<Envelope<unknown>>('/base-portal/schedules/cell', payload)
  unwrap(env, '保存单日调班')
}
