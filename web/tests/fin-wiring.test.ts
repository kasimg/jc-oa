// 财务计算域双轨接线单测 (契约 docs/api-contracts/fin.md §2/§3)
// ① mock 轨 ('mock' 显式): FIN_API_ON 关, costLedger() = 派生段(结算 2/报销 1/工资 9)+补认种子 47,
//    banks 四数组种子 7 户/15 条/7 规则/0 批次, 派生函数 costTotal/flowStats 自动跟随;
//    写动作本地 mutate 零网络, 失败文案与后端错误码同源;
// ② API 轨: vi.stubEnv 换轨 + 假 fetch, 验九键纯端点换水 (B7b: fin 域九键全部 GET /api/<键>
//    → banks 四数组 + costs→SUPP_COST_ENTRIES 承载全量台账 + expTree/expMap/costHook 三键
//    + coAccounts, bootstrap 轨退出)、写端点转 POST + 返回行原地回灌
//    (E4 五枚 + L06 手工录入/退款剔除/无单据核销三枚, 见下方 'fin 写动作 API 轨 (L06)'),
//    业务失败折 env.message 且数组不动、读失败留空可重试
//    (本文件的假 fetch 只给四数组与 costs，走的是「键缺省不清空」那条路 ——
//     exp 三键/coAccounts 换水与六条写链钉在 tests/exptree-wiring.test.ts)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  SUPP_COST_ENTRIES,
  FIN_API_ON,
  costLedger,
  costTotal,
} from '@/data/costledger'
import { BANK_ACCOUNTS, BANK_FLOWS, IMPORT_BATCHES, PARSE_RULES, flowStats } from '@/data/banks'

describe('fin 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 四数组保持 mock 种子 (补认 47 / 账户 7 / 流水 15 / 规则 7 / 批次 0)", () => {
    expect(FIN_API_ON).toBe(false)
    expect(SUPP_COST_ENTRIES).toHaveLength(47)
    expect(BANK_ACCOUNTS).toHaveLength(7)
    expect(BANK_FLOWS).toHaveLength(15)
    expect(PARSE_RULES).toHaveLength(7)
    expect(IMPORT_BATCHES).toHaveLength(0)
    expect(fetchSpy).not.toHaveBeenCalled() // 开关关: 模块自挂预取零网络
  })

  it('costLedger() = 派生段(结算 2/报销 1/工资 0) + 补认种子 47, 派生值钉死', () => {
    const ledger = costLedger()
    expect(ledger).toHaveLength(50)
    const by = (s: string): ReturnType<typeof costLedger> => ledger.filter((e) => e.source === s)
    expect(by('结算')).toHaveLength(2)
    expect(by('报销')).toHaveLength(1)
    expect(by('工资')).toHaveLength(0) // PAYROLL_PAYMENTS 恒空: 无后端工资表, 演示档 2026-10-21 清理
    expect(by('补认')).toHaveLength(47)
    // 派生段逐键: 结算照 SETTLE_BILLS 已付 (2026-07 E2-4 / 2026-08 E2-4)
    expect(ledger).toContainEqual({ month: '2026-07', code: 'E2-4', amount: 165000, source: '结算' })
    expect(ledger).toContainEqual({ month: '2026-09', code: 'E2-2', amount: 460, source: '报销' })
  })

  it('成本/银行派生函数跟随数组自动正确 (costTotal 2026.1 / flowStats 合计)', () => {
    // 2026-01: 补认 E3-1 32000 + E3-2-1 9800 + E3-2-2 650 + E4-1 1180 + E9 88000（工资段随 PAYROLL_PAYMENTS 恒空）
    expect(costTotal('月', '2026.1')).toBe(131630)
    // 流水 15 条全支出, 合计与 banks.ts 头注口径一致
    expect(flowStats().expenseTotal).toBe(2723020)
    expect(flowStats().accountsConfigured).toBe(7)
  })
})

