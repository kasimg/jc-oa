// 结算域数据层 —— 台账 + 落库段 + 后端双轨接线 (D-settle, 契约 docs/api-contracts/settles.md §2/§3)。
//
// 规则层在 src/biz/settle.ts: 一个审批动作要把状态改成什么、留哪一条痕、通知谁 —— 只**出计划**, 不碰 reactive 数组。
// 落库段在本文件(申请链)与各子模块: 拿计划 mutate 行(mock 轨) / 按端点上行走留痕(API 轨)。
// 覆盖两条链: 结算**申请**链(PM→商务→供应商确认→总经办→财务, C4 起与 server 实序同源) 与结算**单**链
// (供应商发起→财务审批→供应商上传材料→财务确认→付款, 0924-01 起发起权在供应商)。
// 为什么值这点绕: 状态推进的规则一旦散进页面或数据层, 页面就会为了「下一格是谁」再抄一遍,
// 抄的那份迟早和规则这份对不上 —— 对不上的那天, 同一张申请在列表和详情里会显示两个状态
// (SRC/pages/Settle.vue:200-204 的戒律)。计划同时是后端事务化的形状: {state, patch, step} 一次上行即一个事务。
// 避坑(分析 §2 S1): 这里不产生第二份真相 —— 状态仍只存在申请行上, 计划是动作的产物, 不落库。
// 刀D2 拆分 (2026-11-09): 台账与双轨接线 (settleStore) 催办 (settleUrge) 付款待办/资金聚合/付款标记
//   (settlePay) 各住子模块 —— 本文件保留行形状 + 申请侧读写 + 结算单侧读写 + 月报派生 + 文尾汇总转发
//   (引用方 import 不变)。
import { fetchBlob, patch, post } from '@/api/http'
import type { Envelope } from '@/data/helpers'
import { PROJECTS } from './projects'
import { SUPPLIERS, type Supplier } from './suppliers'
import { money, nowStr, sessionName, sessionUser } from '@/utils/format'
import { downloadBlob } from '@/utils/csv'
import { SETTLE_API_ON, SETTLE_APPLIES, SETTLE_BILLS, applyApplyRow, applyBillPatch, applyBillRow, bodyOf, normalizeApply, normalizeBill, removeApplyRows, syncAppliesAfterWrite, sessionAcct, supName, unwrap } from './settleStore'
import {
  BILL_FIRST,
  BILL_OFF,
  BILL_TRANSITIONS,
  BILL_UPLOAD_FROM,
  type BillState,
  type SettleCombo,
  type SettleStepPlan,
  applyStepPlan,
  step,
  payFailPatch,
  payNotePatch,
  BILL_PAY_FROM,
  billApprovePatch,
  BILL_VOID_FROM,
  comboKeyOf,
  billDocName,
  buildBill,
  checkRepay,
  defaultAcct,
  finConfirmPatch,
  linesTotal,
  pendingGeneration,
  repayPatch,
  sameCombo,
  uploadPatch,
  uploadWhy,
  voidPatch,
  withdrawPatch,
} from '@/biz/settle';
import { SETTLE_RETURNED } from '@/biz/settle';;
import { applyBatchKey } from '@/biz/settleBatch'
import { isDraftApplyRows } from '@/biz/settleDelete'
import { APPLY_STATES } from '@/biz/state-texts.gen';
import { comboAvailable, comboMetaOf, priceAtMonth, priceAtMonthRange, projectRefPriceOf, splitMonthRange } from '@/biz/pricing'
import type { AttachFile } from '@/biz/attach'
import type { SettleLine } from './settleLine'
/** 审批节点留痕 */
export interface SettleStep {
  node: string
  ok: boolean
  who: string
  /** 操作人的登录账号 (U08 / 0924-2 第 4 条): API 轨由后端从会话 `created_by` 反查, 演示档没有真实点击故不写, 展示层显「—」 */
  acct?: string
  role: string
  at: string
  note: string
}
export interface SettleApply {
  id: string // SA-YYMM-NNN
  at: string
  pm: string // 发起人
  sup: string // 供应商 id
  /** 供应商显示名 (B6 Q-C 行内字段, 服务端解析; 显示一律吃此键, 禁拉供应商主档拼) */
  supplierName?: string
  proj: string // 项目 id
  month: string // 结算周期 yyyy-MM
  payMonth: string // 付款月份 yyyy-MM
  payer: string // 打款公司短名
  way: string // 付款方式(申请级)
  state: string
  ver: number // 版本, 驳回重走 +1
  note: string
  steps: SettleStep[]
  lines: SettleLine[]
  attachments?: AttachFile[] // 整批共用附件 (2026-12-17; 批内每张各存同一份, 缺省/历史行 [] 由 normalizeApply 兜底)
  /** 发起批次 (V236, 批量发起同批 BT-NNN; 单张/存量为空, 消费端兜底 id 同批) */
  batch?: string
  /** 该供应商是否已开通可登录门户的账号 (服务端下发, s00xx 约定, 停用/软删不算)。
   *  缺省 undefined = mock 轨/历史行, 判据回落到本地账号表 (biz/settle supHasAccountOf) */
  supAccount?: boolean
  /** 待供应商确认时本家是否已确认 (按当前版本留痕算; 服务端下发, normalizeApply 兜底 false) */
  supplierConfirmed?: boolean
}

