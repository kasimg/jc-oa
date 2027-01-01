// 排班 Excel 矩阵导入数据层 (排班改造刀): 上传导入 + 模板下载 (base64 xlsx)
// 契约照后端实装: POST /api/attendance/schedule/import (multipart: groupId/month/file,
// 整批校验, 任一错误整批不写入并返回逐行错误) / schedule/import-template (返回 xlsx base64)。
import { post, upload } from '@/api/http'
import { assertApiOn, listOf, numOrNull, str, trimText, unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ATTENDANCE_API_ON } from '@/data/attendance'
import { base64ToBlob, downloadBlob } from '@/utils/csv'

const XLSX_MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

export interface ScheduleImportError {
  row: number
  employeeName: string
  workDate: string
  message: string
}

export interface ScheduleImportResult {
  imported: boolean
  total: number
  filled: number
  cleared: number
  errors: ScheduleImportError[]
}

function toImportError(v: unknown): ScheduleImportError {
  const r = (v !== null && typeof v === 'object' ? v : {}) as Record<string, unknown>
  return {
    row: numOrNull(r.row) ?? 0,
    employeeName: str(r.employeeName),
    workDate: str(r.workDate),
    message: str(r.message),
  }
}

/** 排班矩阵导入 (groupId=当前排班制组, month=当前显示周期标签 YYYY-MM) */
export async function importAttendanceSchedule(
  groupId: string, month: string, file: File,
): Promise<ScheduleImportResult> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '导入排班')
  if (!groupId) throw new Error('请先选择排班制考勤组')
  if (!month) throw new Error('缺少当前排班周期')
  const form = new FormData()
  form.append('groupId', groupId)
  form.append('month', month)
  form.append('file', file)
  const env = await upload<Envelope<{
    imported?: unknown
    total?: unknown
    filled?: unknown
    cleared?: unknown
    errors?: unknown
  }>>('/attendance/schedule/import', form)
  const data = unwrap(env, '导入排班')
  return {
    imported: data.imported === true,
    total: numOrNull(data.total) ?? 0,
    filled: numOrNull(data.filled) ?? 0,
    cleared: numOrNull(data.cleared) ?? 0,
    errors: listOf<unknown>(data.errors).map(toImportError),
  }
}

/** 下载当前组 + 当前周期排班导入模板 (xlsx) */
export async function downloadScheduleImportTemplate(groupId: string, month: string): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '下载排班导入模板')
  if (!groupId) throw new Error('请先选择排班制考勤组')
  const env = await post<Envelope<{ fileName?: unknown; contentBase64?: unknown }>>(
    '/attendance/schedule/import-template', { groupId, month },
  )
  const data = unwrap(env, '下载排班导入模板')
  const base64 = trimText(data.contentBase64)
  if (!base64) throw new Error('模板内容为空，请重试')
  downloadBlob(str(data.fileName) || `排班导入模板_${month}.xlsx`, base64ToBlob(base64, XLSX_MIME))
}