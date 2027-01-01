// 统一审批台数据层（04 号工单）：
// - GET  /api/base-portal/approvals/yield
// - POST /api/base-portal/approvals/yield/batch
// - GET  /api/base-portal/approvals/tasks
// - POST /api/base-portal/approvals/tasks/batch
// 全调用强制携带 baseId（fail-closed，绝不放宽空 baseId）。

import { get, post } from '@/api/http'
import { unwrap, type Envelope } from '@/data/helpers'
import type {
  ApprovalAction,
  ApprovalFilterState,
  ApprovalStatus,
  TaskApprovalRecord,
  YieldApprovalRecord,
} from './approvalModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

export interface BatchReviewResult {
  processedIds: string[]
  action: ApprovalAction
  postedCount: number
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function normalizeStatus(raw: unknown): ApprovalStatus {
  const s = text(raw)
  if (s === 'pending' || s === 'approved' || s === 'rejected') return s
  return ''
}

function requireBaseId(baseId: string): string {
  const trimmed = baseId.trim()
  if (!trimmed) throw new Error('请先选择基地')
  return trimmed
}

function buildQuery(baseId: string, filter?: ApprovalFilterState): string {
  const qs = new URLSearchParams({ baseId: requireBaseId(baseId) })
  if (filter?.startDate) qs.set('startDate', filter.startDate)
  if (filter?.endDate) qs.set('endDate', filter.endDate)
  if (filter?.projectId) qs.set('projectId', filter.projectId)
  if (filter?.status && filter.status !== 'all') qs.set('status', filter.status)
  if (filter?.keyword?.trim()) qs.set('kw', filter.keyword.trim())
  return qs.toString()
}

function yieldRecordOf(raw: Record<string, unknown>): YieldApprovalRecord {
  return {
    id: text(raw.id),
    baseId: text(raw.baseId),
    userId: text(raw.userId),
    userName: text(raw.userName) || `员工#${text(raw.userId)}`,
    projectId: text(raw.projectId),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName) || `项目#${text(raw.projectId)}`,
    projectStatus: text(raw.projectStatus) || 'in_progress',
    pricingDetailId: text(raw.pricingDetailId),
    pricingDetailLabel: text(raw.pricingDetailLabel) || '执行计价明细',
    unit: text(raw.unit),
    taskId: text(raw.taskId),
    taskTitle: text(raw.taskTitle) || `任务#${text(raw.taskId)}`,
    ownerUserId: text(raw.ownerUserId),
    ownerName: text(raw.ownerName),
    entryDate: text(raw.entryDate),
    hours: num(raw.hours),
    yieldQty: raw.yieldQty == null || raw.yieldQty === '' ? null : num(raw.yieldQty),
    approvalStatus: normalizeStatus(raw.approvalStatus),
    rejectReason: text(raw.rejectReason),
    postedAt: text(raw.postedAt),
  }
}

function taskRecordOf(raw: Record<string, unknown>): TaskApprovalRecord {
  return {
    id: text(raw.id),
    baseId: text(raw.baseId),
    userId: text(raw.userId ?? raw.claimerUserId),
    userName: text(raw.userName ?? raw.claimerName) || `员工#${text(raw.userId ?? raw.claimerUserId)}`,
    projectId: text(raw.projectId),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName) || `项目#${text(raw.projectId)}`,
    projectStatus: text(raw.projectStatus) || 'in_progress',
    pricingDetailId: text(raw.pricingDetailId),
    pricingDetailLabel: text(raw.pricingDetailLabel) || '执行计价明细',
    unit: text(raw.unit),
    taskId: text(raw.taskId),
    taskTitle: text(raw.taskTitle) || `任务#${text(raw.taskId)}`,
    ownerUserId: text(raw.ownerUserId),
    ownerName: text(raw.ownerName),
    claimDate: text(raw.claimDate),
    approvalStatus: normalizeStatus(raw.approvalStatus ?? raw.claimStatus),
    rejectReason: text(raw.rejectReason),
  }
}

/** 加载产量审批矩阵记录 */
export async function loadYieldApprovals(
  baseId: string,
  filter?: ApprovalFilterState,
): Promise<YieldApprovalRecord[]> {
  const qs = buildQuery(baseId, filter)
  const env = await get<Envelope<ReadShell>>(`/base-portal/approvals/yield?${qs}`)
  const data = unwrap(env, '加载产量审批列表')
  return Array.isArray(data.rows) ? data.rows.map(yieldRecordOf) : []
}

/** 批量审批产量记录（通过即生效入账；驳回必填原因） */
export async function batchReviewYieldApprovals(
  baseId: string,
  ids: readonly string[],
  action: ApprovalAction,
  reason = '',
): Promise<BatchReviewResult> {
  const validBaseId = requireBaseId(baseId)
  const env = await post<Envelope<Record<string, unknown>>>('/base-portal/approvals/yield/batch', {
    baseId: validBaseId,
    ids: [...ids],
    action,
    reason: reason.trim(),
  })
  const data = unwrap(env, action === 'approve' ? '批量通过产量审批' : '批量驳回产量审批')
  const processedIds = Array.isArray(data.processedIds) ? data.processedIds.map(text) : []
  return {
    processedIds,
    action,
    postedCount: num(data.postedCount),
  }
}

/** 加载任务审批（领取申请）矩阵记录 */
export async function loadTaskApprovals(
  baseId: string,
  filter?: ApprovalFilterState,
): Promise<TaskApprovalRecord[]> {
  const qs = buildQuery(baseId, filter)
  const env = await get<Envelope<ReadShell>>(`/base-portal/approvals/tasks?${qs}`)
  const data = unwrap(env, '加载任务审批列表')
  return Array.isArray(data.rows) ? data.rows.map(taskRecordOf) : []
}

/** 批量审批任务领取申请（驳回必填原因） */
export async function batchReviewTaskApprovals(
  baseId: string,
  ids: readonly string[],
  action: ApprovalAction,
  reason = '',
): Promise<BatchReviewResult> {
  const validBaseId = requireBaseId(baseId)
  const env = await post<Envelope<Record<string, unknown>>>('/base-portal/approvals/tasks/batch', {
    baseId: validBaseId,
    ids: [...ids],
    action,
    reason: reason.trim(),
  })
  const data = unwrap(env, action === 'approve' ? '批量通过任务审批' : '批量驳回任务审批')
  const processedIds = Array.isArray(data.processedIds) ? data.processedIds.map(text) : []
  return {
    processedIds,
    action,
    postedCount: num(data.postedCount),
  }
}
