// 支出分类双轨接线单测 (上线线 L05, 契约 docs/api-contracts/fin.md §2/§3)
// ① mock 轨 ('mock' 显式): EXP_API_ON 关，六条写链只改内存数组、引用不换、零网络，
//    抛出的句子与后端 EXP-0001~0016 逐字同句 (两轨同一句人话);
// ② API 轨: vi.stubEnv 换轨 + 假 fetch —— 三读键随 costledger 那一次 fin 读的九端点轨换水
//    (B7b 起 GET /api/<键>, fin 域只发一次读，成本/流水/分类不分两趟), 六条写链各打各的 POST 且
//    吃「写后的整键」原地覆写, 业务失败 (HTTP 200 + code≠OK) 折成服务端原句抛出且数组一格不动。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  COST_HOOK_LOGS, COST_HOOK_STATE, EXP_API_ON, EXP_MAP, EXP_TREE,
  applyCostHook, applyExpMap, applyExpTree,
  expAdd, expMapRemove, expMapSave, expNode, expRemove, expRename, expSaveHooks,
} from '@/data/exptree'

type Call = { url: string, body?: unknown }

const treeSeed = (): typeof EXP_TREE => EXP_TREE.map((n) => ({ ...n }))
const mapSeed = (): typeof EXP_MAP => EXP_MAP.map((m) => ({ ...m }))