// 审批链的规则表(节点顺序/节点角色/链外态)、动作计划、金额口径与结算单成单/拆批规则搬进 src/biz/settle.ts (OPT-12/13),
// 这里 import 自用 + 原样再导出 —— 定义只有一份, 既有引用方(视图/门户)不用改路径

/** 付款方式词单源 —— 词面收编 C2 生成链 (state-texts.gen.ts), re-export 保原名 */

/** 供应商档案（结算单详情弹窗取地址/主对接人电话/框架协议号） */
export function supOf(id: string): Supplier | undefined {
  return SUPPLIERS.find((s) => s.id === id)
}

// —— [F07] 发起结算弹窗行级口径: 结算数量默认 = 结算周期当月日报 − 同月已结算/在途申请已占的量 ——

/** 结算周期当月该项目×该供应商日报中 type+unit 的产量合计 (daily 按月聚合) */
export function monthDailyQty(projId: string, sup: string, month: string, type: string, unit: string): number {
  const daily = PROJECTS.find((p) => p.id === projId)?.daily ?? []
  let sum = 0
  for (const d of daily) {
    if (d.sup !== sup || d.date.slice(0, 7) !== month) continue
    for (const it of d.items) {
      if (it.type === type && it.unit === unit) sum += it.qty
    }
  }
  return sum
}

/** 定位一条可结算组合：组合行 id 优先，缺键的历史投影行只拿 type|unit 认 */
interface ComboRef {
  comboId?: string // 挂载的二级组合行 id (ProjItem.comboId); 缺省 / '' = legacy 投影行无键
  type: string
  unit: string
}

/** 同月已结算/在途申请(非草稿非已回退)该组合已占的量 (草稿未提交不占); 扣量认组合行 id (`sameCombo`):
 *  不同 comboId 的同 type|unit 不互相合并、也不互相扣; 历史行缺 comboId 时回退 type|unit (旧口径)。
 *  `exceptId` = 重提时排除正在改的那一张自己 (SRC biz/settle.js `settledQtyMap` 同义, F86) */
export function occupiedQty(projId: string, sup: string, month: string, combo: ComboRef, exceptId = ''): number {
  return SETTLE_APPLIES
    .filter((a) => a.proj === projId && a.sup === sup && a.month === month && a.id !== exceptId
      && a.state !== APPLY_STATES.draft && a.state !== SETTLE_RETURNED)
    .flatMap((a) => a.lines)
    .reduce((s, l) => (sameCombo(l, combo) ? s + l.qty : s), 0)
}

/**
 * 该供应商在这个项目里**可结算的计价组合** —— 发起 / 修改重提弹窗的明细行只从这一份展开
 * (SRC biz/settle.js `combosOf` 同位, F86)。
 *
 * 明细的数据类型与结算单位只能来自计价明细 (BR-STL-9): 让 PM 自己敲类型, 同一个东西会出现三种
 * 写法, 结算单就再也合不起来。key = 组合行 id (`ProjItem.comboId`, V297 三层模型), 同一 type|unit
 * 下挂两个不同组合行就是两个组合、不合并; 历史投影行缺键时回退旧三键「类型|单位|环节」拼串
 * (服务端 SettlePricingGate 的 legacy 回退同口径)。「已结 / 在途」的量只从同组合的第一行扣
 * (同 comboId 去重, 日报的量也只记在第一行), 否则重复行会被扣两次。
 */
export function settleCombos(projId: string, sup: string, month: string, exceptId = ''): SettleCombo[] {
  const p = PROJECTS.find((x) => x.id === projId)
  const party = p?.parties.find((x) => x.sup === sup)
  if (!p || !party) return []
  const seen = new Set<string>()
  return party.items.filter((i) => comboAvailable(p, i.comboId)).map((i) => {
    const rg = priceAtMonthRange(i, month)
    const daily = month ? monthDailyQty(projId, sup, month, i.type, i.unit) : 0
    const comboId = i.comboId ?? ''
    const occKey = comboId || `${i.type}|${i.unit}` // 同组合只从第一行扣: 有 id 认 id, 缺键回退 type|unit
    const settled = seen.has(occKey) ? 0 : occupiedQty(projId, sup, month, { comboId, type: i.type, unit: i.unit }, exceptId)
    seen.add(occKey)
    const supplierPrice = month ? priceAtMonth(i, month) : null // 供应商当期 → 项目执行参考价 → 留空
    const ap = supplierPrice ?? projectRefPriceOf(p, comboId)
    return {
      key: comboKeyOf(i), comboId, type: i.type, unit: i.unit, stage: i.stage || '',
      ...comboMetaOf(p, comboId),
      ap,
      done: Number(i.done) || 0,
      monthDaily: daily,
      monthSettled: settled,
      monthDone: Math.max(0, daily - settled),
      noPrice: month ? ap == null : false,
      split: month ? splitMonthRange(i, month) : false,
      rangeText: rg ? `${rg.from} ~ ${rg.to}` : (supplierPrice == null && ap != null ? '项目执行参考价' : ''),
    }
  })
}
/** 同月序号顺延生成 SA-YYMM-NNN */
export function nextApplyId(month: string): string {
  const ym = month.slice(2, 7).replace('-', '')
  const prefix = `SA-${ym}-`
  let max = 0
  for (const a of SETTLE_APPLIES) {
    if (a.id.startsWith(prefix)) max = Math.max(max, Number(a.id.slice(prefix.length)) || 0)
  }
  return `${prefix}${String(max + 1).padStart(3, '0')}`
}
/** 批次号: BT-NNN 全量递增 (照后端 SettleMapping.nextBatchCode 按 batch 列全量判重; 生成写法照 nextApplyId) */
function nextBatchCode(): string {
  let max = 0
  for (const a of SETTLE_APPLIES) {
    if (a.batch?.startsWith('BT-')) max = Math.max(max, Number(a.batch.slice(3)) || 0)
  }
  return `BT-${String(max + 1).padStart(3, '0')}`
}
/** 落库段: 把规则层(src/biz/settle.ts)出的计划写进行。规则只说「改成什么、留哪条痕」,
 *  痕落在头还是尾是落库细节(草稿提交留在链首), 所以 where 由调用方定 */