describe('fin 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  /** 端点壳 (B1a 端点壳约定 {rows, hiddenColumns}); B7b 起 fin 域九键全走读端点 */
  const shell = <T,>(rows: T[]): { ok: boolean, json: () => Promise<{ code: string, message: string, data: { rows: T[], hiddenColumns: Record<string, string[]> } }> } =>
    ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows, hiddenColumns: {} } }) })

  function fakeFetch(
    calls: Array<{ url: string }>,
    tables: unknown,
    fail = false,
    endpointRows: Record<string, unknown[]> = {},
  ): ReturnType<typeof vi.fn> {
    return vi.fn(async (url: string) => {
      calls.push({ url })
      if (fail) return { ok: false, status: 500, json: async () => ({}) }
      for (const [key, rows] of Object.entries(endpointRows)) {
        if (url.endsWith(`/api/${key}`)) return shell(rows)
      }
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { tables } }) }
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(
    calls: Array<{ url: string }>,
    tables: unknown,
    fail = false,
    endpointRows: Record<string, unknown[]> = {},
  ): Promise<{ mod: typeof import('@/data/costledger'), banks: typeof import('@/data/banks') }> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'fin')
    vi.stubGlobal('fetch', fakeFetch(calls, tables, fail, endpointRows))
    const mod = await import('@/data/costledger')
    const banks = await import('@/data/banks')
    await mod.ensureFinBoot() // 模块自挂的同一 promise 去重
    return { mod, banks }
  }

  it('九键纯端点换水 (B7b): fin 域退出 bootstrap, 九读端点各 GET 一次整组替换', async () => {
    const calls: Array<{ url: string }> = []
    const tables = {}
    const endpointRows = {
      bankAccounts: [{ id: 'BA-01', name: '测户', entity: '镇江嘉创', bank: '工商银行', rule: '', monthIn: 0, monthOut: 0, balance: 1 }],
      bankFlows: [{ id: 'BF-001', date: '2026-05-06', dir: '支出', summary: 's', detailNode: 'E1-1', source: '', state: '待核销', amount: 9, payer: 'p', account: '测户', proj: 'D101', projName: '端点项目', writeOffTo: '' }],
      bankRules: [{ id: 'PR-01', name: '测-工商银行', format: 'csv', account: '测户', headerRows: 4, enabled: true }],
      bankBatches: [{ id: 'IB-2609-001', account: '测户', file: 'g.csv', rows: 47, state: '待确认', at: '2026-09-23' }],
      costs: [
        { month: '2026-05', code: 'E1-1', amount: 111, source: '工资' },
        { month: '2026-05', code: 'E3-1', amount: 222, source: '补认' },
      ],
    }
    const { mod, banks } = await importApiTrack(calls, tables, false, endpointRows)
    expect(mod.FIN_API_ON).toBe(true)
    // 九读端点各 GET 一次, 不再有 bootstrap (B7b 起 fin 域退出聚合轨), fin 域仍只发这一次读
    expect(calls.map((c) => c.url)).toEqual([
      '/api/bankAccounts', '/api/bankFlows', '/api/bankRules', '/api/bankBatches', '/api/costs',
      '/api/expTree', '/api/expMap', '/api/costHook', '/api/coAccounts',
    ])
    // costs 端点即全量台账: SUPP 被整组替换, costLedger() 不再拼 mock 派生段
    expect(mod.SUPP_COST_ENTRIES).toHaveLength(2)
    expect(mod.costLedger()).toHaveLength(2)
    expect(mod.costTotal('月', '2026.5')).toBe(333) // 派生函数跟随换水自动正确
    // banks 四数组整组替换 (E4 起规则/批次随读键换水)
    expect(banks.BANK_ACCOUNTS).toHaveLength(1)
    expect(banks.BANK_ACCOUNTS[0]?.name).toBe('测户')
    expect(banks.BANK_FLOWS).toHaveLength(1)
    expect(banks.BANK_FLOWS[0]?.projName).toBe('端点项目') // Q-C 行内显示键随行
    expect(banks.PARSE_RULES).toHaveLength(1)
    expect(banks.PARSE_RULES[0]?.name).toBe('测-工商银行')
    expect(banks.IMPORT_BATCHES).toHaveLength(1)
    expect(banks.IMPORT_BATCHES[0]?.rows).toBe(47)
  })

  it('读失败挂域级错误+数组保持空 (L23 不回落种子), boot 复位可重试且落位清错误', async () => {
    const calls: Array<{ url: string }> = []
    const tables = {}
    const { mod, banks } = await importApiTrack(calls, tables, true)
    const { BOOT_ERRORS } = await import('@/data/helpers')
    expect(mod.SUPP_COST_ENTRIES).toHaveLength(0) // 真轨初始空, 失败不回落种子
    expect(banks.BANK_ACCOUNTS).toHaveLength(0)
    expect(banks.BANK_FLOWS).toHaveLength(0)
    expect(mod.costLedger()).toHaveLength(3) // 换水未落位: 本地派生段只剩结算2/报销1 (工资支恒空, 无后端表)
    expect(BOOT_ERRORS['fin']).toContain('请求失败') // 域级错误挂出 (DataLoadBanner 消费)
    // 失败可重试: boot 复位后 ensureFinBoot 再触发真实请求 (而非返回缓存的失败 promise)
    await mod.ensureFinBoot()
    expect(calls.length).toBeGreaterThanOrEqual(2) // 首轮首端点失败即停 (+1), 重试再发真实请求 (+1)
    // 重试成功路径: 同一 fixtures 只带 costs 与 bankAccounts 再走一次 → 落位, 缺省键保持现值(空)
    vi.stubGlobal('fetch', fakeFetch(calls, tables, false, {
      bankAccounts: [{ id: 'BA-01', name: '测户', entity: '镇江嘉创', bank: '工商银行', rule: '', monthIn: 0, monthOut: 0, balance: 1 }],
      costs: [{ month: '2026-05', code: 'E9', amount: 1, source: '补认' }],
    }))
    await mod.ensureFinBoot()
    expect(mod.SUPP_COST_ENTRIES).toHaveLength(1)
    expect(mod.costLedger()).toHaveLength(1) // 换水成功后不再本地派生 (契约 §1)
    expect(banks.BANK_ACCOUNTS).toHaveLength(1)
    expect(banks.BANK_FLOWS).toHaveLength(0) // bankFlows 端点缺省 → 保持现值(空)
    expect(BOOT_ERRORS['fin']).toBeUndefined() // 落位清错误 (警示条消失)
  })
})

