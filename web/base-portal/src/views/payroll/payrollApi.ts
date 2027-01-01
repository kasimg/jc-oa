// 基地门户「月度计薪单」数据层（对接 /api/base-portal/payroll*）
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import type {
  PayBatchStatus,
  PayrollEmployeeRow,
  SlipBatchStatus,
} from './payrollModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

export interface PortalPayrollPayload {
  rows: PayrollEmployeeRow[]
  attSealed: boolean
  payrollSealed: boolean
  historicalReadOnly: boolean
  sealVersion: number
  slipBatchStatus: SlipBatchStatus
  payBatchStatus: PayBatchStatus
  payBatchId: string
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function toSlipStatus(v: unknown): SlipBatchStatus {
  const s = text(v).toLowerCase()
  if (s === 'sent') return 'sent'
  if (s === 'draft') return 'draft'
  return 'none'
}

function toPayStatus(v: unknown): PayBatchStatus {
  const s = text(v).toLowerCase()
  if (s === 'paid') return 'paid'
  if (s === 'created') return 'created'
  return 'none'
}

export async function fetchPortalPayroll(
  baseId: string,
  ym: string,
): Promise<PortalPayrollPayload> {
  if (!baseId) throw new Error('请先选择基地')
  const qs = new URLSearchParams({ baseId, ym })
  const env = await get<Envelope<ReadShell>>(`/base-portal/payroll?${qs.toString()}`)
  const data = unwrap(env, '加载月度计薪单')
  const rawRows = Array.isArray(data.rows) ? data.rows : []
  const rows: PayrollEmployeeRow[] = rawRows.map((r) => ({
    id: text(r.id || r.userId),
    userId: text(r.userId),
    empName: text(r.empName),
    empNo: text(r.empNo),
    deptName: text(r.deptName),
    baseSalary: num(r.baseSalary),
    perfAmount: num(r.perfAmount),
    attendanceDeduct: num(r.attendanceDeduct),
    subsidyOrPenalty: num(r.subsidyOrPenalty),
    grossPay: num(r.grossPay),
    netPay: num(r.netPay),
    approvedYieldQty: num(r.approvedYieldQty),
    sealed: Boolean(r.sealed),
    sealVersion: num(r.sealVersion),
    slipBatchStatus: toSlipStatus(r.slipBatchStatus),
    payBatchStatus: toPayStatus(r.payBatchStatus),
    payBatchId: text(r.payBatchId),
    historicalReadOnly: Boolean(r.historicalReadOnly),
  }))

  const first = rawRows[0]
  return {
    rows,
    attSealed: rows.length > 0 && Boolean(first?.attSealed),
    payrollSealed: rows.some((r) => r.sealed),
    historicalReadOnly: rows.some((r) => r.historicalReadOnly),
    sealVersion: num(first?.sealVersion),
    slipBatchStatus: toSlipStatus(first?.slipBatchStatus),
    payBatchStatus: toPayStatus(first?.payBatchStatus),
    payBatchId: text(first?.payBatchId),
  }
}

export async function sealPortalPayroll(payload: {
  baseId: string
  ym: string
}): Promise<void> {
  const env = await post<Envelope<unknown>>('/base-portal/payroll/seal', payload)
  unwrap(env, '计薪月封账')
}

export async function unsealPortalPayroll(payload: {
  baseId: string
  ym: string
  reason: string
}): Promise<void> {
  const env = await post<Envelope<unknown>>('/base-portal/payroll/unseal', payload)
  unwrap(env, '计薪月反封账')
}

export async function savePortalManualBaseSalary(payload: {
  baseId: string
  ym: string
  userId: string
  baseSalary: number
  reason?: string
}): Promise<void> {
  const env = await post<Envelope<unknown>>('/base-portal/payroll/manual-base-salary', payload)
  unwrap(env, '保存手动基本工资')
}