function applyStepToLocal(a: SettleApply, plan: SettleStepPlan, where: 'push' | 'unshift' = 'push'): void {
  Object.assign(a, plan.patch, { state: plan.state })
  if (where === 'unshift') a.steps.unshift(plan.step)
  else a.steps.push(plan.step)
}

/** 同批全部行 (batch_key = batch_code 空回退自身单号; 锚行一定在内, 单号升序) */
function batchOf(a: SettleApply): SettleApply[] {
  const key = applyBatchKey(a)
  const others = SETTLE_APPLIES.filter((x) => x.id !== a.id && applyBatchKey(x) === key)
  return [a, ...others].sort((x, y) => String(x.id).localeCompare(String(y.id)))
}
function uniformBatch(rows: SettleApply[]): boolean {
  const s = rows[0]
  return !!s && rows.every((r) => r.state === s.state && (+r.ver || 1) === (+s.ver || 1))
}

/** 通过: 推进到下一节点并留痕; 已结算则不动。门户供应商确认时 who 显式传对接人(读不到主站 session);
 *  note 为可选通过意见 (空白不落); API 轨 who/note 非空才携带。
 *  整批同起同落: 待供应商确认只标本家 supplierConfirmed 并留痕, 全批标齐才整批推进 */
export async function passApply(a: SettleApply, who = '', note = ''): Promise<void> {
  const by = who || sessionName()
  const cleanNote = note.trim()
  if (!SETTLE_API_ON) {
    const rows = batchOf(a)
    if (!uniformBatch(rows)) return
    const ctx = { by, acct: sessionAcct(by), at: nowStr(), note: cleanNote }
    if (a.state === APPLY_STATES.sup) {
      if (!a.supplierConfirmed) {
        const plan = applyStepPlan(a, 'pass', ctx)
        if (plan) {
          a.supplierConfirmed = true
          a.steps.push(plan.step)
        }
      }
      if (rows.every((r) => r.supplierConfirmed)) {
        const plan = applyStepPlan(a, 'pass', ctx)
        if (plan) for (const r of rows) Object.assign(r, plan.patch, { state: plan.state, supplierConfirmed: false })
      }
      return
    }
    for (const r of rows) {
      const plan = applyStepPlan(r, 'pass', ctx)
      if (plan) applyStepToLocal(r, plan)
    }
    return
  }
  await syncAppliesAfterWrite(normalizeApply(unwrap(await post<Envelope<SettleApply>>('/settle/pass', bodyOf({ id: a.id, who, note: cleanNote })), '审批通过')))
}

/** 驳回: 一律回发起人(已回退), 意见必填(校验规则在 checkSettleAction, 后端 STL-0003 兜底), 版本 +1;
 *  已结算之后的「财务驳回」同一条出口, 留痕节点名由计划区分; 整批共用同一份意见同落 */
export async function rejectApply(a: SettleApply, note: string, who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    const rows = batchOf(a)
    if (!uniformBatch(rows)) return
    const ctx = { by, acct: sessionAcct(by), at: nowStr(), note }
    for (const r of rows) {
      const plan = applyStepPlan(r, 'reject', ctx)
      if (plan) applyStepToLocal(r, plan)
    }
    return
  }
  await syncAppliesAfterWrite(normalizeApply(unwrap(await post<Envelope<SettleApply>>('/settle/reject', bodyOf({ id: a.id, note, who })), '驳回')))
}

/** 修改重提这一轮要写回的内容（弹窗里改的表头 + 明细，SRC `resubmitPatch` 的 patch 半边） */
interface ResubmitApplyInput {
  month: string
  payMonth: string
  payer: string
  way: string
  note: string
  lines: SettleLine[]
  attachments?: AttachFile[] // 本轮附件列表 (整份覆盖; 缺省/undefined 时服务端保持原值)
}

/**
 * 被驳回/草稿 重新提交: 回「待商务审批」, 全链路重走。
 * 带 `data` = 从「修改重提」弹窗来的（F86）：先把这一轮改的表头与明细写进行里再走状态那一步 ——
 * 已回退的单要改的就是这两样，点一下就地重提等于把驳回意见原样再提交一遍。
 * API 轨把同一份 data 一起上行，服务端按行落库表头与明细。
 */
