// 结算申请批量提交草稿 (双轨): API 轨 /settle/draft-submit-batch 返回 {updated}, 成功后按同份计划
// 本地回灌并重拉台账; mock 轨逐批校验后整批落。从 settles.ts 拆出以守 web 巨文件 800 行线。
import { post } from '@/api/http'
import type { Envelope } from '@/data/helpers'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { applyStepPlan, type SettleStepPlan } from '@/biz/settle'
import { applyBatchKey } from '@/biz/settleBatch'
import { nowStr } from '@/utils/format'
import {
  SETTLE_API_ON, syncAppliesAfterBatchWrite, sessionAcct, unwrap,
} from './settleStore'
import type { SettleApply } from './settles'

export async function submitDraftBatch(rows: SettleApply[]): Promise<void> {
  if (!rows.length) return
  if (!SETTLE_API_ON) {
    submitDraftBatchLocal(rows)
    return
  }
  unwrap(await post<Envelope<{ updated: number }>>('/settle/draft-submit-batch',
    { ids: rows.map((a) => a.id) }), '批量提交草稿')
  submitDraftBatchLocal(rows)
  await syncAppliesAfterBatchWrite()
}

function submitDraftBatchLocal(rows: SettleApply[]): void {
  const groups = new Map<string, SettleApply[]>()
  for (const r of rows) {
    const key = applyBatchKey(r)
    const group = groups.get(key)
    if (group) group.push(r)
    else groups.set(key, [r])
  }
  for (const group of groups.values()) {
    const first = group[0]
    const uniform = !!first && group.every((r) => r.state === first.state && (+r.ver || 1) === (+first.ver || 1))
    if (!uniform || group.some((r) => r.state !== APPLY_STATES.draft)) return
  }
  const at = nowStr()
  for (const r of rows) {
    const plan = applyStepPlan(r, 'submit', { by: r.pm, acct: sessionAcct(r.pm), at })
    if (plan) applySubmitPlan(r, plan)
  }
}

function applySubmitPlan(a: SettleApply, plan: SettleStepPlan): void {
  Object.assign(a, plan.patch, { state: plan.state })
  a.steps.unshift(plan.step)
}
