// 实付支出聚合 (finCashExpense 键, 看板后台化 2026-11-07): /boardfin 现金流两腿 (流水核销/无单据补认)
// 与单据挂载去重的按单核销合计, 由后台算好下发 —— 原始 bankFlows 收 [finance,admin,三总监] 后,
// 非名单角色看板照常出数 (mine 档只含自己可见项目, 非项目行后台不发), 财务侧数字与本地推算逐项等价
// (等价性钉 tests/biz-board-fin-cash.test.ts)。
// 独立换水槽 (不搭 ensureFinBoot 的九键车): coAccounts/bankFlows 收紧后非名单角色 fin 域整槽
// 会失败, 本键必须照常可达 (readRoles=["*"], mine 行裁在服务端链上做)。
// mock 轨 (域关) 不换水: 数组恒空 + 未换水标记 → boards.paidExpenseRows 走本地推算老路 (测试与 mock 不受扰)。
import { reactive } from 'vue'
import { get } from '@/api/http'
import { makeBoot, unwrap, type Envelope } from '@/data/helpers'
import { domainOn } from '@/utils/apiDomains'
import type { PaidExpRow } from './boards'

/** 后端行 wire 形 (src=流水核销/无单据补认/单据挂载 为腿行; src=核销合计 折 map, doc=核销指向的单号) */
interface FinCashRow {
  date?: string
  amount?: number | string
  proj?: string
  src?: string
  doc?: string
}

const FIN_CASH_API_ON = domainOn('fin')

/** ①③ 两腿行 (boards.paidExpenseRows 换水后直接喂, 替代本地扫 BANK_FLOWS) */
export const FLOW_EXPENSE_ROWS = reactive<PaidExpRow[]>([])

/** 按单已核销合计 (doc → 金额), boards.docMatchedAmt 优先吃它, 缺条目回落本地扫 */
export const FLOW_MATCHED = reactive<Record<string, number>>({})

/** 换水落位标记: 未落位时 paidExpenseRows/docMatchedAmt 走本地推算老路 (mock 轨恒走老路) */
let hydrated = false

export const finCashHydrated = (): boolean => hydrated

/** 单据已核销合计: 已换水且 map 有该单 → 合计值; 否则 null (调用方回落本地扫) */
export const flowMatchedOf = (docId: string): number | null => {
  const hit = FLOW_MATCHED[docId]
  return hydrated && hit !== undefined ? hit : null
}

/** 后端行 → 本仓两腿数组 + 合计 map (rows=null 整键不发: 保持现值不清空, OPT-18 同律) */
export function applyFinCashRows(rows?: FinCashRow[] | null): void {
  if (!rows) return
  const legs: PaidExpRow[] = []
  const matched: Record<string, number> = {}
  for (const r of rows) {
    if (r.src === '核销合计') {
      if (r.doc) matched[String(r.doc)] = Number(r.amount) || 0
      continue
    }
    legs.push({
      date: String(r.date ?? ''),
      amount: Number(r.amount) || 0,
      proj: String(r.proj ?? ''),
      src: r.src === '无单据补认' ? '无单据补认' : r.src === '单据挂载' ? '单据挂载' : '流水核销',
    })
  }
  FLOW_EXPENSE_ROWS.splice(0, FLOW_EXPENSE_ROWS.length, ...legs)
  for (const k of Object.keys(FLOW_MATCHED)) delete FLOW_MATCHED[k]
  Object.assign(FLOW_MATCHED, matched)
  hydrated = true
}

/** 换水: GET /api/finCashExpense (mine 裁在服务端链上, 前端零行裁知识) */
export const { boot: ensureFinCashBoot, reset: resetFinCashBoot } = makeBoot(FIN_CASH_API_ON, async () => {
  const d = unwrap(await get<Envelope<{ rows?: FinCashRow[] | null }>>('/finCashExpense'), '读取实付支出聚合')
  applyFinCashRows(d.rows)
}, 'finCash')

void ensureFinCashBoot()