// ════════════════════════ E4 写动作双轨 ════════════════════════

/** 假 fetch: 银行四端点给最小 fixture (L23 起真轨数组初始空, 种子不再是写动作断言基线), POST 回一个 envelope */
function writeFetch(calls: Array<{ url: string, body: string }>, code: string, message: string, data: unknown): ReturnType<typeof vi.fn> {
  const endpointRows: Record<string, unknown[]> = {
    bankAccounts: [
      { id: 'BA-01', name: '测户', entity: '镇江嘉创', bank: '工商银行', rule: '', monthIn: 0, monthOut: 0, balance: 1 },
      { id: 'BA-02', name: '嘉创工商银行', entity: '镇江嘉创', bank: '工商银行', rule: '', monthIn: 0, monthOut: 0, balance: 2 },
    ],
    bankFlows: [
      { id: 'BF-009', date: '2026-07-12', dir: '支出', summary: '成都云标7月标注款', detailNode: 'E2-1', source: '', state: '待核销', amount: 231000, payer: 'p', account: '测户', proj: '', writeOffTo: '' },
      { id: 'BF-002', date: '2026-05-15', dir: '支出', summary: 'Q2 办公室房租', detailNode: 'E3-1', source: '自动匹配', state: '待核销', amount: 96000, payer: '镇江保利物业', account: '嘉创建设银行', proj: '', writeOffTo: '' },
      { id: 'BF-012', date: '2026-07-20', dir: '支出', summary: '6月增值税申报', detailNode: 'E5-1', source: '附录4 关键词归类', state: '待核销', amount: 78400, payer: '国家税务总局镇江市税务局', account: '嘉创招商银行', proj: '', writeOffTo: '' },
      { id: 'BF-011', date: '2026-07-01', dir: '支出', summary: '测-服务费', detailNode: '', source: '', state: '待核销', amount: 320, payer: '工商银行', account: '嘉创工商银行', proj: '', writeOffTo: '' },
    ],
    bankRules: [
      { id: 'PR-01', name: '毕节-农商银行', format: 'csv', account: '毕节农商银行', headerRows: 3, enabled: true },
      { id: 'PR-02', name: '镇江-工商银行', format: 'csv', account: '嘉创工商银行', headerRows: 4, enabled: true },
      { id: 'PR-03', name: '镇江-工商银行', format: 'csv', account: '嘉创工商银行', headerRows: 4, enabled: true },
    ],
    bankBatches: [],
    // B7b 起 fin 域九键纯端点: 余下五键给空壳放行 (写动作用例不消费这些数组)
    costs: [],
    expTree: [],
    expMap: [],
  }
  return vi.fn(async (url: string, init?: RequestInit) => {
    for (const [key, rows] of Object.entries(endpointRows)) {
      if (url.endsWith(`/api/${key}`)) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows, hiddenColumns: {} } }) }
      }
    }
    // costHook rows 是复合键对象 (非数组), coAccounts 空组 —— 同走端点壳
    if (url.endsWith('/api/costHook')) {
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows: { settle: '', salary: '', logs: [] }, hiddenColumns: {} } }) }
    }
    if (url.endsWith('/api/coAccounts')) {
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows: [], hiddenColumns: {} } }) }
    }
    calls.push({ url, body: String(init?.body ?? '') })
    return { ok: true, json: async () => ({ code, message, data }) }
  })
}

/** 换轨到 API 轨并跑一次写动作: 与 importApiTrack 同理由 (先 stubEnv 再动态 import 才吃到开关) */
async function importWriteTrack(code = 'OK', message = 'ok', data: unknown = null): Promise<{ banks: typeof import('@/data/banks'), calls: Array<{ url: string, body: string }> }> {
  vi.resetModules()
  vi.stubEnv('VITE_API_DOMAINS', 'fin')
  const calls: Array<{ url: string, body: string }> = []
  vi.stubGlobal('fetch', writeFetch(calls, code, message, data))
  const mod = await import('@/data/costledger')
  const banks = await import('@/data/banks')
  await mod.ensureFinBoot()
  return { banks, calls }
}

