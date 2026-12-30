// 会计科目双轨接线单测 (上线线 L19): /acctsubject 由纯 mock 接真端点 GET /acct/subjects
// ① mock 轨 ('mock' 显式): ACCT_API_ON 关, 模块自挂直接 resolve 零网络, 种子形状不变;
// ② API 轨: vi.stubEnv 换轨 + 假 fetch —— 专用读变体 (sysadmin 模式, 非 bootstrap 键) 单飞预取,
//    subjects/expMaps 整组原地覆写不换引用; warn 未落库列由种子快照按 node 合并 (E5-1 的 ⚠ 仍在);
//    空组不清空 (没灌 seed 保留种子照 sysadmin); 业务失败折服务端原句抛出且两数组一格不动。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  ACCT_API_ON, ACCT_EXP_MAPS, ACCT_SUBJECTS, applyAcctExpMaps, applyAcctSubjects, ensureAcct,
} from '@/data/acct'

type Call = { url: string }

const subjectSeed = (): typeof ACCT_SUBJECTS => ACCT_SUBJECTS.map((s) => ({ ...s }))
const mapSeed = (): typeof ACCT_EXP_MAPS => ACCT_EXP_MAPS.map((m) => ({ ...m }))

describe('acct 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    ACCT_SUBJECTS.splice(0, ACCT_SUBJECTS.length, ...subjectRestore)
    ACCT_EXP_MAPS.splice(0, ACCT_EXP_MAPS.length, ...mapRestore)
    vi.unstubAllGlobals()
  })

  const subjectRestore = subjectSeed()
  const mapRestore = mapSeed()

  it("'mock' 显式开关为关, 模块自挂零网络且种子形状不变", async () => {
    expect(ACCT_API_ON).toBe(false)
    await expect(ensureAcct()).resolves.toBeUndefined()
    expect(fetchSpy).not.toHaveBeenCalled()
    expect(ACCT_SUBJECTS).toHaveLength(63)
    expect(ACCT_EXP_MAPS).toHaveLength(26)
  })

  it('apply* 的「非数组/空组不清空」守卫在 mock 轨同样成立 (种子保留)', () => {
    applyAcctSubjects(undefined)
    applyAcctSubjects([])
    applyAcctExpMaps('脏值')
    applyAcctExpMaps([])
    expect(ACCT_SUBJECTS).toHaveLength(63)
    expect(ACCT_EXP_MAPS).toHaveLength(26)
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('acct 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 库侧形状 (V35 acct_subject/acct_map 出口): leaf 服务端推导, warn 不出键 */
  const dbSubjects = [
    { code: '1001', name: '库存现金', cat: '资产', dir: '借', leaf: true },
    { code: '1002', name: '银行存款', cat: '资产', dir: '借', leaf: true, aux: ['账户'], note: '明细按公司账户展开' },
    { code: '1221', name: '其他应收款', cat: '资产', dir: '借', leaf: false },
  ]
  const dbMaps = [
    { node: 'E1', debit: '5001.01', credit: null, note: '人工成本汇总节点' },
    { node: 'E5-1', debit: '2221.01', credit: '1002' },
  ]

  function fakeFetch(calls: Call[], data?: { subjects?: unknown, expMaps?: unknown }, fail?: { code: string, message: string }): ReturnType<typeof vi.fn> {
    return vi.fn(async (url: string) => {
      calls.push({ url })
      if (fail) return { ok: true, json: async () => ({ code: fail.code, message: fail.message, data: null }) }
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: data ?? { subjects: dbSubjects, expMaps: dbMaps } }) }
    })
  }

  /** 换轨靠「先设 env + 再动态 import」: acct 模块作用域自挂的 ensureAcct 才带假 fetch 跑 */
  async function importApiTrack(calls: Call[], data?: { subjects?: unknown, expMaps?: unknown }, fail?: { code: string, message: string }): Promise<typeof import('@/data/acct')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'acct')
    vi.stubGlobal('fetch', fakeFetch(calls, data, fail))
    return await import('@/data/acct')
  }

  it('专用读端点一发换水: 两数组整组原地覆写不换引用, leaf/dir 落地、warn 从种子快照合并', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls)
    expect(mod.ACCT_API_ON).toBe(true)
    const subjectsRef = mod.ACCT_SUBJECTS
    const mapsRef = mod.ACCT_EXP_MAPS
    await mod.ensureAcct() // 模块自挂的同一 promise 去重 → 仍只发一次读
    expect(calls.filter((c) => c.url === '/api/acct/subjects')).toHaveLength(1)

    expect(subjectsRef).toBe(mod.ACCT_SUBJECTS)
    expect(subjectsRef.map((s: { code: string }) => s.code)).toEqual(['1001', '1002', '1221'])
    expect(subjectsRef[1]).toMatchObject({ leaf: true, aux: ['账户'], note: '明细按公司账户展开' })
    expect(subjectsRef[2]).toMatchObject({ leaf: false, aux: undefined, note: undefined })

    expect(mapsRef).toBe(mod.ACCT_EXP_MAPS)
    expect(mapsRef[0]).toMatchObject({ node: 'E1', debit: '5001.01', credit: undefined, note: '人工成本汇总节点' })
    // E5-1 后端无 warn 键 → 种子快照按 node 合并 (⚠ 真轨仍显示)
    expect(mapsRef[1]?.warn).toContain('增值税缴纳是**清偿负债**')
    // 渲染一律重新按编码树推导 leaf、不信下发值: 样本裁剪后 1221 无子级 → 推导明细(true),
    // 服务端声明汇总(false) 保留在 declared —— 机制钉 (真库全量 63 行时两端同判据互为校验)
    expect(mod.acctSubjectRows().find((s: { code: string }) => s.code === '1221'))
      .toMatchObject({ leaf: true, declared: false })
  })

  it('subjects 空组不清空 (没灌 seed 保留种子照 sysadmin 口径); expMaps 同', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, { subjects: [], expMaps: [] })
    const n = mod.ACCT_SUBJECTS.length
    const m = mod.ACCT_EXP_MAPS.length
    await mod.ensureAcct()
    expect(mod.ACCT_SUBJECTS).toHaveLength(n)
    expect(mod.ACCT_EXP_MAPS).toHaveLength(m)
  })

  it('业务失败 (HTTP 200 + code≠OK) 折服务端原句抛出且两数组一格不动', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, undefined, { code: 'AUTH-403', message: '无权访问' })
    const subjects = mod.ACCT_SUBJECTS.map((s: { code: string }) => s.code)
    const maps = mod.ACCT_EXP_MAPS.map((m: { node: string }) => m.node)
    await expect(mod.ensureAcct()).rejects.toThrow('无权访问')
    expect(mod.ACCT_SUBJECTS.map((s: { code: string }) => s.code)).toEqual(subjects)
    expect(mod.ACCT_EXP_MAPS.map((m: { node: string }) => m.node)).toEqual(maps)
  })

  it('失败清槽可重试: 每次失败后下一处调用重新发请求 (对照成功单飞只发一次)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls)
    await mod.ensureAcct()
    await mod.ensureAcct()
    expect(calls.filter((c) => c.url === '/api/acct/subjects')).toHaveLength(1) // 成功: 自挂+显式共用一飞
    const calls2: Call[] = []
    const mod2 = await importApiTrack(calls2, undefined, { code: 'SYS-500', message: '系统异常' })
    await expect(mod2.ensureAcct()).rejects.toThrow('系统异常')
    await expect(mod2.ensureAcct()).rejects.toThrow('系统异常')
    // 每次都失败清槽 → 模块自挂 1 发 + 显式两发 = 3 发 (成功路径下同形调用只发 1 发)
    expect(calls2.filter((c) => c.url === '/api/acct/subjects')).toHaveLength(3)
  })
})
