// 客户合同域双轨接线单测 (E3, 契约 docs/api-contracts/customer.md §2/§5-B; F129 校验/文案/cond 随源码收口)
// 派生规则本体在 @/biz/contracts (OPT-09 搬层), 本文件只验双轨接线; 规则口径见 tests/biz-contracts.test.ts
// ① mock 轨 ('mock' 显式): 写动作只改内存 (必填/金额>0/履约止/节点按位 与后端同文案; 查重照 SRC 逐字带编号,
//    后端 CUS-0005 暂为旧短句 → 尾巴行 TASKS F164), 零网络;
//    「编辑 → 清空可选字段 → 读回」两轨各钉一次 —— 服务端靠 FieldStrategy.ALWAYS, 本地靠整单 Object.assign
// ② API 轨 ('customers', 与读同档): 验 bootstrap 换水的形状兜底、/contracts/save 请求体 17 键、
//    返回行原地回灌 (编辑覆盖 / 新建追加头部)、CUS-0005 等业务码上抛且不动本地行、预取失败可重试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { contractStatus } from '@/biz/contracts'
import {
  CONTRACTS,
  type Contract,
  type ContractDraft,
  rowToContract,
  saveContract,
} from '@/data/contracts'

/** 会话存根: sessionName() 读 localStorage, node 环境没有 */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

/** 深拷贝快照 → 用例后整体还原 (mock 轨直接 mutate 共享数组) */
function snap(rows: Contract[]): Contract[] {
  return JSON.parse(JSON.stringify(rows)) as Contract[]
}

function draft(over: Partial<ContractDraft> & { id?: string }): ContractDraft {
  return {
    id: '',
    no: 'HT-T-001', name: '单测·数据标注合同', kind: '单项合同', amount: '100000', taxRate: '6',
    from: '2026-06-01', to: '2026-12-31', signedOn: '2026-06-01', endedOn: '',
    owner: '沈枭雄', customer: '1', note: '按节点收款', endedWhy: '',
    terms: [{ node: '预付款', due: '2026-06-10', plan: '100000', got: '0' }],
    files: [{ name: '扫描件.pdf', size: 412, url: '' }],
    projectIds: ['PRJ-D101'],
    ...over,
  } as ContractDraft
}

describe('contracts 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    stubSession()
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 五档种子保持原样 (1 真档 + 4 演示)", () => {
    expect(CONTRACTS).toHaveLength(5)
    expect(CONTRACTS.some((c) => c.no === 'HT-2026-001')).toBe(true)
  })

  it('新建: unshift 一条 CT* 行, 状态由日期现算为生效中, 手改状态无处可存', async () => {
    const keep = snap(CONTRACTS)
    const before = CONTRACTS.length
    await expect(saveContract(draft({ no: 'HT-T-NEW' }))).resolves.toBeUndefined()
    expect(CONTRACTS.length).toBe(before + 1)
    const row = CONTRACTS[0]
    expect(row.id).toMatch(/^CT/)
    expect(row.at).toMatch(/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/)
    expect(row.by).toBe('管理员')
    expect(contractStatus(row)).toBe('生效中')
    restore(keep)
  })

  it('必填三件 + 金额>0 + 履约止 + 节点按位 + 编号唯一: 文案与后端同源, 失败不动数组 (F129)', async () => {
    const keep = snap(CONTRACTS)
    await expect(saveContract(draft({ name: '  ' }))).rejects.toThrow('合同编号 / 名称 / 客户 为必填')
    await expect(saveContract(draft({ no: 'HT-T-000', amount: '0' })))
      .rejects.toThrow('合同金额须是大于 0 的数字 —— 框架协议也要填预估合同额')
    await expect(saveContract(draft({ no: 'HT-T-000', customer: '' })))
      .rejects.toThrow('合同编号 / 名称 / 客户 为必填')
    await expect(saveContract(draft({ no: ' HT-2026-001 ' })))
      .rejects.toThrow('合同编号 HT-2026-001 已经存在') // SRC 逐字带编号; 查重在履约止之后 (SRC save 同序)
    await expect(saveContract(draft({ no: 'HT-T-000', from: '2026-12-01', to: '2026-06-01' })))
      .rejects.toThrow('履约止不能早于履约起')
    // 节点报错按原始行位: 第 1 行全空 (丢弃不报错), 第 2 行有金额没名称 → 「第 2 个」
    await expect(saveContract(draft({
      no: 'HT-T-000',
      terms: [
        { node: '', due: '', plan: '', got: '0' },
        { node: '', due: '2026-07-01', plan: '50000', got: '0' },
      ],
    }))).rejects.toThrow('第 2 个节点没写名称')
    expect(CONTRACTS).toEqual(keep)
    restore(keep)
  })

  it('全空节点行直接丢弃, 触发条件 cond 落库 (F129, SRC 空行口径)', async () => {
    const keep = snap(CONTRACTS)
    await expect(saveContract(draft({
      no: 'HT-T-COND',
      terms: [
        { node: '预付款', due: '2026-07-01', plan: '60000', got: '0', cond: '验收通过后 30 天' },
        { node: '', due: '', plan: '', got: '0' },
      ],
    }))).resolves.toBeUndefined()
    const row = CONTRACTS[0]
    expect(row.terms).toHaveLength(1)
    expect(row.terms[0]).toMatchObject({ node: '预付款', cond: '验收通过后 30 天' })
    restore(keep)
  })

  it('编辑: 整单覆盖 + 清空可选字段一律生效 (含三列 JSONB 归零), at/by 不被前端改写', async () => {
    const keep = snap(CONTRACTS)
    const src = CONTRACTS.find((c) => c.no === 'HT-2026-001')!
    await expect(saveContract(draft({
      id: src.id, no: 'HT-2026-001', name: '单测·改名', amount: '1', taxRate: '0',
      signedOn: '', from: '', to: '', owner: '', note: '', terms: [], files: [], projectIds: [],
    }))).resolves.toBeUndefined()
    const row = CONTRACTS.find((c) => c.id === src.id)!
    expect(row.name).toBe('单测·改名')
    expect(row).toMatchObject({
      signedOn: '', from: '', to: '', owner: '', note: '', endedOn: '', endedWhy: '',
    })
    expect(row.terms).toEqual([])
    expect(row.files).toEqual([])
    expect(row.projectIds).toEqual([])
    expect(contractStatus(row)).toBe('草稿') // 签约日清空 → 退回草稿
    expect(row.at).toBe(src.at) // 编辑不改创建留痕
    expect(row.by).toBe(src.by)
    restore(keep)
  })

  it('带不存在的 id 保存 → 报「合同不存在或已删除」, 不静默新建 (与后端 CUS-0004 同口径)', async () => {
    const keep = snap(CONTRACTS)
    await expect(saveContract(draft({ id: 'CT-not-exist', no: 'HT-T-000' }))).rejects.toThrow('合同不存在或已删除')
    expect(CONTRACTS).toEqual(keep)
    restore(keep)
  })

  it('mock 轨全程零网络', () => {
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  function restore(rows: Contract[]): void {
    CONTRACTS.splice(0, CONTRACTS.length, ...rows)
  }
})