describe('fin 写动作 API 轨 (E4)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('saveRule 编辑: POST /api/bank/rule-save + 后端返回行原地覆盖那一行 (id 命中不追加)', async () => {
    const row = { id: 'PR-01', name: '毕节-农商银行改', format: 'csv' as const, account: '毕节农商银行', headerRows: 3, enabled: false }
    const { banks, calls } = await importWriteTrack('OK', 'ok', row)
    await expect(banks.saveRule({ ...row })).resolves.toBeUndefined()
    expect(calls[0]?.url).toBe('/api/bank/rule-save')
    expect(calls[0]?.body).toContain('"account":"毕节农商银行"')
    expect(banks.PARSE_RULES).toHaveLength(3) // fixture 3 条, 编辑覆盖不追加
    expect(banks.PARSE_RULES[0]).toEqual(row)
  })

  it('saveRule 新增: 后端分配的 PR- 编号回灌到末尾 (id ASC 与读侧同序)', async () => {
    const row = { id: 'PR-08', name: '测-中国银行', format: 'xls' as const, account: '马鞍山中行', headerRows: 1, enabled: true }
    const { banks } = await importWriteTrack('OK', 'ok', row)
    await expect(banks.saveRule({ ...row, id: undefined })).resolves.toBeUndefined()
    expect(banks.PARSE_RULES).toHaveLength(4) // fixture 3 条 + 新增回灌末尾
    expect(banks.PARSE_RULES[3]).toEqual(row)
  })

  it('业务失败折后端文案且数组不动 (FIN-0002 适用账户不存在)', async () => {
    const { banks, calls } = await importWriteTrack('FIN-0002', '适用账户不存在 —— 账户简称要与「银行账户」里的一字不差')
    await expect(banks.saveRule({ id: 'PR-01', name: 'x', format: 'csv', account: '野账户', headerRows: 0, enabled: true }))
      .rejects.toThrow('适用账户不存在 —— 账户简称要与「银行账户」里的一字不差')
    expect(calls).toHaveLength(1)
    expect(banks.PARSE_RULES[0]?.name).toBe('毕节-农商银行') // 换水 fixture 行未被污染
  })

  it('toggleRule 单列语义: 后端回读行覆盖那一行, 其余字段照旧', async () => {
    const row = { id: 'PR-03', name: '镇江-工商银行', format: 'csv', account: '嘉创工商银行', headerRows: 4, enabled: false }
    const { banks, calls } = await importWriteTrack('OK', 'ok', row)
    await expect(banks.toggleRule('PR-03')).resolves.toBeUndefined()
    expect(calls[0]?.url).toBe('/api/bank/rule-toggle')
    expect(banks.PARSE_RULES[2]).toEqual(row)
  })

  it('addBatch 新批次在前 + settleBatch 用后端行换状态 (落表不可重复确认)', async () => {
    const added = { id: 'IB-2609-001', account: '嘉创工商银行', file: 'icbc.csv', rows: 47, state: '待确认', at: '2026-09-23' }
    const { banks, calls } = await importWriteTrack('OK', 'ok', added)
    await expect(banks.addBatch('嘉创工商银行', 'icbc.csv', 47)).resolves.toBeUndefined()
    expect(calls[0]?.url).toBe('/api/bank/batch-add')
    expect(banks.IMPORT_BATCHES[0]?.id).toBe('IB-2609-001')
    expect(banks.IMPORT_BATCHES[0]?.state).toBe('待确认')
    // 落表: 换一次假 fetch 让端点回已落表行, 同一行被覆盖而不是追加
    vi.stubGlobal('fetch', writeFetch(calls, 'OK', 'ok', { ...added, state: '已落表' }))
    await expect(banks.settleBatch('IB-2609-001', '已落表')).resolves.toBeUndefined()
    expect(calls[1]?.url).toBe('/api/bank/batch-settle')
    expect(banks.IMPORT_BATCHES).toHaveLength(1)
    expect(banks.IMPORT_BATCHES[0]?.state).toBe('已落表')
  })

  it('confirmWriteOff 只覆盖现算三键 (state/writeOffTo/proj), 摘要金额分类原样', async () => {
    const { banks, calls } = await importWriteTrack('OK', 'ok', {
      id: 'BF-009', date: '2026-07-12', dir: '支出', summary: '成都云标7月标注款', detailNode: 'E2-1',
      source: '附录4 关键词归类', state: '已核销', amount: 231000, payer: '成都云标数据服务有限公司',
      account: '嘉创工商银行', proj: 'D101', writeOffTo: 'SB-2607-S001',
    })
    const flow = banks.BANK_FLOWS.find((f) => f.id === 'BF-009')
    expect(flow?.state).toBe('待核销')
    await expect(banks.confirmWriteOff('BF-009', {
      kind: '结算付款', docId: 'SB-2607-S001', target: '成都云标', proj: 'D101', amount: 231000, basis: '对方户名匹配供应商「成都云标」',
    })).resolves.toBeUndefined()
    expect(calls[0]?.url).toBe('/api/bank/writeoff')
    expect(calls[0]?.body).toContain('"amount":"231000"')
    expect(flow).toMatchObject({ state: '已核销', writeOffTo: 'SB-2607-S001', proj: 'D101', summary: '成都云标7月标注款', amount: 231000 })
  })

  it('已核销流水二次核销本地即拦 (两轨同文案), 不再发请求', async () => {
    const { banks, calls } = await importWriteTrack('OK', 'ok', { id: 'BF-009', state: '已核销', writeOffTo: 'SB-1', proj: '' })
    const c = { kind: '结算付款' as const, docId: 'SB-2', target: 't', proj: '', amount: 1, basis: 'b' }
    await banks.confirmWriteOff('BF-009', c)
    await expect(banks.confirmWriteOff('BF-009', c))
      .rejects.toThrow('该流水已核销 —— 一笔支出流水最多核销一张单据')
    expect(calls.filter((x) => x.url === '/api/bank/writeoff')).toHaveLength(1)
  })
})