export async function resubmitApply(a: SettleApply, data?: ResubmitApplyInput): Promise<void> {
  if (!SETTLE_API_ON) {
    const rows = batchOf(a)
    if (!uniformBatch(rows)) return
    const ctx = { by: sessionName(), acct: sessionUser(), at: nowStr() }
    for (const r of rows) {
      const plan = applyStepPlan(r, 'resubmit', ctx)
      if (r.id === a.id && data) Object.assign(r, data)
      if (plan) applyStepToLocal(r, plan)
    }
    return
  }
  await syncAppliesAfterWrite(normalizeApply(unwrap(await post<Envelope<SettleApply>>('/settle/resubmit', { id: a.id, ...(data ?? {}) }), '重新提交')))
}

/** 整批重提 (2026-12-21 批次抽屉刀): API 轨对锚行发一次 /settle/resubmit, items 带各单号的本轮修改 */
export async function resubmitApplyBatch(rows: SettleApply[], datas?: ResubmitApplyInput[]): Promise<void> {
  const anchor = rows[0]
  if (!anchor) return
  if (!SETTLE_API_ON) {
    if (!uniformBatch(rows)) return
    const ctx = { by: sessionName(), acct: sessionUser(), at: nowStr() }
    for (let i = 0; i < rows.length; i++) {
      const r = rows[i]!
      const plan = applyStepPlan(r, 'resubmit', ctx)
      const data = datas?.[i]
      if (data) Object.assign(r, data)
      if (plan) applyStepToLocal(r, plan)
    }
    return
  }
  const items = rows.map((r, i) => {
    const d = datas?.[i]
    if (!d) return { id: r.id }
    const { month, payMonth, payer, way, note, lines } = d
    return { id: r.id, month, payMonth, payer, way, note, lines }
  })
  const attachments = datas?.[0]?.attachments
  const body = { id: anchor.id, items, ...(attachments !== undefined ? { attachments } : {}) }
  await syncAppliesAfterWrite(normalizeApply(unwrap(await post<Envelope<SettleApply>>('/settle/resubmit', body), '重新提交')))
}

/**
 * 撤回（0924-01）：只在商务审批前，落回草稿并解锁明细；过了商务再撤，后面几关核过的那一遍就白核了。
 * 窗口与「发起人本人」两条判据都在 checkSettleAction/applyStepPlan，这里只落库。
 * L12 接真：API 轨 POST /settle/withdraw {id} → 写后整行回读原地重注（steps 尾=「PM 撤回」）；
 * mock 轨保持本地 mutate 语义不变。
 */
export async function withdrawApply(a: SettleApply): Promise<void> {
  if (!SETTLE_API_ON) {
    const rows = batchOf(a)
    if (!uniformBatch(rows)) return
    const at = nowStr()
    for (const r of rows) {
      const by = r.pm || sessionName()
      const plan = applyStepPlan(r, 'withdraw', { by, acct: sessionAcct(by), at })
      if (plan) applyStepToLocal(r, plan)
    }
    return
  }
  await syncAppliesAfterWrite(normalizeApply(unwrap(await post<Envelope<SettleApply>>('/settle/withdraw', { id: a.id }), '撤回')))
}

/** 提交草稿(草稿 → 待商务审批): 留痕人是发起人本人, 不是代点的会话人; 整批同落 */
export async function submitDraft(a: SettleApply): Promise<void> {
  if (!SETTLE_API_ON) {
    const rows = batchOf(a)
    if (!uniformBatch(rows)) return
    const at = nowStr()
    for (const r of rows) {
      const plan = applyStepPlan(r, 'submit', { by: r.pm, acct: sessionAcct(r.pm), at })
      if (plan) applyStepToLocal(r, plan, 'unshift')
    }
    return
  }
  await syncAppliesAfterWrite(normalizeApply(unwrap(await post<Envelope<SettleApply>>('/settle/draft-submit', { id: a.id }), '提交草稿')))
}


/** 批量提交草稿 (实现拆至 settleDraftBatch.ts, 守巨文件线) */
export { submitDraftBatch } from './settleDraftBatch'
// —— 发起结算申请(数据层部分自 ProjSettleInitModal.submit 收拢, 双入口共用) ——
interface CreateApplyInput {
  proj: string
  sup: string
  month: string // 结算周期 yyyy-MM
  payMonth: string
  payer: string // 非草稿必填(视图校验, 后端 STL-0005 兜底)
  way: string
  note: string
  lines: SettleLine[]
  asDraft: boolean
  attachments?: AttachFile[] // 整批共用附件 (可空, 批内每张落同一份)
}

/** 发起结算申请: ver=1, 草稿(steps 空)或待商务审批(steps=[PM 提交]); mock 轨同步写项目留痕(原弹窗逻辑逐字迁移) */
export async function createApply(inp: CreateApplyInput): Promise<SettleApply> {
  if (!SETTLE_API_ON) {
    const at = nowStr()
    const total = linesTotal(inp.lines)
    const apply: SettleApply = {
      id: nextApplyId(inp.month),
      at,
      pm: sessionName(),
      sup: inp.sup,
      proj: inp.proj,
      month: inp.month,
      payMonth: inp.payMonth,
      payer: inp.payer,
      way: inp.way,
      state: inp.asDraft ? '草稿' : '待商务审批',
      ver: 1,
      note: inp.note,
      steps: inp.asDraft ? [] : [step('PM 提交', sessionName(), '项目负责人', at, inp.note, true, sessionUser())],
      lines: inp.lines,
      attachments: inp.attachments ?? [],
    }
    SETTLE_APPLIES.unshift(apply)
    const raw = PROJECTS.find((x) => x.id === inp.proj)
    if (raw) {
      raw.logs.unshift({
        at, act: inp.asDraft ? '存结算草稿' : '发起结算申请', who: sessionName(),
        detail: `${supName(inp.sup)} ${inp.month} 金额 ${money(total)}`,
      })
    }
    return apply
  }
  // API 轨: 只调 /settle/create 单端点(data=新申请行 unshift), 不本地写项目留痕 —— 项目行由下次换水收敛
  const env = await post<Envelope<SettleApply>>('/settle/create', {
    proj: inp.proj, sup: inp.sup, month: inp.month, payMonth: inp.payMonth,
    payer: inp.payer, way: inp.way, note: inp.note, lines: inp.lines, asDraft: inp.asDraft,
    attachments: inp.attachments ?? [],
  })
  return applyApplyRow(normalizeApply(unwrap(env, '发起结算申请')))
}