describe('contracts 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 后端 ContractRow 原样: 文本/数值/日期全 string, terms/files/projectIds 为 JSONB 解出的数组 */
  const row = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
    id: '88', no: 'HT-2026-099', name: '后端·数据标注合同', kind: '框架协议', amount: '500000',
    taxRate: '6', from: '2026-09-01', to: '2027-08-31', signedOn: '2026-09-01', owner: '沈枭雄',
    customer: '1', note: '', terms: [{ node: '首付', due: '2026-09-10', plan: '500000', got: '0' }],
    files: [], projectIds: ['P1'], endedOn: '', endedWhy: '', at: '2026-09-20 10:00:00', by: '冒烟账号',
    ...over,
  })

  function fakeFetch(calls: Array<{ url: string, body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/contracts')) {
        // 读端点壳 {rows, hiddenColumns}; 脏形状兜底: 金额是 number、terms 是 jsonb null、多发的派生键不许进前端类型
        return envelope({
          rows: [
            row(),
            row({ id: '89', no: 'HT-2026-100', amount: 300000, terms: null, files: null, projectIds: null, note: undefined }),
          ],
          hiddenColumns: {},
        })
      }
      if (url.endsWith('/api/contracts/save')) {
        const body = JSON.parse(String(init?.body)) as Record<string, unknown> & { id: string, no: string }
        if (body.no === 'HT-DUP') {
          return { ok: true, json: async () => ({ code: 'CUS-0005', message: '合同编号已存在 —— 全局唯一', data: null }) }
        }
        // 整单覆盖语义: 请求 16 列原样落库并回读 (at/by 仍由后端维护), 空串即清空
        return envelope(row({ ...body, id: body.id || '90' }))
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(calls: Array<{ url: string, body?: unknown }>): Promise<typeof import('@/data/contracts')> {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'customers') // 合同读写都挂在 customers 档 (同域开关)
    vi.stubGlobal('fetch', fakeFetch(calls))
    const mod = await import('@/data/contracts')
    await mod.ensureContractsBoot() // 模块自挂的同一 promise 去重
    return mod
  }

  it('端点换水 (GET /api/contracts): 整表替成后端行, 数字金额转 string, jsonb null 与非数组退化 [], 派生键不污染', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const mod = await importApiTrack(calls)
    // 首调不再是 contracts (customers 模块自挂先发 GET /api/customers, 两域各有独立端点)
    expect(calls.some((c) => c.url === '/api/contracts')).toBe(true)
    expect(mod.CONTRACTS).toHaveLength(2)
    const first = mod.CONTRACTS[0]
    expect(first).toMatchObject({ id: '88', no: 'HT-2026-099', kind: '框架协议', customer: '1', by: '冒烟账号' })
    expect(first.terms[0]).toMatchObject({ node: '首付', plan: '500000' })
    const dirty = mod.CONTRACTS[1]
    expect(dirty.amount).toBe('300000')
    expect(dirty).toMatchObject({ terms: [], files: [], projectIds: [], note: '' })
  })

  it('rowToContract 兜缺键: 未知 kind 归单项合同, 未给的文本列为空串', () => {
    const partial = { id: '7', kind: '历史脏值' } as unknown as Parameters<typeof rowToContract>[0]
    expect(rowToContract(partial))
      .toMatchObject({ id: '7', kind: '单项合同', no: '', terms: [], files: [], projectIds: [] })
  })

  it('新建: 请求体 17 键全量 (不带 at/by), 返回行追加到头部', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    await expect(mod.saveContract(draft({ no: 'HT-NEW-1' }))).resolves.toBeUndefined()
    expect(calls.at(-1)?.url).toBe('/api/contracts/save')
    expect(calls.at(-1)?.body).toEqual({
      id: '', no: 'HT-NEW-1', name: '单测·数据标注合同', kind: '单项合同', amount: '100000', taxRate: '6',
      from: '2026-06-01', to: '2026-12-31', signedOn: '2026-06-01', owner: '沈枭雄', customer: '1',
      note: '按节点收款', terms: [{ node: '预付款', due: '2026-06-10', plan: '100000', got: '0', cond: '' }],
      files: [{ name: '扫描件.pdf', size: 412, url: '' }], projectIds: ['PRJ-D101'],
      endedOn: '', endedWhy: '',
    })
    expect(mod.CONTRACTS[0]?.id).toBe('90') // 后端给 id, 不是前端 mock 的 CT*
    expect(mod.CONTRACTS).toHaveLength(3)
  })

  it('编辑: 命中 id 原地覆盖 (顺序不变), 空串清空照样落到后端行', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    await expect(mod.saveContract(draft({ id: '88', no: 'HT-2026-099', signedOn: '', amount: '1', note: '  ' }))).resolves.toBeUndefined()
    expect((calls.at(-1)?.body as { signedOn: string }).signedOn).toBe('')
    expect(mod.CONTRACTS[0]?.id).toBe('88') // 覆盖不是新增
    expect(mod.CONTRACTS).toHaveLength(2)
    expect(contractStatus(mod.CONTRACTS[0])).toBe('草稿') // 回读行按日期重算
  })

  it('业务码上抛: CUS-0005 用后端 message, 本地行不动; 401 文案由 http 层单点出口给出', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const mod = await importApiTrack(calls)
    const keep = JSON.parse(JSON.stringify(mod.CONTRACTS)) as Contract[]
    await expect(mod.saveContract(draft({ no: 'HT-DUP' }))).rejects.toThrow('合同编号已存在 —— 全局唯一')
    expect(mod.CONTRACTS).toEqual(keep)

    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: false, status: 401, json: async () => ({}), text: async () => '' })))
    await expect(mod.saveContract(draft({ no: 'HT-401' }))).rejects.toThrow('登录已过期，请重新登录')
    expect(mod.CONTRACTS).toEqual(keep)
  })

  it('预取失败后挂域级错误+数组保持空, 重试落位 (L23)', async () => {
    stubSession()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'customers')
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new Error('network down')
    }))
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const mod = await import('@/data/contracts')
    await mod.ensureContractsBoot() // 失败不回落种子, 域级错误挂 BOOT_ERRORS (L23 显式警示)
    expect(warn).toHaveBeenCalled()
    const { BOOT_ERRORS } = await import('@/data/helpers') // 同一模块实例 (resetModules 后)
    expect(BOOT_ERRORS['contracts']).toContain('连不上服务器') // http 层折的人话, 域级错误挂出 (DataLoadBanner 消费)
    expect(mod.CONTRACTS).toHaveLength(0) // 真轨初始空, 失败不回落种子 (L23)

    const calls: Array<{ url: string, body?: unknown }> = []
    vi.stubGlobal('fetch', fakeFetch(calls))
    await mod.ensureContractsBoot()
    expect(mod.CONTRACTS).toHaveLength(2)
    expect(BOOT_ERRORS['contracts']).toBeUndefined() // 落位清错误 (警示条消失)
    warn.mockRestore()
  })
})