describe('fin 写动作 mock 轨 (回归轨零网络 + 文案与后端同源)', () => {
  const fetchSpy = vi.fn()

  /** mock 轨同样要「先 stubEnv 再动态 import」: 模块作用域的 BANK_API_ON 在 import 时定档 */
  async function importMockTrack(): Promise<typeof import('@/data/banks')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'mock')
    const banks = await import('@/data/banks')
    return banks
  }

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('规则增改 + 批次导入确认本地 mutate, 全程零请求', async () => {
    const banks = await importMockTrack()
    await expect(banks.saveRule({ id: undefined, name: '测-新规', format: 'csv', account: '嘉创工商银行', headerRows: 2, enabled: true })).resolves.toBeUndefined()
    expect(banks.PARSE_RULES).toHaveLength(8)
    expect(banks.PARSE_RULES[7]?.name).toBe('测-新规')
    await expect(banks.toggleRule('PR-03')).resolves.toBeUndefined()
    expect(banks.PARSE_RULES[2]?.enabled).toBe(false)
    await expect(banks.addBatch('嘉创工商银行', 'icbc.csv', 3)).resolves.toBeUndefined()
    expect(banks.IMPORT_BATCHES[0]).toMatchObject({ account: '嘉创工商银行', file: 'icbc.csv', rows: 3, state: '待确认' })
    await expect(banks.settleBatch(banks.IMPORT_BATCHES[0]?.id ?? '', '已落表')).resolves.toBeUndefined()
    expect(banks.IMPORT_BATCHES[0]?.state).toBe('已落表')
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('失败文案与 FinErrorCode 同源: 账户不存在 / 账户无启用规则 / 批次重复确认 / 流水已核销', async () => {
    const banks = await importMockTrack()
    await expect(banks.saveRule({ id: '', name: 'x', format: 'csv', account: '野账户', headerRows: 0, enabled: true }))
      .rejects.toThrow('适用账户不存在 —— 账户简称要与「银行账户」里的一字不差')
    await expect(banks.toggleRule('PR-01')).resolves.toBeUndefined() // 停用毕节那条规则后再导入 → 无启用规则
    await expect(banks.addBatch('毕节农商银行', 'bj.xlsx', 1))
      .rejects.toThrow('该账户还没有解析规则 —— 请先在「解析规则」页签为它配一条')
    await banks.addBatch('嘉创工商银行', 'icbc.csv', 1)
    const id = banks.IMPORT_BATCHES[0]?.id ?? ''
    await expect(banks.settleBatch(id, '已剔除')).resolves.toBeUndefined()
    await expect(banks.settleBatch(id, '已落表'))
      .rejects.toThrow('该批次已处理 —— 落表或剔除之后不可重复确认')
    const c = { kind: '报销付款' as const, docId: 'RS-1', target: 't', proj: 'D101', amount: 96000, basis: 'b' }
    await expect(banks.confirmWriteOff('BF-010', c)).resolves.toBeUndefined()
    expect(banks.BANK_FLOWS.find((f) => f.id === 'BF-010'))
      .toMatchObject({ state: '已核销', writeOffTo: 'RS-1', proj: 'D101' })
    await expect(banks.confirmWriteOff('BF-010', c))
      .rejects.toThrow('该流水已核销 —— 一笔支出流水最多核销一张单据')
    await expect(banks.confirmWriteOff('BF-999', c))
      .rejects.toThrow('流水不存在或已删除')
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

// ════════════════ F34 原站同步: 手工录入 / 退款剔除 (纯本地 mutate, 端点属 S 线) ════════════════
describe('fin 手工录入 + 退款剔除 mock 轨 (F34)', () => {
  const fetchSpy = vi.fn()

  async function importMockTrack(): Promise<typeof import('@/data/banks')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'mock')
    return import('@/data/banks')
  }

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('manualAddFlow 校验 + 新流水在前且分类留空落待核销 (进未归类池)', async () => {
    const banks = await importMockTrack()
    // 必填缺项 / 金额非正 / 账户不存在 三拦
    await expect(banks.manualAddFlow({ date: '', dir: '支出', amount: 123.45, payer: '张三', account: '嘉创工商银行', summary: '补录' }))
      .rejects.toThrow('交易日期、对方户名、摘要与对公账户为必填')
    await expect(banks.manualAddFlow({ date: '2026-09-24', dir: '支出', amount: 0, payer: '张三', account: '嘉创工商银行', summary: '补录' }))
      .rejects.toThrow('金额必须大于 0 —— 0 元行由解析流程自动剔除，不走手工录入')
    await expect(banks.manualAddFlow({ date: '2026-09-24', dir: '支出', amount: 123.45, payer: '张三', account: '野账户', summary: '补录' }))
      .rejects.toThrow('适用账户不存在 —— 账户简称要与「银行账户」里的一字不差')
    // 成功: 落库到流水明细首位, 细目节点/来源留空 → 待分流 +1
    const before = banks.flowStats().unsortedCount
    await expect(banks.manualAddFlow({ date: '2026-09-24', dir: '支出', amount: 123.45, payer: '张三', account: '嘉创工商银行', summary: '自测手录流水' })).resolves.toBeUndefined()
    expect(banks.BANK_FLOWS[0]).toMatchObject({ dir: '支出', amount: 123.45, payer: '张三', state: '待核销', detailNode: '', source: '' })
    expect(banks.flowStats().unsortedCount).toBe(before + 1)
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('refundCandidates 命中 Q2/Q3 房租一对 (同户名+同金额+不同月), excludeRefund 剔除较早那笔并退出支出统计', async () => {
    const banks = await importMockTrack()
    const cands = banks.refundCandidates()
    expect(cands).toHaveLength(1)
    expect(cands[0]).toMatchObject({ flowId: 'BF-002', olderSummary: 'Q2 办公室房租', newerSummary: 'Q3 办公室房租', amount: 96000, payer: '镇江保利物业' })
    const totalBefore = banks.flowStats().expenseTotal
    await expect(banks.excludeRefund('BF-002')).resolves.toBeUndefined()
    expect(banks.BANK_FLOWS.find((f) => f.id === 'BF-002')?.state).toBe('已剔除')
    // 剔除后: 该笔不计支出, 且配对断裂不再出候选; 二次剔除本地即拦
    expect(banks.flowStats().expenseTotal).toBe(totalBefore - 96000)
    expect(banks.refundCandidates()).toHaveLength(0)
    await expect(banks.excludeRefund('BF-002')).rejects.toThrow('这笔流水已经处理过了 —— 只有待核销的支出流水能被剔除')
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

// ════════════════════════ L06: 手工录入 / 退款剔除 / 无单据核销 转真后端 ════════════════════════
describe('fin 写动作 API 轨 (L06)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('manualAddFlow: POST /api/bank/flow-add 六键, 服务端行插到最前 (读侧 trade_date DESC 新在前)', async () => {
    const row = {
      id: 'BF-9001', date: '2026-09-24', dir: '支出', summary: '自测手录流水', detailNode: '', source: '',
      state: '待核销', amount: 123.45, payer: '张三', account: '嘉创工商银行', proj: '', projName: '', writeOffTo: '', matchNote: '',
    }
    const { banks, calls } = await importWriteTrack('OK', 'ok', row)
    const before = banks.flowStats().unsortedCount
    await expect(banks.manualAddFlow({ date: '2026-09-24', dir: '支出', amount: 123.45, payer: '张三', account: '嘉创工商银行', summary: '自测手录流水' }))
      .resolves.toBeUndefined()
    expect(calls[0]?.url).toBe('/api/bank/flow-add')
    expect(calls[0]?.body).toContain('"account":"嘉创工商银行"')
    expect(calls[0]?.body).toContain('"amount":123.45')
    expect(banks.BANK_FLOWS).toHaveLength(5) // fixture 4 条 + 服务端行插到最前
    expect(banks.BANK_FLOWS[0]).toEqual(row) // 分类留空 → 未归类池 +1, 全部现算键吃服务端回读
    expect(banks.flowStats().unsortedCount).toBe(before + 1)
  })

  it('manualAddFlow 表单级两拦先行: 缺必填 / 金额非正 不发请求, 文案与服务端同句', async () => {
    const { banks, calls } = await importWriteTrack('OK', 'ok', {})
    await expect(banks.manualAddFlow({ date: '', dir: '支出', amount: 1, payer: 'x', account: '嘉创工商银行', summary: 'y' }))
      .rejects.toThrow('交易日期、对方户名、摘要与对公账户为必填')
    await expect(banks.manualAddFlow({ date: '2026-09-24', dir: '支出', amount: 0, payer: 'x', account: '嘉创工商银行', summary: 'y' }))
      .rejects.toThrow('金额必须大于 0 —— 0 元行由解析流程自动剔除，不走手工录入')
    expect(calls).toHaveLength(0)
  })

  it('excludeRefund: POST /api/bank/flow-exclude 入参只 flowId, 返回行现算「已剔除」并退出支出合计与候选', async () => {
    const row = {
      id: 'BF-002', date: '2026-05-15', dir: '支出', summary: 'Q2 办公室房租', detailNode: 'E3-1', source: '自动匹配',
      state: '已剔除', amount: 96000, payer: '镇江保利物业', account: '嘉创建设银行', proj: '', projName: '', writeOffTo: '',
    }
    const { banks, calls } = await importWriteTrack('OK', 'ok', row)
    const totalBefore = banks.flowStats().expenseTotal
    await expect(banks.excludeRefund('BF-002')).resolves.toBeUndefined()
    expect(calls[0]?.url).toBe('/api/bank/flow-exclude')
    expect(calls[0]?.body).toBe('{"flowId":"BF-002"}')
    expect(banks.BANK_FLOWS.find((f) => f.id === 'BF-002')?.state).toBe('已剔除')
    expect(banks.flowStats().expenseTotal).toBe(totalBefore - 96000)
    expect(banks.refundCandidates()).toHaveLength(0) // 配对断裂, 候选自动退出 (BANK_FLOWS 原地覆写非换引用)
  })

  it('excludeRefund 业务失败折服务端原句且数组不动 (FIN-0009 服务端说了算)', async () => {
    const { banks, calls } = await importWriteTrack('FIN-0009', '这笔流水已经处理过了 —— 只有待核销的支出流水能被剔除')
    await expect(banks.excludeRefund('BF-002'))
      .rejects.toThrow('这笔流水已经处理过了 —— 只有待核销的支出流水能被剔除')
    expect(calls).toHaveLength(1)
    expect(banks.BANK_FLOWS.find((f) => f.id === 'BF-002')?.state).toBe('待核销')
  })

  it('confirmWriteOffNoDoc: 复用 /bank/writeoff 且 kind=无单据 + docId 出空, 回灌含 matchNote 四键 (L13)', async () => {
    const { banks, calls } = await importWriteTrack('OK', 'ok', {
      id: 'BF-012', date: '2026-07-20', dir: '支出', summary: '6月增值税申报', detailNode: 'E5-1', source: '附录4 关键词归类',
      state: '已核销', amount: 78400, payer: '国家税务总局镇江市税务局', account: '嘉创招商银行', proj: '', writeOffTo: '',
      matchNote: '与供应商电话核对，月末批',
    })
    const f = banks.BANK_FLOWS.find((x) => x.id === 'BF-012')
    await expect(banks.confirmWriteOffNoDoc('BF-012', { proj: '', note: '与供应商电话核对，月末批' })).resolves.toBeUndefined()
    expect(calls[0]?.url).toBe('/api/bank/writeoff')
    expect(calls[0]?.body).toContain('"kind":"无单据"')
    expect(calls[0]?.body).toContain('"docId":""')
    expect(calls[0]?.body).toContain('"basis":"与供应商电话核对，月末批"')
    expect(f).toMatchObject({ state: '已核销', writeOffTo: '', proj: '' })
    // L13/批2·4: 表态备注随核销关系 note 列持久化, 读侧对 kind=3 出 matchNote → 返回行原地回灌
    expect(f?.matchNote).toBe('与供应商电话核对，月末批')
  })

  it('confirmWriteOffNoDoc 返回行不带 matchNote 键时回灌归空串 (无表态的历史行不残留)', async () => {
    const { banks } = await importWriteTrack('OK', 'ok', {
      id: 'BF-011', date: '2026-07-18', dir: '支出', summary: '跨行汇划手续费', detailNode: 'E4-1', source: '附录4 关键词归类',
      state: '已核销', amount: 320, payer: '工商银行', account: '嘉创工商银行', proj: '', writeOffTo: '',
    })
    await expect(banks.confirmWriteOffNoDoc('BF-011', { proj: '', note: '备注一下' })).resolves.toBeUndefined()
    expect(banks.BANK_FLOWS.find((x) => x.id === 'BF-011')?.matchNote).toBe('')
  })

  it('bankFlows 端点带「已剔除」行时整组换水照原样落数组 (服务端新态, 派生函数自动排除)', async () => {
    const flows = [
      { id: 'BF-001', date: '2026-05-06', dir: '支出', summary: 's', detailNode: '', source: '', state: '已剔除', amount: 500, payer: 'p', account: '测户', proj: '', writeOffTo: '' },
      { id: 'BF-002', date: '2026-05-07', dir: '支出', summary: 's2', detailNode: '', source: '', state: '待核销', amount: 700, payer: 'p', account: '测户', proj: '', writeOffTo: '' },
    ]
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'fin')
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      if (url.endsWith('/api/bankFlows')) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows: flows, hiddenColumns: {} } }) }
      }
      if (/\/api\/(bankAccounts|bankRules|bankBatches|costs|expTree|expMap|costHook|coAccounts)$/.test(url)) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows: [], hiddenColumns: {} } }) }
      }
      throw new Error(`unexpected url ${url}`)
    }))
    const mod = await import('@/data/costledger')
    const banks = await import('@/data/banks')
    await mod.ensureFinBoot()
    expect(banks.BANK_FLOWS.map((f) => f.state)).toEqual(['已剔除', '待核销'])
    expect(banks.flowStats().expenseTotal).toBe(700)
    expect(banks.flowStats().expenseCount).toBe(1)
  })
})

