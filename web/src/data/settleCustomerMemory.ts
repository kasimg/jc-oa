// 客户结算 mock 内存台账与汇总 (独立模块避免 data 层环: settleStore -> 此处 <- settleCustomer)
// ticket 03/04/05: mock 保留升级前同月多笔存量; 新建/迁月按月唯一由 mockSave 校验;
// 项目级结算周期 (同客户项目互不影响); 汇总按项目×归属月相加。
import { cents, centsAdd } from '@/biz/money'
import type {
  SettleCustomerHistoryEntry,
  SettleCustomerLine,
  SettleCustomerSnapshot,
  SettleCycleType,
  SettleEntryMode,
} from '@/data/settleCustomer'

export interface MockCustomerPeriod {
  id: string
  project: string
  month: string
  startOn: string
  endOn: string
  mode?: SettleEntryMode
  lines: SettleCustomerLine[]
  total: number
  updatedAt: string
  /** 创建时间 (mock 存量样本可显式给定, 缺省回落 updatedAt) */
  createdAt?: string
  version: number
  legacy: boolean
  pendingVerify: string[]
  snapshot: SettleCustomerSnapshot
  /** 选填结算说明 (更正保留) */
  remark?: string
  /** 创建人显示名快照 (创建时写入, 更正/迁月不改写) */
  createdByName?: string
  /** 历次更正历史 (原因/操作人/时间/前后值) */
  history?: SettleCustomerHistoryEntry[]
}

interface MockCustomerCycle {
  type: SettleCycleType
  startDay: number | null
  endDay: number | null
}

/** 内存 mock 台账: periodId → 已保存结算期 */
export const MOCK_PERIODS = new Map<string, MockCustomerPeriod>()

/** 内存 mock 项目周期: 项目 id → 周期规则 (同客户不同项目各自独立) */
export const MOCK_CYCLES = new Map<string, MockCustomerCycle>()

let periodSeq = 0
let lineSeq = 0

export function nextMockPeriodId(): string {
  periodSeq += 1
  return `mp-${periodSeq}`
}

export function nextMockLineId(): string {
  lineSeq += 1
  return `ml-${lineSeq}`
}

export function resetMockCustomerStore(): void {
  MOCK_PERIODS.clear()
  MOCK_CYCLES.clear()
  periodSeq = 0
  lineSeq = 0
}

/** 本地 mock 已保存客户结算台账汇总 (供项目概览/看板 mock 派生项目应收) */
export function mockCustomerTotals(project = '', month = ''): Array<{ project: string, month: string, total: number }> {
  const sums = new Map<string, { project: string, month: string, total: number }>()
  for (const rec of MOCK_PERIODS.values()) {
    if (project && rec.project !== project) continue
    if (month && rec.month !== month) continue
    const key = `${rec.project}|${rec.month}`
    const hit = sums.get(key)
    if (hit) hit.total = centsAdd(hit.total, rec.total)
    else sums.set(key, { project: rec.project, month: rec.month, total: cents(rec.total) })
  }
  return [...sums.values()]
}
