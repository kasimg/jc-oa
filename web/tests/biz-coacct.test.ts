// 公司账户纯函数语义单测 (F97, 搬 SRC biz/coAccounts.js + CoAccounts.vue save 的校验段)
// 核心钉死: 账号归一化后比唯一 (空格/横线不算两个账号)、删除拦截的三条原因、
// 变更留痕只记真变了的字段、种子 9 户与 SRC seed-demo.json 逐字同 (两枚还款账户)。
// L07 双轨化后 save/remove 是 async —— 本文件钉的是 mock 轨语义 (stubEnv 先于 import 定档),
// API 轨的接线断言在 tests/fin-wiring.test.ts 的 L07 段。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  CO_ACCOUNTS, acctNoTaken, coAcctDeleteBlock, coAcctNorm, coAcctRemove, coAcctSave, coAcctStats,
  diffLogs,
  type CoAcct, type CoAcctDraft, type CoAcctRef,
} from '@/data/coaccts'

const draft = (over: Partial<CoAcctDraft> = {}): CoAcctDraft => ({
  payer: '镇江嘉创', bank: '工商银行', acctNo: '6222 0000 1111 2222', kind: '普通账户', ...over,
})
const acct = (over: Partial<CoAcct> = {}): CoAcct => ({
  id: 'X1', payer: '镇江嘉创', bank: '工商银行', acctNo: '1101 2340 0900 2231', kind: '普通账户', logs: [], ...over,
})

describe('coAcct 种子与 KPI (F97)', () => {
  it('9 户 · 7 普通 2 还款, 三个主体合计', () => {
    expect(CO_ACCOUNTS.map((a) => a.id)).toEqual(['CA1', 'CA2', 'CA3', 'CA4', 'CA5', 'CA6', 'CA7', 'CA8', 'CA9'])
    expect(coAcctStats()).toEqual({ total: 9, normal: 7, repay: 2 })
  })
  it('账号原样带空格存 (归一化只在比对时做), 还款账户两枚 = 工行/江苏行', () => {
    expect(CO_ACCOUNTS.find((a) => a.id === 'CA1')!.acctNo).toBe('1101 2340 0900 2231')
    expect(CO_ACCOUNTS.filter((a) => a.kind === '还款账户').map((a) => `${a.payer}·${a.bank}`)).toEqual(['镇江嘉创·工商银行', '镇江嘉创·江苏银行'])
    expect(CO_ACCOUNTS.every((a) => a.logs.length === 0)).toBe(true) // 种子无变更留痕 → 「最近变更」列全显 —
  })
})

describe('coAcctNorm + acctNoTaken (SRC: 带空格和带横线的同一个账号不能被当成两个)', () => {
  it('去空格与横线', () => {
    expect(coAcctNorm('1101-2340-0900-2231')).toBe('1101234009002231')
    expect(coAcctNorm('1101 2340 0900 2231')).toBe(coAcctNorm('1101234009002231'))
    expect(coAcctNorm('')).toBe('')
  })
  it('空格/横线形态互认重复; 不同账号不重复; 编辑时排除自身', () => {
    const list = [acct()]
    expect(acctNoTaken(list, '1101-2340-0900-2231')).toBe(true)
    expect(acctNoTaken(list, '110123400900 2231')).toBe(true)
    expect(acctNoTaken(list, '1101 2340 0900 2232')).toBe(false)
    expect(acctNoTaken(list, '1101 2340 0900 2231', 'X1')).toBe(false)
  })
})

describe('coAcctDeleteBlock (引用判定按本仓口径降级为 主体 · 银行)', () => {
  const refs: CoAcctRef[] = [{ payer: '镇江嘉创', bank: '工商银行' }]
  it('被流水引用 → 给出原因而不是布尔, 原因里带上判据', () => {
    const block = coAcctDeleteBlock([acct()], 'X1', refs)
    expect(block).toContain('不能删除')
    expect(block).toContain('镇江嘉创 · 工商银行')
  })
  it('同主体不同银行不算引用; 无引用放行', () => {
    expect(coAcctDeleteBlock([acct({ bank: '建设银行' })], 'X1', refs)).toBe('')
    expect(coAcctDeleteBlock([acct()], 'X1', [])).toBe('')
  })
  it('账户不存在单独成一条', () => {
    expect(coAcctDeleteBlock([], 'X1', refs)).toBe('账户不存在')
  })
})