/** 批量发起 (V236): items = 发起请求原样数组; API 轨 /settle/create-batch 同事务全或无,
 *  mock 轨逐张 createApply + 一次调用内共一个 BT-NNN (演示档无事务语义, 逐张落即可) */
export async function createApplyBatch(inp: { items: CreateApplyInput[] }): Promise<SettleApply[]> {
  if (!SETTLE_API_ON) {
    const batch = nextBatchCode()
    const rows: SettleApply[] = []
    for (const item of inp.items) {
      const row = await createApply(item)
      row.batch = batch // 同批共一个批次号 (列表按 applyBatchKey 聚批; 单张 createApply 不带 batch 自成批)
      rows.push(row)
    }
    return rows
  }
  const env = await post<Envelope<SettleApply[]>>('/settle/create-batch', {
    items: inp.items.map((it) => ({
      proj: it.proj, sup: it.sup, month: it.month, payMonth: it.payMonth,
      payer: it.payer, way: it.way, note: it.note, lines: it.lines, asDraft: it.asDraft,
      attachments: it.attachments ?? [],
    })),
  })
  return unwrap(env, '批量发起结算申请').map((raw) => applyApplyRow(normalizeApply(raw)))
}

// —— 按行集的批量写动作 (V236 刀③; 2026-12-21 批次抽屉刀起撤回走整批 withdrawApply, 前端 withdraw-batch 包装退役):
//    服务端同事务全或无返回 {updated}; API 轨无行回读, unwrap 后按 ids 逐张本地置态 (换水收敛 —— markPaid 先例同款) ——

/** 草稿删除 (单张/整批同枚): 物理删 (后端 apply+line+step+关联/载体硬删); mock 轨本地 splice 同义 */
export async function draftDelete(rows: SettleApply[]): Promise<void> {
  const ids = rows.map((a) => a.id)
  if (!SETTLE_API_ON) {
    removeApplyRows(ids)
    return
  }
  unwrap(await post<Envelope<{ updated: number }>>('/settle/draft-delete', { ids }), '删除草稿')
  removeApplyRows(ids)
}

/** 结算申请删除 (行/抽屉整批): 草稿走 draft-delete(settle.apply), 非草稿走 delete(settle.delete); mock 轨同义 */
export async function deleteSettleApplies(rows: SettleApply[]): Promise<void> {
  const ids = rows.map((a) => a.id)
  if (!ids.length) return
  const draft = isDraftApplyRows(rows)
  if (!SETTLE_API_ON) {
    removeApplyRows(ids)
    return
  }
  unwrap(await post<Envelope<{ updated: number }>>(draft ? '/settle/draft-delete' : '/settle/delete', { ids }),
    draft ? '删除草稿' : '删除结算申请')
  removeApplyRows(ids)
}

// —— 结算单(unit② · 0924-01 改供应商发起): 结算单 + 材料 + 付款 ——
/** 结算单附件(盖章件/发票票面) */
export interface BillFile {
  id: string
  name: string
  size: number
  type: string
  at: string
  by: string
  path?: string // 附件落盘相对路径 (E5); 缺省/空串 = 只有元数据无实体件
}
/** 打款备注变更留痕 */
export interface PayNoteLog {
  at: string
  who: string
  from: string
  to: string
}
export interface BillLog {
  at: string
  act: string
  who: string
  /** 操作人的登录账号 (U08), 口径同 `SettleStep.acct` */
  acct?: string
  detail: string
}
/**
 * 财务驳回时归档的那一轮材料快照 (BR-BILL-4): 驳回针对的就是这一轮的盖章件与发票,
 * 被下一轮覆盖之后事后查不到财务当时看的是什么 —— 文件本身不删, 只把这一轮记下来。
 */
interface BillRound {
  ver: number
  at: string
  by: string
  result: string
  note: string
  stampFiles: BillFile[]
  invFiles: BillFile[]
}
/** 付款登记台账条目 (V319 settle_bill_payment 行出参: 日期/金额/备注/操作人/登记时刻;
 *  V345 追加 id/reversed: 红冲只追负数行, 原行 reversed=true) */
