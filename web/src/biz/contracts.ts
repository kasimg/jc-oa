// 客户合同规则层 —— 借鉴 SRC/web/src/biz/contracts.js (OPT-09, src/biz/ 首块试验田)。
//
// 为什么单拎一层: 规则若直接读 src/data 里的 reactive 数组, 在 Vue 里会绕过响应式追踪
// (computed 之外读模块级数组, 换水后不重算), 而且脱离全局状态就没法单测。
// 这里所有函数都是纯函数 —— 数据由调用方传进来, 视图的 computed 跟着数据走, 测试喂假数组就能钉死口径。
// 口径与迁移前的 src/data/contracts.ts 保持一致, 只搬规则并补齐 SRC 的三条:
// 状态里「签了但没到生效日仍是草稿」、续签窗口可调 (leadDays)、比例↔金额互算在合同额≤0 时透传。
import type { Contract, ContractTerm } from '@/data/contracts'
import type { Receivable } from '@/data/receivables'
import { daysBetween, todayText } from '@/utils/format'
import { moneyDiff, moneyFormat, moneySum, pctAmount, pctFromAmount } from '@/biz/money'
import { parseDec } from '@/biz/decimal'
import { AR_STATES } from '@/biz/state-texts.gen';

/** 客户合同在架态 (contractStatus 派生: 生效中/已过期/未生效/已终止) —— 比较一律引键 (Q25 二期) */
export const CONTRACT_ACTIVE = '生效中'


/** 合同状态 —— 规则产物而非落库列 (没有 status 列, 全由日期算出来) */
export type ContractStatus = '草稿' | '生效中' | '已到期' | '已终止'

/** 到期前多少天开始盯 —— 原站文案「到期前 60 天进「要盯的」」 */
export const WATCH_LEAD_DAYS = 60

/**
 * 状态全由日期算, 不给手改: 终止 > 未签或没录起始日 = 草稿 > 过止日 = 已到期 > 没到起始日 = 草稿 > 生效中。
 * 「签了但还没到生效日」仍是草稿 —— 那时它还不产生任何义务, 所以也不该进要盯的。
 */
export function contractStatus(c: Contract, today = todayText()): ContractStatus {
  if (c.endedOn) return '已终止'
  if (!c.signedOn || !c.from) return '草稿'
  if (c.to && c.to < today) return '已到期'
  if (c.from > today) return '草稿'
  return '生效中'
}

/** 条款计划金额合计 (十进制精确汇总后转 number) */
export function contractTermsTotal(c: Contract): number {
  return Number(moneySum(c.terms.map((t) => t.plan)))
}

/**
 * 条款合计与合同额对不上 —— 最常见也最难查的一类错, 报出来, 不静默按其中一个算。
 * 容差 0.01 (浮点噪音不算错); 合同额为 0 没有比的对象, 不算错。
 */
export function contractMismatch(c: Contract): boolean {
  const amt = parseDec(c.amount)
  if (!amt || amt.int <= 0n) return false
  const diff = parseDec(moneyDiff(moneySum(c.terms.map((t) => t.plan)), c.amount))
  if (!diff) return false
  const magnitude = diff.int < 0n ? -diff.int : diff.int
  return magnitude * 100n > 10n ** BigInt(diff.scale)
}

type TermState = '未启动' | '进行中' | '逾期' | '已收'

/** contractProgress 的节点行: 条款展开 + 按 AR 现算的 billed/got/plan (plan/got 覆盖条款上的字符串形态) */
export type ContractTermProgress = Omit<ContractTerm, 'plan' | 'got'> & {
  plan: number
  got: number
  billed: number
  /** 应收日已过且实收没到计划 —— 催款最硬的依据 */
  late: boolean
  /** 没有任何 AR 挂上来 = 这个节点还没走到财务那一步, 与「开了票没收到钱」是两回事 */
  untouched: boolean
}

export interface ContractProgress {
  terms: ContractTermProgress[]
  plan: number
  got: number
  billed: number
  mismatch: boolean
  late: ContractTermProgress[]
}

/**
 * 一份合同的收款执行情况 (SRC biz/contracts.js:31-55 同构)。
 *
 * 计划金额来自条款, 已开票/已回款来自 AR —— **不在条款上存这两个数**: 存了就要维护两处, 两处迟早会不一致。
 * AR 按 contractId+termKey 挂到条款 (SRC arOfTerm); 存量 AR 没带这两键 = 还没从合同路径走过, 一律未启动。
 * mismatch 复用 contractMismatch (本仓口径: 合同额 0 没有比的对象, 不算错)。
 */
export function contractProgress(c: Contract, receivables: Receivable[], today = todayText()): ContractProgress {
  const terms: ContractTermProgress[] = c.terms.map((t) => {
    const ars = receivables.filter(r => r.contractId === c.id && r.termKey === t.k)
    const billed = ars.filter(r => r.invoice).reduce((n, r) => n + r.amount, 0)
    const got = ars.filter(r => r.state === AR_STATES.paid).reduce((n, r) => n + r.amount, 0)
    const plan = Number(t.plan) || 0
    return {
      ...t, billed, got, plan,
      late: !!t.due && t.due < today && got < plan,
      untouched: !ars.length,
    }
  })
  return {
    terms,
    plan: terms.reduce((n, t) => n + t.plan, 0),
    got: terms.reduce((n, t) => n + t.got, 0),
    billed: terms.reduce((n, t) => n + t.billed, 0),
    mismatch: contractMismatch(c),
    late: terms.filter(t => t.late),
  }
}