describe('exptree 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    // 写链是原地 mutate, 用例造的档必须收回, 否则同文件后面的用例读到脏树
    EXP_TREE.splice(0, EXP_TREE.length, ...treeRestore)
    EXP_MAP.splice(0, EXP_MAP.length, ...mapRestore)
    vi.unstubAllGlobals()
  })

  const treeRestore = treeSeed()
  const mapRestore = mapSeed()

  it("'mock' 显式开关为关, 六键写链零网络", () => {
    expect(EXP_API_ON).toBe(false)
    expect(fetchSpy).not.toHaveBeenCalled() // 模块自挂的 fin 预取在 mock 轨直接返回
  })

  it('tree-add / tree-rename / tree-remove 落内存且数组引用不换 (派生下拉读的是同一个 EXP_TREE)', async () => {
    const ref = EXP_TREE
    const id = await expAdd('E3', '探针档')
    expect(ref).toBe(EXP_TREE)
    expect(expNode(EXP_TREE, id)?.pid).toBe('E3')
    await expRename(id, '探针档改名')
    expect(expNode(EXP_TREE, id)?.name).toBe('探针档改名')
    await expRemove(id)
    expect(expNode(EXP_TREE, id)).toBeNull()
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('挂点保存: 有差异才改状态并落留痕, 无差异原样返回空 (不发空请求)', async () => {
    const logsRef = COST_HOOK_LOGS
    const changes = await expSaveHooks({ settle: 'E2-1', salary: 'E1-1' }, '探针操作人')
    expect(changes).toEqual(['结算挂点：生产成本-项目成本 / 外协采购 → 生产成本-项目成本 / 标注服务费'])
    expect(COST_HOOK_STATE.settle).toBe('E2-1')
    expect(COST_HOOK_LOGS).toBe(logsRef)
    expect(COST_HOOK_LOGS[0]?.who).toBe('探针操作人')
    // 还原 + 再存一次同样值 → 空差异
    await expSaveHooks({ settle: 'E2-4', salary: 'E1-1' }, '探针操作人')
    COST_HOOK_LOGS.splice(0, COST_HOOK_LOGS.length)
    expect(await expSaveHooks({ settle: 'E2-4', salary: 'E1-1' }, '探针操作人')).toEqual([])
    expect(fetchSpy).not.toHaveBeenCalled()
  })

  it('映射新增/编辑/删除走内存, 校验句本地先拦零网络', async () => {
    const before = EXP_MAP.length
    await expMapSave({ note: '探针备注', node: 'E3-6' }, null)
    expect(EXP_MAP).toHaveLength(before + 1)
    const row = EXP_MAP.find((m) => m.note === '探针备注')
    expect(row?.node).toBe('E3-6')
    await expMapSave({ note: '探针备注', node: 'E3-4' }, row!)
    expect(EXP_MAP.find((m) => m.note === '探针备注')?.node).toBe('E3-4')
    await expMapRemove(row!.id)
    expect(EXP_MAP).toHaveLength(before)
    await expect(expMapSave({ note: '工资', node: 'E3' }, null)).rejects.toThrow('下面还有子分类')
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('exptree 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 库侧形状: 节点恒出 sys/enabled 布尔, 映射只出 id/note/node, costHook 是 {settle,salary,logs} 复合键 */
  const dbTree = [
    { id: 'E1', pid: '', name: '生产成本-人工成本', sys: false, enabled: true },
    { id: 'E1-1', pid: 'E1', name: '工资', sys: false, enabled: true },
    { id: 'E9', pid: '', name: '其他', sys: true, enabled: true },
  ]
  const dbMap = [{ id: 'M7', note: '电费', node: 'E1-1' }]
  const dbHook = {
    settle: 'E2-4',
    salary: 'E1-1',
    logs: [{ what: '工资挂点：生产成本-人工成本 / 工资 → 生产成本-人工成本 / 社保', at: '2026-10-02 11:22', who: '财务计算冒烟账号' }],
  }

  function fakeFetch(calls: Call[], writeTree = dbTree): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    const fail = (code: string, message: string): { ok: boolean, json: () => Promise<{ code: string, message: string, data: null }> } => ({ ok: true, json: async () => ({ code, message, data: null }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      const body = init?.body ? JSON.parse(String(init.body)) : undefined
      calls.push({ url, body })
      // B7b 起 ensureFinBoot 九键纯端点: 三读键给库侧形状, 余六键给空壳放行 (本测试不消费)
      if (/\/api\/(bankAccounts|bankFlows|bankRules|bankBatches|costs|coAccounts)$/.test(url)) {
        return envelope({ rows: [], hiddenColumns: {} })
      }
      if (url.endsWith('/api/expTree')) {
        return envelope({ rows: dbTree, hiddenColumns: {} })
      }
      if (url.endsWith('/api/expMap')) {
        return envelope({ rows: dbMap, hiddenColumns: {} })
      }
      if (url.endsWith('/api/costHook')) {
        return envelope({ rows: dbHook, hiddenColumns: {} })
      }
      if (url === '/api/exp/tree-add') {
        const b = body as { pid: string, name: string }
        if (b.name === '工资') return fail('EXP-0003', '同一层下已有同名节点')
        return envelope([...writeTree, { id: 'E10', pid: '', name: b.name, sys: false, enabled: true }])
      }
      if (url === '/api/exp/tree-rename') return envelope(writeTree)
      if (url === '/api/exp/tree-remove') return envelope(writeTree)
      if (url === '/api/exp/map-save') {
        const b = body as { id: string, note: string, node: string }
        // 本地 checkExpMap 看不见的并发重复 (对手机刚插的那条还没回灌到本端数组) 只能由服务端拦
        if (b.note === '并发备注') return fail('EXP-0013', '已经有一条「并发备注」了 —— 同一段备注配两条规则，谁生效要看谁更长，实际是谁也说不清')
        return envelope([{ id: b.id || 'M11', note: b.note, node: b.node }])
      }
      if (url === '/api/exp/map-remove') return envelope([])
      if (url === '/api/exp/hook-save') return envelope(dbHook)
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  /** 换轨靠「先设 env + 再动态 import」: costledger 模块作用域自挂的 ensureFinBoot 才带假 fetch 跑 */
  async function importApiTrack(calls: Call[]): Promise<typeof import('@/data/exptree') & { fin: typeof import('@/data/costledger') }> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'fin')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const exp = await import('@/data/exptree')
    const fin = await import('@/data/costledger')
    await fin.ensureFinBoot() // 模块自挂的同一 promise 去重
    return { ...exp, fin }
  }

  it('三读键随 fin 域九端点换水: 树/映射整组覆写、挂点与留痕落地, 且只发一次读', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls)
    expect(mod.EXP_API_ON).toBe(true)
    expect(calls.filter((c) => c.url === '/api/expTree')).toHaveLength(1)
    expect(calls.filter((c) => c.url === '/api/expMap')).toHaveLength(1)
    expect(calls.filter((c) => c.url === '/api/costHook')).toHaveLength(1)
    expect(calls.some((c) => c.url === '/api/bootstrap')).toBe(false) // B7b: fin 域退出聚合轨
    expect(mod.EXP_TREE.map((n: { id: string }) => n.id)).toEqual(['E1', 'E1-1', 'E9'])
    expect(mod.EXP_MAP.map((m: { id: string }) => m.id)).toEqual(['M7'])
    expect(mod.COST_HOOK_STATE.settle).toBe('E2-4')
    expect(mod.COST_HOOK_LOGS[0]?.who).toBe('财务计算冒烟账号')
  })

  it('键缺省时不清空数组 (OPT-18 口径); costHook 挂点空值保留默认不打成「节点不存在」', () => {
    const ref = EXP_TREE
    applyExpTree(undefined)
    applyExpMap('不是数组')
    applyCostHook({ settle: '', salary: '', logs: '脏值' })
    expect(EXP_TREE).toBe(ref)
    expect(EXP_TREE.length).toBeGreaterThan(0)
    expect(COST_HOOK_STATE.settle).toBe('E2-4')
  })

  it('六条写链各打各的端点与入参形状, 成功后吃写后整键原地覆写', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls)
    const treeRef = mod.EXP_TREE

    const id = await mod.expAdd('', '上线探针分类')
    expect(id).toBe('E10') // 服务端发的 E 编码, 不是 mock 的 EX… 自造号
    expect(treeRef).toBe(mod.EXP_TREE) // 原地覆写, 不换引用
    expect(treeRef.map((n: { id: string }) => n.id)).toContain('E10')

    await mod.expRename('E1-1', '工资改')
    await mod.expRemove('E10')
    await mod.expMapSave({ note: '探针备注', node: 'E1-1' }, null)
    await mod.expMapRemove('M11')
    await mod.expSaveHooks({ settle: 'E1-1', salary: 'E1-1' }, '探针操作人')

    expect(calls.map((c) => c.url).filter((u) => u.startsWith('/api/exp/'))).toEqual([
      '/api/exp/tree-add', '/api/exp/tree-rename', '/api/exp/tree-remove',
      '/api/exp/map-save', '/api/exp/map-remove', '/api/exp/hook-save',
    ])
    expect(calls.find((c) => c.url === '/api/exp/tree-add')?.body).toEqual({ pid: '', name: '上线探针分类' })
    expect(calls.find((c) => c.url === '/api/exp/tree-rename')?.body).toEqual({ id: 'E1-1', name: '工资改' })
    expect(calls.find((c) => c.url === '/api/exp/tree-remove')?.body).toEqual({ id: 'E10' })
    expect(calls.find((c) => c.url === '/api/exp/map-save')?.body).toEqual({ id: '', note: '探针备注', node: 'E1-1' })
    expect(calls.find((c) => c.url === '/api/exp/map-remove')?.body).toEqual({ id: 'M11' })
    expect(calls.find((c) => c.url === '/api/exp/hook-save')?.body).toEqual({ settle: 'E1-1', salary: 'E1-1' })
  })

  it('业务失败抛服务端原句且数组一格不动 (句子来自后端 envelope, 前端不再另写一份)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls)
    const treeIds = mod.EXP_TREE.map((n: { id: string }) => n.id)
    const mapIds = mod.EXP_MAP.map((m: { id: string }) => m.id)

    await expect(mod.expAdd('E1', '工资')).rejects.toThrow('同一层下已有同名节点')
    expect(mod.EXP_TREE.map((n: { id: string }) => n.id)).toEqual(treeIds)
    // 被拒的那次请求确实发出去了 (不是前端自己判完就不发) —— 闸门在服务端库里
    expect(calls.filter((c) => c.url === '/api/exp/tree-add')).toHaveLength(1)

    await expect(mod.expMapSave({ note: '并发备注', node: 'E1-1' }, null))
      .rejects.toThrow('已经有一条「并发备注」了 —— 同一段备注配两条规则，谁生效要看谁更长，实际是谁也说不清')
    expect(mod.EXP_MAP.map((m: { id: string }) => m.id)).toEqual(mapIds)
  })

  it('挂点无差异时 API 轨也不发请求 (空留痕会被后人当成真口径变更去追)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls)
    expect(mod.COST_HOOK_STATE.settle).toBe('E2-4')
    expect(await mod.expSaveHooks({ settle: 'E2-4', salary: 'E1-1' }, '探针操作人')).toEqual([])
    expect(calls.filter((c) => c.url === '/api/exp/hook-save')).toHaveLength(0)
  })
})