export interface BillPayment {
  id?: string | number
  date: string
  amount: number
  note: string
  who: string
  at: string
  reversed?: boolean
  /** 红冲行指向原付款行 id (ticket 06 服务端下发; 缺键/未设置 null) */
  reversedPaymentId?: string | number | null
}
/** 结算单(0924-01 由供应商发起): 待财务审批 → 待供应商上传确认 → 待财务确认 → 待付款 → 支付中 → 支付成功;
 *  支付中 = 分次付款登记过但未付清 (V319, 一次整额付清直落终态);
 *  链外三态 已退回(第一关没批, 申请释放) / 已驳回(材料没过, 归档当轮) / 支付失败(可重新发起付款, 已付保留) */
export interface SettleBill {
  id: string // SB-YYMM-Sxxx, 补结算带 -B
  sup: string
  /** 供应商显示名 (B6 Q-C 行内字段, 服务端解析; 显示一律吃此键, 禁拉供应商主档拼) */
  supplierName?: string
  payer: string
  month: string // 结算周期月(本仓 month 沿用「周期」语义, 付款月看 payMonth)
  payMonth: string
  amount: number // 含奖惩合计(本仓口径: 与申请 applyTotal、月报、成本台账同源; SRC 的 amount 不含奖惩, 见 diff-R13 §13.2)
  bonus: number // 其中奖惩(有符号): 详情弹窗「其中奖惩金额」
  state: string // 见 BILL_STATES (src/biz/settle.ts 单源)
  mid: number // 月中批金额(成单时按付款方式拆批)
  end: number // 月末批金额
  accountId?: string
  bank: string
  bankNo?: string
  acct: string
  holder?: string
  applies: string[]
  /** 财务审批退回时释放的申请号: 已退回单的 applies 清空, 详情弹窗「关联申请」回落这一格 */
  released: string[]
  genAt: string
  genBy: string
  /** 生成结算单那个人的登录账号 (U08)。键名不能叫 `acct`: 结算单行上那一格早就是「收款账号」
   *  (上面的 `acct`), 后端契约同此让名 —— 两处同名就是把两个真相混进一个键。 */
  genAcct?: string
  batchNote: string
  payNote: string // 网银打款备注
  payNoteLogs: PayNoteLog[]
  costAt: string // 成本计入日(支付成功时点快照), '' = 未支付
  costNode: string // 成本挂点(快照), '' = 未支付
  agreementNo: string
  agreementSignedOn?: string
  agreementDateSource?: string
  periods: string[] // 结算周期月列表
  /** 补结算单: 同一「供应商 × 付款月 × 打款公司」的第二张及以后(延期完成的申请事后再结),
   *  单号带 `-B` 尾巴, 独立走盖章件/发票/付款一整套; 原站抓包 settleBills 每行都带该键 */
  supplement: boolean
  /** 材料轮次: 驳回后重传才算新一轮(第一次上传不该显示 v2) */
  ver: number
  rejectNote: string // 最近一次退回/驳回意见
  rounds: BillRound[]
  stampFiles: BillFile[]
  invFiles: BillFile[]
  logs: BillLog[]
  /** 该单被流水核销的合计 (看板后台化 2026-11-07, 服务端经 fin 域窗口按单下发):
   *  支出归集行优先吃此格, 缺键回落本地扫 BANK_FLOWS (mock 轨) */
  flowMatched?: number
  /** 已付合计 (V319 分次付款登记累加; 缺键兜底 0 —— normalizeBill/消费方 Number(x ?? 0)) */
  paidAmount?: number
  /** 待付 = amount - paidAmount (服务端派生直出; 缺键兜底 amount) */
  unpaidAmount?: number
  /** 付款登记台账 (登记正序; 缺键兜底 []) */
  payments?: BillPayment[]
}
/** 供应商发起结算单的入参 (按分组独立指定收款账户, 兼容旧共用 acct) */
interface BillGenOptions {
  who?: string
  acct?: string
  groupAccounts?: { payMonth: string, payer: string, agreementId: string, accountId?: string, acct: string }[]
}

/** 结算单发号 SB-YYMM-Sxxx (补结算 -B/-B2 判重) */
export function nextBillCode(sup: string, payMonth: string, supplement: boolean): string {
  const base = `SB-${payMonth.slice(2, 7).replace('-', '')}-${sup.replace(/-/g, '')}`
  const used = new Set(SETTLE_BILLS.map((b) => b.id))
  for (let n = 0; n < 99; n++) {
    const cand = supplement ? (n === 0 ? `${base}-B` : `${base}-B${n + 1}`) : (n === 0 ? base : `${base}-${n + 1}`)
    if (!used.has(cand)) return cand
  }
  return `${base}-B99`
}

/** 供应商发起结算单：POST /settle/bill-generate (按分组独立绑定收款账户) */
export async function generateBillsFor(sid: string, opts: BillGenOptions = {}): Promise<{ created: SettleBill[] }> {
  if (!SETTLE_API_ON) {
    const by = opts.who || sessionName()
    const at = nowStr()
    const supplier = supOf(sid)
    const accounts = supOf(sid)?.accounts ?? []
    const created: SettleBill[] = []
    for (const g of pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, sid)) {
      const picked = opts.groupAccounts?.find((x) => x.payMonth === g.payMonth && x.payer === g.payer)
      const acct = (picked?.accountId ? accounts.find((a) => a.id === picked.accountId) : undefined)
        ?? accounts.find((a) => a.acct === (picked?.acct || opts.acct)) ?? defaultAcct(accounts)
      const agreement = supplier?.agreements?.find((a) => a.id === picked?.agreementId)
      const b = buildBill(g, { id: nextBillCode(sid, g.payMonth, g.supplement), by, byAcct: sessionAcct(by), at, agreementNo: agreement?.agreementNo ?? supplier?.agreementNo, acct })
      b.agreementSignedOn = agreement?.signedOn ?? supplier?.agreementSignedOn
      SETTLE_BILLS.push(b)
      created.push(b)
    }
    return { created }
  }
  const body = bodyOf({ sup: sid, ...(opts.acct ? { acct: opts.acct } : {}), ...(opts.groupAccounts?.length ? { groupAccounts: opts.groupAccounts } : {}) })
  const out = unwrap(await post<Envelope<{ created?: SettleBill[] }>>('/settle/bill-generate', body), '生成结算单')
  const created = (out.created ?? []).map(normalizeBill)
  for (const b of created) applyBillRow(b)
  return { created }
}

