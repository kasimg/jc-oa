// 基地门户「基地任务」API 数据层（fail-closed：强制携带 baseId）
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import {
  normalizeProjectStatus,
  type BasePortalTaskRow,
  type ProjectSyncStatus,
  type TaskClaimStatus,
  type TaskDraftInput,
  type TaskViewScope,
} from './tasksModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

export interface LoadPortalTasksOptions {
  scope?: TaskViewScope
  status?: 'all' | ProjectSyncStatus
  kw?: string
}

export interface BatchClaimResult {
  claimedIds: string[]
  skippedIds: string[]
  claimDate: string
}

export interface TaskCreateResult {
  id: string
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function normalizeClaimStatus(raw: unknown): TaskClaimStatus {
  const val = text(raw)
  if (val === 'approved' || val === 'pending' || val === 'rejected') return val
  return 'none'
}

function taskRowOf(raw: Record<string, unknown>): BasePortalTaskRow {
  return {
    id: text(raw.id),
    baseId: text(raw.baseId),
    zone: raw.zone == null ? 2 : num(raw.zone),
    projectId: text(raw.projectId),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName),
    projectStartDate: text(raw.projectStartDate),
    projectStatus: normalizeProjectStatus(raw.projectStatus),
    pricingDetailId: text(raw.pricingDetailId),
    pricingDetailLabel: text(raw.pricingDetailLabel),
    unit: text(raw.unit),
    title: text(raw.title),
    ownerUserId: text(raw.ownerUserId),
    ownerName: text(raw.ownerName),
    perfRuleId: text(raw.perfRuleId),
    perfRuleName: text(raw.perfRuleName),
    executorCount: num(raw.executorCount),
    claimedByMe: Boolean(raw.claimedByMe),
    claimDate: text(raw.claimDate),
    claimStatus: normalizeClaimStatus(raw.claimStatus),
    inFlightPendingCount: num(raw.inFlightPendingCount),
  }
}

function assertBaseId(baseId: string): void {
  if (!baseId || !baseId.trim()) {
    throw new Error('请先选择基地')
  }
}

/** 加载当前基地任务列表（强制携带 baseId） */
export async function loadPortalTasks(
  baseId: string,
  options: LoadPortalTasksOptions = {},
): Promise<BasePortalTaskRow[]> {
  assertBaseId(baseId)
  const qs = new URLSearchParams({ baseId })
  if (options.scope) qs.set('scope', options.scope)
  if (options.status && options.status !== 'all') qs.set('status', options.status)
  if (options.kw && options.kw.trim()) qs.set('kw', options.kw.trim())
  const env = await get<Envelope<ReadShell>>(`/base-portal/tasks?${qs.toString()}`)
  const data = unwrap(env, '加载基地任务')
  return Array.isArray(data.rows) ? data.rows.map(taskRowOf) : []
}

/** 新建基地经营任务（强制绑定唯一项目 + 执行计价明细 + 任务负责人，绩效规则可留空） */
export async function createPortalTask(
  baseId: string,
  draft: TaskDraftInput,
): Promise<TaskCreateResult> {
  assertBaseId(baseId)
  const env = await post<Envelope<Record<string, unknown>>>('/base-portal/tasks', {
    baseId,
    projectId: draft.projectId,
    pricingDetailId: draft.pricingDetailId,
    ownerUserId: draft.ownerUserId,
    title: draft.title.trim(),
    perfRuleId: draft.perfRuleId?.trim() || null,
  })
  const data = unwrap(env, '新建基地任务')
  return { id: text(data.id) }
}

/** 批量领取进行中任务（服务端幂等去重 + 拦截暂停/已结束项目） */
export async function batchClaimPortalTasks(
  baseId: string,
  taskIds: readonly string[],
): Promise<BatchClaimResult> {
  assertBaseId(baseId)
  const env = await post<Envelope<Record<string, unknown>>>('/base-portal/tasks/batch-claim', {
    baseId,
    taskIds: Array.from(new Set(taskIds.filter(Boolean))),
  })
  const data = unwrap(env, '批量领取任务')
  const rawClaimed = Array.isArray(data.claimedIds) ? data.claimedIds : []
  const rawSkipped = Array.isArray(data.skippedIds) ? data.skippedIds : []
  return {
    claimedIds: rawClaimed.map(text),
    skippedIds: rawSkipped.map(text),
    claimDate: text(data.claimDate),
  }
}
