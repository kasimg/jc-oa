// 假期余额多选批量分配数据层 (2026-12-25): 多选员工一次分配同假种/年度/授予天数/备注;
// 走 POST /attendance/leave-balance/save-batch (同一事务, 任一员工已有行 ATT-1042 整批回滚)。
// 单笔保存仍在 attendance.ts; 本文件只承载批量分配, 避免 attendance.ts 超 800 行红线。
import { post } from '@/api/http'
import { assertApiOn, trimText, unwrapVoid } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import { ATTENDANCE_API_ON, loadAttendanceBalances, type AttendanceBalanceForm } from '@/data/attendance'

/** 多选员工批量分配表单 (同假种/年度/授予天数/备注; 三维员工走 employeeIds) */
type AttendanceBalanceBatchForm = Omit<AttendanceBalanceForm, 'id' | 'employeeId'> & {
  employeeIds: string[]
}

export async function saveAttendanceBalances(form: AttendanceBalanceBatchForm): Promise<void> {
  assertApiOn(ATTENDANCE_API_ON, '考勤管理', '保存假期余额')
  const ids = [...new Set(form.employeeIds.map((x) => String(x).trim()).filter(Boolean))]
  if (!ids.length) throw new Error('请选择员工')
  if (form.leaveType === null) throw new Error('请选择假种')
  if (!trimText(form.year)) throw new Error('年份为必填')
  if (!Number.isFinite(form.grantedDays) || form.grantedDays < 0 || form.grantedDays > 366) {
    throw new Error('授予天数须为 0~366（支持 0.5 半天粒度）')
  }
  unwrapVoid(await post<Envelope<null>>('/attendance/leave-balance/save-batch', {
    employeeIds: ids,
    leaveType: form.leaveType,
    year: trimText(form.year),
    grantedDays: form.grantedDays,
    remark: form.remark || undefined,
  }), '保存假期余额')
  await loadAttendanceBalances()
}