/**
 * 下载结算单 .docx（服务端模板生成，2026-11-25 起不再前端拼 Word HTML）：
 * 二进制走 fetchBlob 单源（401/网络/业务错误分流同 api/http），文件名与后端 FMT_DOC_NAME 同规则。
 */
export async function downloadBillDoc(b: Pick<SettleBill, 'id' | 'payMonth' | 'sup'>): Promise<void> {
  downloadBlob(billDocName(b, supOf(b.sup)), await fetchBlob(`/settle/bill-doc?id=${encodeURIComponent(b.id)}`))
}

/**
 * 财务审批结算单（第一关）：通过 → 待供应商上传确认（收款账户发起时已绑，审批只读不改绑）；
 * 退回 → 已退回、applies 清空、原单号记进 released（供应商据此重新发起重选账户）。
 * 账户与意见两条判据在 checkBillApprove，由弹窗调用；
 * 状态不对 mock 轨静默不动，API 轨由后端 STL-0002 上抛。
 * L12 接真：API 轨 POST /settle/bill-approve {id, pass, note?} 写后整行回读重注。
 */
export async function approveBill(b: SettleBill, pass: boolean, note = '', opts: { who?: string } = {}): Promise<void> {
  const by = opts.who || sessionName()
  if (!SETTLE_API_ON) {
    if (b.state !== BILL_TRANSITIONS.approve.from) return
    applyBillPatch(b, billApprovePatch(b, pass, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-approve', bodyOf({ id: b.id, pass, note })),
    '财务审批',
  )))
}

/**
 * 供应商撤回结算单（仅「待财务审批」窗口; 财务已批之后再撤会作废他人已做的工作）：
 * 与财务审批退回同构 —— 单子留档「已退回」、applies 清空、原单号记进 released，申请回到可发起；
 * 撤回不填理由。状态不对 mock 轨静默不动，API 轨由后端 STL-0002 上抛。
 * API 轨 POST /settle/bill-withdraw {id} 写后整行回读重注。
 */
export async function withdrawBill(b: SettleBill, who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (b.state !== BILL_FIRST) return
    applyBillPatch(b, withdrawPatch(b, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-withdraw', bodyOf({ id: b.id })),
    '撤回结算单',
  )))
}

/** 作废结算单 (未付款): 留档已退回/释放申请/留痕作废结算单; 意见判据在 checkVoid; API 轨 POST /settle/bill-void {id,note} */
export async function voidBill(b: SettleBill, note: string, who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (BILL_VOID_FROM.includes(b.state as BillState)) applyBillPatch(b, voidPatch(b, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(await post<Envelope<SettleBill>>('/settle/bill-void', bodyOf({ id: b.id, note })), '作废结算单')))
}

// —— 结算闭环(unit④): 结算单写动作 —— 状态机单源(BILL_STATES 全集/BILL_FLOW 链/BILL_TRANSITIONS 转移表)
// 与各环节计划 (uploadPatch/finConfirmPatch/payFailPatch/repayPatch/payNotePatch) 在 src/biz/settle.ts (OPT-17),
// 上面再导出; 拆批(splitBatch)随发起权一起搬到成单那一刻(buildBill 内), 财务确认不再重算。
/** 上传的真实文件元信息(门户 File 转记录用) */
export interface UploadFileMeta { name: string; size: number; type: string; path?: string }
/** 供应商上传盖章件+发票并确认 → 待财务确认; V345 起代传也必须带真实文件 (无演示件缺省);
 *  「待供应商上传确认」与「已驳回」两格都能传, 驳回后重传才算新一轮 (ver+1 在 uploadPatch);
 *  API 轨 POST /settle/bill-upload 请求体恒带 files 元信息。 */
export async function billUpload(b: SettleBill, files: { stamps: UploadFileMeta[], invs: UploadFileMeta[] } | undefined, who = ''): Promise<void> {
  if (!SETTLE_API_ON) {
    if (!BILL_UPLOAD_FROM.includes(b.state as BillState)) return
    const by = who || sessionName()
    const at = nowStr()
    const stamps = files?.stamps ?? []
    const invs = files?.invs ?? []
    if (uploadWhy(stamps, invs)) return
    const allStamps: BillFile[] = [...b.stampFiles, ...stamps.map((f, i) => ({ id: `stamp-${b.id}-${b.stampFiles.length + i + 1}`, ...f, at, by }))]
    const allInvs: BillFile[] = [...b.invFiles, ...invs.map((f, i) => ({ id: `inv-${b.id}-${b.invFiles.length + i + 1}`, ...f, at, by }))]
    applyBillPatch(b, uploadPatch(b, allStamps, allInvs, { by, byAcct: sessionAcct(by), at }))
    return
  }
  applyBillRow(normalizeBill(unwrap(await post<Envelope<SettleBill>>('/settle/bill-upload', { id: b.id, ...(who ? { who } : {}), files }), '上传材料并确认')))
}