/**
 * 收款节点状态 (SRC Contracts.vue:220-223 判序同构)。
 * 「还没走到财务」(untouched) 和「钱没到账」是两回事, 不能都显示成未回款;
 * 逾期先于收满判 —— 应收日已过才看收没收满。
 */
export function contractTermState(t: Pick<ContractTermProgress, 'untouched' | 'late' | 'got' | 'plan'>): TermState {
  if (t.untouched) return '未启动'
  if (t.late) return '逾期'
  if (t.got >= t.plan) return '已收'
  return '进行中'
}

type ContractAlertKind = '到期' | '对不上' | '逾期未收'

export interface ContractAlert {
  c: Contract
  kind: ContractAlertKind
  /** 到期 = 还剩几天; 逾期未收 = 已逾期几天; 对不上 = null (没有时间维度) */
  days: number | null
  term?: ContractTermProgress
  what: string // 什么情况
  why: string // 不管会怎样
}

/**
 * 一份合同要盯的问题。判断标准与其余模块一致: 有时间点、到点必须有人做、不做有具体后果 —— 缺一条就是噪音。
 * 只有「到期」限生效中 (草稿还没产生义务、已终止已经收口, 都不盯续签);
 * 对不上与逾期未收照报 —— 钱和账不随合同状态消失, 挂着错的条款与没收的款不会自己变对。
 * 逾期未收的实收按 AR per-term 现算 (contractProgress), 不读条款上的登记字段。
 */
export function contractAlertsFor(c: Contract, receivables: Receivable[], today = todayText(), leadDays = WATCH_LEAD_DAYS): ContractAlert[] {
  const st = contractStatus(c, today)
  const p = contractProgress(c, receivables, today)
  const out: ContractAlert[] = []
  if (st === CONTRACT_ACTIVE && c.to) {
    const d = daysBetween(today, c.to)
    if (d <= leadDays) {
      out.push({
        c,
        kind: '到期',
        days: d,
        what: d < 0 ? `已过期 ${-d} 天` : `${d} 天后到期`,
        why: '到期不续签就是无合同履约，出了争议没有依据',
      })
    }
  }
  if (p.mismatch) {
    out.push({
      c,
      kind: '对不上',
      days: null,
      what: `条款合计 ${moneyFormat(p.plan)} ≠ 合同额 ${moneyFormat(c.amount || 0)}`,
      why: '按哪个数收款说不清，开票金额也就没有依据',
    })
  }
  for (const t of p.late) {
    out.push({
      c,
      kind: '逾期未收',
      term: t,
      days: daysBetween(t.due, today),
      what: `「${t.node}」应于 ${t.due} 收 ${moneyFormat(t.plan)}，实收 ${moneyFormat(t.got)}`,
      why: '合同约定的付款节点已过 —— 这是催款最硬的依据',
    })
  }
  return out
}

/**
 * 全站「要盯的合同」: 合同 × 问题 展开成行并按 days 倒序 ——
 * 一份合同可以同时踩到三类问题, 每类各占一行; 对不上没有时间维度, days null 按 0 排。
 */
export function contractAlerts(contracts: Contract[], receivables: Receivable[], today = todayText(), leadDays = WATCH_LEAD_DAYS): ContractAlert[] {
  return contracts
    .flatMap((c) => contractAlertsFor(c, receivables, today, leadDays))
    .sort((a, b) => (b.days ?? 0) - (a.days ?? 0))
}

/**
 * 收款节点的比例 → 金额 (界面上两个框是同一件事的两种写法, 只填一个)。
 *
 * 透传口径: 合同额 ≤ 0 (框架协议填 0 / 还没填) 时算不出来 —— 返回空串, 调用方据此**不动**人填的那个值,
 * 不要把人填的清成 0; 来源框清空时同样返回空串, 另一边跟着清空, 而不是留一个算出来的旧值。
 * 金额取两位、比例取四位 (0.01% 精度足够, 再多是浮点噪音)。
 */
export function termAmountFromPct(pct: string | number, total: string | number): string {
  const t = parseDec(total)
  if (String(pct).trim() === '' || !t || t.int <= 0n) return ''
  if (!parseDec(pct)) return ''
  return pctAmount(pct, total)
}

/** 收款节点的金额 → 比例, 透传口径见 termAmountFromPct */
export function termPctFromAmount(amount: string | number, total: string | number): string {
  const t = parseDec(total)
  if (String(amount).trim() === '' || !t || t.int <= 0n) return ''
  if (!parseDec(amount)) return ''
  return pctFromAmount(amount, total)
}

// —— 状态徽标 (刀3批3 自两视图下沉: /contracts 台账与客户详情「客户合同」卡共用同一把钟) ——

/** 合同在架状态徽标: 草稿=plain / 生效中=teal / 已到期=warn / 已终止=down */
export const CONTRACT_STATUS_BADGE: Record<ContractStatus, string> = {
  草稿: 'badge plain',
  生效中: 'badge teal',
  已到期: 'badge warn',
  已终止: 'badge down',
}

/** 「要盯的」告警类别徽标: 到期=plain / 对不上=warn / 逾期未收=down */
export const CONTRACT_KIND_BADGE: Record<ContractAlertKind, string> = {
  到期: 'badge plain',
  对不上: 'badge warn',
  逾期未收: 'badge down',
}

/** 收款节点履约态徽标: 未启动=plain / 进行中=info / 逾期=warn / 已收=up */
export const CONTRACT_TERM_BADGE: Record<TermState, string> = {
  未启动: 'badge plain',
  进行中: 'badge info',
  逾期: 'badge warn',
  已收: 'badge up',
}