// ════════════════════════ L07: 公司账户 save/remove 转真后端 ════════════════════════
describe('fin 公司账户写动作 API 轨 (L07)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
  })

  it('coAcctSave 新增: POST /api/coacct/save id 出空 + 四字段, 「写后整键」整组换水 CO_ACCOUNTS', async () => {
    const key = [
      { id: 'CA1', payer: '镇江嘉创', bank: '工商银行', acctNo: '1101 2340 0900 2231', kind: '普通账户', logs: [] },
      { id: 'CA10', payer: '毕节嘉创', bank: '农商银行', acctNo: '8100 2201 0777 0001', kind: '还款账户',
        logs: [{ at: '2026-10-03 02:00:00', who: '周敏', field: '新建', from: '', to: '毕节嘉创 · 农商银行 · 8100 2201 0777 0001' }] },
    ]
    const { calls } = await importWriteTrack('OK', 'ok', key)
    const coaccts = await import('@/data/coaccts')
    expect(await coaccts.coAcctSave({ payer: '毕节嘉创', bank: '农商银行', acctNo: '8100 2201 0777 0001', kind: '还款账户' }, null, '周敏'))
      .toBe('')
    expect(calls[0]?.url).toBe('/api/coacct/save')
    expect(calls[0]?.body).toContain('"id":""')
    expect(calls[0]?.body).toContain('"acctNo":"8100 2201 0777 0001"')
    expect(coaccts.CO_ACCOUNTS).toHaveLength(2) // 整组覆写 = 服务端说了算, 不做本地追加
    expect(coaccts.CO_ACCOUNTS[1]).toEqual(key[1])
  })

  it('coAcctSave 编辑: id 带行号, 业务失败折服务端原句且数组不动 (COA-0004 服务端说了算)', async () => {
    const { banks } = await importWriteTrack('COA-0004', '该银行账号已存在')
    const coaccts = await import('@/data/coaccts')
    const before = coaccts.CO_ACCOUNTS.map((a) => a.id)
    const exist = coaccts.CO_ACCOUNTS[0]
    expect(await coaccts.coAcctSave({ payer: '镇江嘉创', bank: '工商银行', acctNo: '1101 2340 0900 2231', kind: '普通账户' }, exist, '周敏'))
      .toBe('该银行账号已存在')
    expect(coaccts.CO_ACCOUNTS.map((a) => a.id)).toEqual(before)
    // 表单级必填先行不发请求 (两轨同一句)
    expect(await coaccts.coAcctSave({ payer: '', bank: '工商银行', acctNo: 'x', kind: '普通账户' }, null, 'w'))
      .toBe('公司主体不能为空')
    expect(banks.BANK_FLOWS.length).toBeGreaterThan(0) // 环境照常, 断言的是 coaccts 不误伤他域
  })

  it('coAcctRemove: POST /api/coacct/remove 只带 id, 删除后整键回灌 (行消失)', async () => {
    const key = [
      { id: 'CA1', payer: '镇江嘉创', bank: '工商银行', acctNo: '1101 2340 0900 2231', kind: '普通账户', logs: [] },
    ]
    const { calls } = await importWriteTrack('OK', 'ok', key)
    const coaccts = await import('@/data/coaccts')
    expect(await coaccts.coAcctRemove('CA9')).toBe('')
    expect(calls[0]?.url).toBe('/api/coacct/remove')
    expect(calls[0]?.body).toBe('{"id":"CA9"}')
    expect(coaccts.CO_ACCOUNTS).toHaveLength(1)
    expect(coaccts.CO_ACCOUNTS.some((a) => a.id === 'CA9')).toBe(false)
  })

  it('coAccounts 读端点整组换水 (九键之一, B7b 起走端点壳; seed 9 户照原样落数组)', async () => {
    const rows = [
      { id: 'CA1', payer: '镇江嘉创', bank: '工商银行', acctNo: '1101 2340 0900 2231', kind: '普通账户', logs: [] },
      { id: 'CA8', payer: '镇江嘉创', bank: '工商银行', acctNo: '1101 2340 0988 0001', kind: '还款账户',
        logs: [{ at: '2026-10-03 01:59:00', who: '周敏', field: '账户类型', from: '普通账户', to: '还款账户' }] },
    ]
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'fin')
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      if (url.endsWith('/api/coAccounts')) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows, hiddenColumns: {} } }) }
      }
      if (/\/api\/(bankAccounts|bankFlows|bankRules|bankBatches|costs|expTree|expMap)$/.test(url)) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows: [], hiddenColumns: {} } }) }
      }
      if (url.endsWith('/api/costHook')) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows: { settle: '', salary: '', logs: [] }, hiddenColumns: {} } }) }
      }
      throw new Error(`unexpected url ${url}`)
    }))
    const mod = await import('@/data/costledger')
    const coaccts = await import('@/data/coaccts')
    await mod.ensureFinBoot()
    expect(coaccts.CO_ACCOUNTS).toHaveLength(2)
    expect(coaccts.coAcctStats()).toEqual({ total: 2, normal: 1, repay: 1 })
    expect(coaccts.CO_ACCOUNTS[1]?.logs).toHaveLength(1) // 留痕随行回灌, 「最近变更」列有源
  })
})

describe('fin 流水第一层分类派生 (F35)', () => {
  it('EXP_TOP_NODES 恰为六个第一层节点; flowL1 = 细目节点编码一级前缀, 收入与未定档不归类', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'mock')
    const banks = await import('@/data/banks')
    const { EXP_TOP_NODES } = await import('@/data/exptree') // 单源 exptree (banks 不再转手导出, 域边界从严刀 2026-11-07)
    expect(EXP_TOP_NODES.value.map((n) => n.code)).toEqual(['E1', 'E2', 'E3', 'E4', 'E5', 'E9'])
    const elec = banks.BANK_FLOWS.find((f) => f.detailNode === 'E3-2-1')
    expect(elec && banks.flowL1(elec)).toBe('E3')
    expect(elec && banks.flowL1({ ...elec, dir: '收入' })).toBe('')
    expect(elec && banks.flowL1({ ...elec, detailNode: '' })).toBe('')
  })
})
