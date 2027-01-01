// 基地门户 05 号工单 API 层：
// - GET /api/base-portal/perf-ledger
// - GET /api/base-portal/yield-monthly
// - GET /api/base-portal/employee-home
// - GET /api/base-portal/dashboard
// 全部调用强制校验并携带 baseId（fail-closed，绝不放宽）。
import { get } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'
import type { ClaimedTaskBrief, TopRankEntry } from '../home/employeeHomeModel'
import type { ReportApprovalStatus, YieldReportRecord } from './reportModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function normalizeStatus(raw: unknown): ReportApprovalStatus {
  const s = text(raw)
  if (s === 'approved' || s === 'rejected') return s
  return 'pending'
}

function recordOf(raw: Record<string, unknown>): YieldReportRecord {
  return {
    id: text(raw.id),
    baseId: text(raw.baseId),
    userId: text(raw.userId),
    userName: text(raw.userName),
    projectId: text(raw.projectId),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName),
    pricingDetailId: text(raw.pricingDetailId),
    pricingDetailLabel: text(raw.pricingDetailLabel),
    unit: text(raw.unit),
    taskId: text(raw.taskId),
    taskTitle: text(raw.taskTitle),
    ownerUserId: text(raw.ownerUserId),
    ownerName: text(raw.ownerName),
    entryDate: text(raw.entryDate),
    hours: num(raw.hours),
    yieldQty: num(raw.yieldQty),
    perfAmount: raw.perfAmount == null ? null : num(raw.perfAmount),
    approvalStatus: normalizeStatus(raw.approvalStatus),
  }
}

function requireBaseId(baseId: string): string {
  const trimmed = (baseId ?? '').trim()
  if (!trimmed) throw new Error('请先选择基地')
  return trimmed
}

export interface YieldLedgerQueryParams {
  baseId: string
  startDate?: string
  endDate?: string
  month?: string
  projectId?: string
  status?: string
  kw?: string
}

export async function fetchPerfLedger(params: YieldLedgerQueryParams): Promise<YieldReportRecord[]> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId })
  if (params.startDate) qs.set('startDate', params.startDate)
  if (params.endDate) qs.set('endDate', params.endDate)
  if (params.projectId) qs.set('projectId', params.projectId)
  if (params.status && params.status !== 'all') qs.set('status', params.status)
  if (params.kw?.trim()) qs.set('kw', params.kw.trim())

  const env = await get<Envelope<ReadShell>>(`/base-portal/perf-ledger?${qs.toString()}`)
  const data = unwrap(env, '加载产量与绩效台账')
  const rows = Array.isArray(data.rows) ? data.rows : []
  return rows.map(recordOf)
}

export async function fetchYieldMonthly(params: YieldLedgerQueryParams): Promise<YieldReportRecord[]> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId })
  if (params.month) qs.set('ym', params.month)
  if (params.projectId) qs.set('projectId', params.projectId)
  if (params.status && params.status !== 'all') qs.set('status', params.status)
  if (params.kw?.trim()) qs.set('kw', params.kw.trim())

  const env = await get<Envelope<ReadShell>>(`/base-portal/yield-monthly?${qs.toString()}`)
  const data = unwrap(env, '加载完成量月报')
  const rows = Array.isArray(data.rows) ? data.rows : []
  return rows.map(recordOf)
}

export interface EmployeeHomePayload {
  records: YieldReportRecord[]
  peerYieldRecords: YieldReportRecord[]
  claimedTasks: ClaimedTaskBrief[]
  topRankings: TopRankEntry[]
}

export async function fetchEmployeeHome(params: {
  baseId: string
  month: string
  topN?: 3 | 5 | 10
}): Promise<EmployeeHomePayload> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId, ym: params.month })
  if (params.topN) qs.set('topN', String(params.topN))

  const env = await get<Envelope<ReadShell>>(`/base-portal/employee-home?${qs.toString()}`)
  const data = unwrap(env, '加载员工主页')
  const first = (Array.isArray(data.rows) ? data.rows[0] : null) as Record<string, unknown> | null
  if (!first) {
    return { records: [], peerYieldRecords: [], claimedTasks: [], topRankings: [] }
  }
  const rawRecords = Array.isArray(first.records) ? first.records : []
  const rawPeers = Array.isArray(first.peerYieldRecords) ? first.peerYieldRecords : []
  const rawTasks = Array.isArray(first.claimedTasks) ? first.claimedTasks : []
  const rawRanks = Array.isArray(first.topRankings) ? first.topRankings : []

  return {
    records: rawRecords.map((r) => recordOf((r ?? {}) as Record<string, unknown>)),
    peerYieldRecords: rawPeers.map((r) =>
      // 严守隐私边界：他人数据强制清空 perfAmount
      ({ ...recordOf((r ?? {}) as Record<string, unknown>), perfAmount: null }),
    ),
    claimedTasks: rawTasks.map((t) => {
      const item = (t ?? {}) as Record<string, unknown>
      return {
        taskId: text(item.taskId),
        taskTitle: text(item.taskTitle),
        projectCode: text(item.projectCode),
        projectName: text(item.projectName),
        pricingDetailLabel: text(item.pricingDetailLabel),
        ownerName: text(item.ownerName),
        claimDate: text(item.claimDate),
        projectStatus: text(item.projectStatus) || 'in_progress',
      }
    }),
    topRankings: rawRanks.map((r, idx) => {
      const item = (r ?? {}) as Record<string, unknown>
      return {
        rank: num(item.rank) || idx + 1,
        userId: text(item.userId),
        userName: text(item.userName),
        approvedYield: num(item.approvedYield),
        unit: text(item.unit),
      }
    }),
  }
}

export async function fetchBaseDashboard(params: {
  baseId: string
  month: string
  projectId?: string
}): Promise<YieldReportRecord[]> {
  const baseId = requireBaseId(params.baseId)
  const qs = new URLSearchParams({ baseId, ym: params.month })
  if (params.projectId) qs.set('projectId', params.projectId)

  const env = await get<Envelope<ReadShell>>(`/base-portal/dashboard?${qs.toString()}`)
  const data = unwrap(env, '加载基地看板')
  const rows = Array.isArray(data.rows) ? data.rows : []
  return rows.map(recordOf)
}