describe('diffLogs: 只记真正变了的字段', () => {
  const FIELDS: [string, keyof CoAcctDraft][] = [['公司主体', 'payer'], ['开户银行', 'bank'], ['银行账号', 'acctNo'], ['账户类型', 'kind']]
  it('改两格留两条, 未改的不留', () => {
    const logs = diffLogs(acct(), draft({ payer: '毕节嘉创', bank: '工商银行', acctNo: '1101 2340 0900 2231', kind: '还款账户' }), FIELDS, '2026-09-29 10:00:00', 'admin')
    expect(logs.map((l) => l.field)).toEqual(['公司主体', '账户类型'])
    expect(logs[0]).toEqual({ at: '2026-09-29 10:00:00', who: 'admin', field: '公司主体', from: '镇江嘉创', to: '毕节嘉创' })
  })
  it('四格全没改 → 零留痕', () => {
    const a = acct()
    expect(diffLogs(a, { payer: a.payer, bank: a.bank, acctNo: a.acctNo, kind: a.kind }, FIELDS, 't', 'w')).toEqual([])
  })
})

describe('coAcctSave: 校验三条 + 唯一卡业务层, 页面只转述', () => {
  let added: string | null = null
  beforeEach(async () => {
    if (added) {
      await coAcctRemove(added)
      added = null
    }
  })

  it('必填三条文案逐字照 SRC', async () => {
    expect(await coAcctSave(draft({ payer: '' }), null, 'admin')).toBe('公司主体不能为空')
    expect(await coAcctSave(draft({ bank: '' }), null, 'admin')).toBe('开户银行不能为空')
    expect(await coAcctSave(draft({ acctNo: '   ' }), null, 'admin')).toBe('银行账号不能为空')
  })
  it('与种子账号撞号 (换一种空格写法) 直接挡下', async () => {
    expect(await coAcctSave(draft({ acctNo: '1101-2340-0900-2231' }), null, 'admin')).toBe('该银行账号已存在')
  })
  it('新建落一行 + 「新建」留痕; 编辑只把变了的字段前置进 logs', async () => {
    const before = CO_ACCOUNTS.length
    expect(await coAcctSave(draft(), null, '周敏')).toBe('')
    const row = CO_ACCOUNTS[before]!
    added = row.id
    expect(CO_ACCOUNTS.length).toBe(before + 1)
    expect(row.logs[0]!.field).toBe('新建')
    expect(row.logs[0]!.to).toBe('镇江嘉创 · 工商银行 · 6222 0000 1111 2222')
    expect(row.logs[0]!.who).toBe('周敏')

    expect(await coAcctSave(draft({ kind: '还款账户' }), row, '李川')).toBe('')
    expect(row.kind).toBe('还款账户')
    expect(row.logs[0]!.field).toBe('账户类型') // 新留痕排在最前
    expect(row.logs[0]!.to).toBe('还款账户')
    expect(row.logs.length).toBe(2)

    // 编辑态撞别人的号要挡, 撞自己放行
    expect(await coAcctSave(draft({ acctNo: '1101 2340 0900 2231' }), row, '李川')).toBe('该银行账号已存在')
    expect(await coAcctSave(draft({ acctNo: '6222-0000-1111-2222' }), row, '李川')).toBe('')
  })
  it('coAcctRemove 删掉这一行', async () => {
    const before = CO_ACCOUNTS.length
    expect(await coAcctSave(draft(), null, 'admin')).toBe('')
    const id = CO_ACCOUNTS[before]!.id
    await coAcctRemove(id)
    expect(CO_ACCOUNTS.length).toBe(before)
    expect(CO_ACCOUNTS.some((a) => a.id === id)).toBe(false)
  })
})
