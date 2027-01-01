// 基地门户「绩效规则列表」数据层（对接 /api/base-portal/perf-rules/batch）
import { get, post } from '@/api/http'
import { unwrap } from '@/data/helpers'
import type { Envelope } from '@/data/helpers'
import type { PerfRuleCycleType, PerfRuleDraft, PerfRuleItem } from './perfRulesModel'

interface ReadShell {
  rows: Record<string, unknown>[]
}

const text = (v: unknown): string => (v == null ? '' : String(v))
const num = (v: unknown): number => {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

function toCycle(v: unknown): PerfRuleCycleType {
  return String(v).toUpperCase() === 'DAILY' ? 'DAILY' : 'MONTHLY'
}

export async function fetchPortalPerfRules(baseId: string): Promise<PerfRuleItem[]> {
  if (!baseId) throw new Error('请先选择基地')
  const qs = new URLSearchParams({ baseId })
  const env = await get<Envelope<ReadShell>>(`/base-portal/perf-rules/batch?${qs.toString()}`)
  const data = unwrap(env, '加载绩效规则列表')
  const rows = Array.isArray(data.rows) ? data.rows : []
  return rows.map((r) => ({
    id: text(r.id),
    pricingDetailId: text(r.pricingDetailId),
    projectId: text(r.projectId),
    projectCode: text(r.projectCode),
    projectName: text(r.projectName),
    pricingDetailLabel: text(r.pricingDetailLabel),
    unit: text(r.unit) || '件',
    cycleType: toCycle(r.cycleType),
    floorQty: num(r.floorQty),
    basePerf: num(r.basePerf),
    overUnitPrice: num(r.overUnitPrice),
    configured: Boolean(r.configured),
    deferred: Boolean(r.deferred),
    version: Math.max(1, num(r.version) || 1),
    updatedByName: text(r.updatedByName),
    updatedAt: text(r.updatedAt),
  }))
}

export interface BatchSavePerfRulesResult {
  savedCount: number
  recalculatedMonth?: string
}

export async function savePortalPerfRulesBatch(payload: {
  baseId: string
  ym?: string
  items: PerfRuleDraft[]
}): Promise<BatchSavePerfRulesResult> {
  const env = await post<Envelope<BatchSavePerfRulesResult>>(
    '/base-portal/perf-rules/batch',
    payload,
  )
  return unwrap(env, '批量保存绩效规则')
}