/**
 * 财务确认材料: 通过 → 待付款(批次沿用成单时算好的 mid/end, 不再重算); 驳回 → 已驳回并归档本轮材料快照。
 * 驳回意见必填的判据在 checkFinConfirm, 视图当堂显示, 这里只据它决定落不落库。
 * L12 接真：API 轨 POST /settle/bill-finance-confirm {id, pass, note?} 两支都走端点
 * (驳回 → 已驳回 status=5 + ver+1, 重传算新一轮), 写后整行回读重注; mock 轨语义不变。
 */
export async function billFinanceConfirm(b: SettleBill, pass = true, note = ''): Promise<void> {
  if (!SETTLE_API_ON) {
    if (b.state !== BILL_TRANSITIONS.confirm.from) return
    applyBillPatch(b, finConfirmPatch(b, pass, note, { by: sessionName(), byAcct: sessionUser(), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-finance-confirm', bodyOf({ id: b.id, pass, note })),
    '财务确认',
  )))
}

/** 待付款记录备注：编辑 payNote 并留痕（仅财务可编辑、内部角色可见）。L09 接真:
 *  API 轨 PATCH /settle/bill-paynote 写后整行回读原地替换; 「—」→「—」无变化不发请求
 *  (与 mock 的 payNotePatch 回 null 同判据短路); mock 轨保持本地 mutate 语义不变 */
export async function setBillPayNote(b: SettleBill, note: string, who = ''): Promise<void> {
  const by = who || sessionName()
  const pn = payNotePatch(b, note, { by, at: nowStr() })
  if (!SETTLE_API_ON) {
    if (pn) Object.assign(b, pn)
    return
  }
  if (!pn) return
  applyBillRow(normalizeBill(unwrap(await patch<Envelope<SettleBill>>('/settle/bill-paynote', { id: b.id, note }), '保存付款备注')))
}

/**
 * 标记付款结果为「支付失败」(待付款/支付中均可标, 已付记录与金额保留): **不落成本快照** ——
 * 计入时点是打款完成，没打出去就不算成本。成功那一支走登记付款 (registerBillPay / 批量 markPaid)。
 * L12 接真：API 轨 POST /settle/bill-mark-result {id, ok:false, note} 写后整行回读重注; mock 轨本地 mutate 不变。
 */
export async function markBillFailed(b: SettleBill, note = '', who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (!BILL_PAY_FROM.includes(b.state as BillState)) return
    applyBillPatch(b, payFailPatch(b, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-mark-result', bodyOf({ id: b.id, ok: false, note })),
    '标记付款结果',
  )))
}

/** 支付失败 → 重新发起付款(净已付 > 0 回「支付中」, = 0 回「待付款」): 原因必填的判据在 checkRepay, 视图当堂显示。
 *  L12 接真：API 轨 POST /settle/bill-repay {id, note}(原因必填 STL-0008 服务端同闸) 整行回读重注。 */
export async function repayBill(b: SettleBill, note: string, who = ''): Promise<void> {
  const by = who || sessionName()
  if (!SETTLE_API_ON) {
    if (b.state !== BILL_OFF.fail) return
    if (checkRepay(note)) return
    applyBillPatch(b, repayPatch(b, note, { by, byAcct: sessionAcct(by), at: nowStr() }))
    return
  }
  applyBillRow(normalizeBill(unwrap(
    await post<Envelope<SettleBill>>('/settle/bill-repay', bodyOf({ id: b.id, note })),
    '重新发起付款',
  )))
}

// ──── 子模块转发 (刀D2 拆分: 同域子模块转发是常驻域入口形态, arch-guard EXEMPT 已带理由登记;
//      与生成链 facade 清欠对象〔跨域借道〕不同类, 转手导出专刀不在其射程) ────

export { SETTLE_API_ON, SETTLE_APPLIES, SETTLE_BILLS, URGE_LOGS, ensureSettlesBoot, refreshSettles, supName, projName } from './settleStore'
export type { UrgeLog } from './settleStore'
export type { SettleLine, MoneyCalcBasisView } from './settleLine'
export { URGE_CHANNEL_INAPP, urgeRows, urgeNoteSeed, urgePreview, urgePm } from './settleUrge'
export type { UrgeRow, UrgeMessage } from './settleUrge'
export {
  payerShorts, payerFull, payerProfile, payrollPaid, PAYROLL_PAYMENTS,
  PAY_KINDS, PAY_KIND_LIST, payTodoBlock, payGroupOf, payTodoRows, reimDetailKv, payMarkSummary,
  apScheduleRows, fundByType, payTodoMonth, fundByMonth, fundByPayer,
  inputInvoiceRows, projPaidRows, projPaidCash, markPaid, registerBillPay, reverseBillPay,
} from './settlePay'
export type {
  PayrollLog, PayrollPay, PayKind, PayTodoRow, ApScheduleRow, FundTypeRow, FundMonthRow,
  FundPayerRow, InInvRow, ProjPaidRow,
} from './settlePay'
