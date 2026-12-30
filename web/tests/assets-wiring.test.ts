// 固定资产双轨接线单测 (上线线 L21): /assets 由纯 mock 接真 bootstrap 两键 + 写端点
// ① mock 轨 ('mock' 显式): ASSET_API_ON 关, 模块自挂直接 resolve 零网络, 种子形状不变;
// ② API 轨: vi.stubEnv 换轨 + 假 fetch —— bootstrap assetItems/assetLogs/assetWarn 整组原地覆写不换引用
//    (OPT-18 口径: [] 合法真空态照常清空、null/非数组保留现值, 与 acct 专用读变体的「空组保留」不同);
//    写动作各打对端点、吃「写后整键」原地重注、业务失败折服务端原句抛出且数组一格不动。
//    AS6: bootstrap 第三键 assetWarn (库存预警配置) + /asset/warn 保存端点 + import 只建不覆盖计数。
//    流转收口 (2026-10-20): 手工流转 addFlow 端点已删; 受限登记修复 repairClose 落整键 + 重读维修记录。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  ASSET_API_ON, ASSET_ITEMS, ASSET_LOGS, ASSET_WARN, applyAssetItems, applyAssetLogs, applyAssetWarn,
  ensureAssetBoot,
} from '@/data/assets'

type Call = { url: string; body?: Record<string, unknown> }

const itemSeed = (): typeof ASSET_ITEMS => ASSET_ITEMS.map((a) => ({ ...a }))
const logSeed = (): typeof ASSET_LOGS => ASSET_LOGS.map((l) => ({ ...l }))
const warnSeed = (): typeof ASSET_WARN => ASSET_WARN.map((w) => ({ ...w }))

describe('asset 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...itemRestore)
    ASSET_LOGS.splice(0, ASSET_LOGS.length, ...logRestore)
    ASSET_WARN.splice(0, ASSET_WARN.length, ...warnRestore)
    vi.unstubAllGlobals()
  })

  const itemRestore = itemSeed()
  const logRestore = logSeed()
  const warnRestore = warnSeed()

  it("'mock' 显式开关为关, 模块自挂零网络且种子形状不变", async () => {
    expect(ASSET_API_ON).toBe(false)
    await expect(ensureAssetBoot()).resolves.toBeUndefined()
    expect(fetchSpy).not.toHaveBeenCalled()
    expect(ASSET_ITEMS).toHaveLength(5)
    expect(ASSET_LOGS).toHaveLength(6)
    expect(ASSET_WARN).toHaveLength(0) // 预警配置 mock 轨无种子 (空 = 不预警)
  })

  it('apply* 的 OPT-18 守卫: null/非数组保留现值, [] 是合法真空态照常清空', () => {
    applyAssetItems(undefined)
    applyAssetLogs('脏值')
    applyAssetWarn(42)
    expect(ASSET_ITEMS).toHaveLength(5)
    expect(ASSET_LOGS).toHaveLength(6)
    applyAssetItems([])
    applyAssetLogs([])
    applyAssetWarn([{ assetCat: 'BJBDN', minQty: 2 }])
    expect(ASSET_ITEMS).toHaveLength(0)
    expect(ASSET_LOGS).toHaveLength(0)
    expect(ASSET_WARN).toEqual([{ assetCat: 'BJBDN', minQty: 2 }])
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('asset 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 库侧行形状 (契约 §1): 后端出口 kind 已转中文、cat 存 dict_code (V56 刷轨, 中文名混存行照抄); _v/status/holder 不发
   *  (AS2 折旧四键 / AS5 审核三键已下线; AS6 warrantyTo 停止读写不出键, lease/leaseTo/useTo 顶上);
   *  B8a 起行内带 projectName (Q-C 项目显示名, 悬空/空挂出空串) */
  const dbItems = [
    { id: 'ZC-2026-001', name: '联想ThinkPad X1 笔记本', org: null, cat: 'BJBDN', sn: 'ThinkPad X1 Carbon', model: null, dept: null, project: null, projectName: null, place: 'PF-3XK7T2', buyOn: '2026-08-15', price: 1000, lease: null, leaseTo: null, useTo: null, note: null, at: '2026-09-16 21:40:23', by: '孙黎' },
    { id: 'AS0001', name: '荣耀笔记本电脑', org: null, cat: '笔记本电脑', sn: null, model: '35435435435', dept: '镇江嘉创', project: null, projectName: null, place: '5楼库房', buyOn: '2026-09-22', price: 5888, lease: true, leaseTo: '2027-09-22', useTo: null, note: null, at: '2026-09-22 15:01:52', by: '王建国' },
  ]
  const dbWarn = [{ assetCat: 'BJBDN', minQty: 3 }]
  const dbLogs = [
    { id: 'ALMU45EQH2', assetId: 'ZC-2026-001', kind: '领用', who: '陈珊', at: '2026-09-16', note: null, by: '孙黎' },
    { id: 'ALMUCC4B8Y', assetId: 'AS0001', kind: '领用', who: '赵立佳', at: '2026-09-24', note: '旧电脑太卡', by: '王建国' },
  ]
  /** 写后整键回包 (契约 §2): 一枚新行 + 一条新流转, 供「找回新行 / 整键重注」断言 */
  const afterWrite = {
    assetItems: [...dbItems, { id: '01-03-2026-00009', name: '上线探针机器', org: 'ZGS', cat: 'XSQ', sn: 'SN1', model: 'M1', dept: null, project: null, projectName: '', place: '', buyOn: '2026-10-01', price: 800, lease: false, leaseTo: null, useTo: '2028-10-01', note: '', at: '2026-10-04 02:30:00', by: '管理员' }],
    assetLogs: [...dbLogs, { id: 'ALNEW1', assetId: 'AS0001', kind: '领用', who: '陈珊', at: '2026-10-01', note: '发给陈珊', by: '管理员' }],
  }

  /** 读端点壳缺省: {rows:[...]} (B8a 换水轨); 显式传 rows 的键用覆盖值 (rows=null 验「保持现值」) */
  const defaultRows = (): Record<string, unknown> => ({
    assetItems: { rows: dbItems }, assetLogs: { rows: dbLogs }, assetWarn: { rows: dbWarn },
  })

  /** 假 fetch: GET /api/<读键> 回 {rows} 壳 (B8a), /api/asset/* 回「写后整键」(契约 §2), fail 时折业务失败 */
  function fakeFetch(calls: Call[], boot?: Record<string, unknown>, write?: Record<string, unknown>, fail?: { code: string, message: string }): ReturnType<typeof vi.fn> {
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : undefined })
      if (fail) return { ok: true, json: async () => ({ code: fail.code, message: fail.message, data: null }) }
      if (url.endsWith('/asset/save') || url.endsWith('/asset/remove') || url.endsWith('/asset/repairClose') || url.endsWith('/asset/import')) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: write ?? { assetItems: dbItems, assetLogs: dbLogs } }) }
      }
      const key = ['/assetItems', '/assetLogs', '/assetWarn', '/assetRepairs'].find((k) => url.endsWith(k))
      const shell = key ? (boot ?? defaultRows())[key.slice(1)] ?? { rows: null } : (write ?? { assetItems: dbItems, assetLogs: dbLogs, assetWarn: dbWarn })
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: shell }) }
    })
  }

  /** 换轨靠「先设 env + 再动态 import」: asset 模块作用域自挂的 ensureAssetBoot 才带假 fetch 跑 */
  async function importApiTrack(calls: Call[], boot?: Record<string, unknown>, write?: Record<string, unknown>, fail?: { code: string, message: string }): Promise<typeof import('@/data/assets')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'asset')
    vi.stubGlobal('fetch', fakeFetch(calls, boot, write, fail))
    return await import('@/data/assets')
  }

  it('四读端点一发换水: 数组整组原地覆写不换引用, 混形态照抄、kind 数字码归中文、NULL→空串', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls)
    expect(mod.ASSET_API_ON).toBe(true)
    const itemsRef = mod.ASSET_ITEMS
    const logsRef = mod.ASSET_LOGS
    await mod.ensureAssetBoot() // 模块自挂的同一 promise 去重 → 仍只发一次读
    // B8a: 四键各走 GET 读端点, 不再发 /api/bootstrap
    expect(calls.filter((c) => c.url === '/api/bootstrap')).toHaveLength(0)
    for (const k of ['/api/assetItems', '/api/assetLogs', '/api/assetWarn', '/api/assetRepairs']) {
      expect(calls.filter((c) => c.url === k)).toHaveLength(1)
    }

    expect(itemsRef).toBe(mod.ASSET_ITEMS)
    expect(itemsRef).toHaveLength(2)
    expect(itemsRef[0]).toMatchObject({ id: 'ZC-2026-001', org: '', cat: 'BJBDN', note: '', by: '孙黎', projectName: '' })
    expect(itemsRef[1]).toMatchObject({ cat: '笔记本电脑', model: '35435435435' }) // 中文名混存行照抄
    expect(itemsRef[0]).toMatchObject({ lease: false, leaseTo: '', useTo: '' }) // lease null → 购买
    expect(itemsRef[1]).toMatchObject({ lease: true, leaseTo: '2027-09-22', useTo: '' })

    expect(logsRef).toBe(mod.ASSET_LOGS)
    expect(logsRef[0]).toMatchObject({ kind: '领用', who: '陈珊', note: '' }) // kind 库值 1 → 中文
    expect(mod.ASSET_WARN).toEqual([{ assetCat: 'BJBDN', minQty: 3 }]) // AS6 第三键整组换水
  })

  it('[] 真空态清空两数组; assetLogs rows=null 保留现值 (OPT-18 口径, 与 acct 空组守卫不同)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, { assetItems: { rows: [] }, assetLogs: { rows: [] } })
    await mod.ensureAssetBoot()
    expect(mod.ASSET_ITEMS).toHaveLength(0)
    expect(mod.ASSET_LOGS).toHaveLength(0)

    const calls2: Call[] = []
    const mod2 = await importApiTrack(calls2, { assetItems: { rows: dbItems }, assetLogs: { rows: null } }) // logs rows=null
    await mod2.ensureAssetBoot()
    expect(mod2.ASSET_ITEMS).toHaveLength(2)
    expect(mod2.ASSET_LOGS).toHaveLength(0) // rows=null 保留现值 —— L23 起真轨初始空, 「现值」即空数组 (种子只在 mock 轨)
  })

  it('业务失败 (HTTP 200 + code≠OK): makeBoot 挂域级错误 —— 两数组保持空不回落种子 (L23)', async () => {
    const calls: Call[] = []
    const warnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const mod = await importApiTrack(calls, undefined, undefined, { code: 'AUTH-403', message: '无权访问' })
    const { BOOT_ERRORS } = await import('@/data/helpers')
    await expect(mod.ensureAssetBoot()).resolves.toBeUndefined() // makeBoot 语义: 失败不 reject
    expect(warnSpy).toHaveBeenCalledWith('[asset] bootstrap 预取失败:', expect.any(Error))
    expect(mod.ASSET_ITEMS).toHaveLength(0) // 真轨初始空, 失败不回落种子
    expect(mod.ASSET_LOGS).toHaveLength(0)
    expect(BOOT_ERRORS['asset']).toBe('无权访问') // 服务端原句挂出 (DataLoadBanner 消费)
    warnSpy.mockRestore()
  })

  it('失败清槽可重试: 每次失败后下一处调用重新发请求 (对照成功单飞只发一次)', async () => {
    const calls: Call[] = []
    vi.spyOn(console, 'warn').mockImplementation(() => {})
    const mod = await importApiTrack(calls)
    await mod.ensureAssetBoot()
    await mod.ensureAssetBoot()
    expect(calls.filter((c) => c.url === '/api/assetItems')).toHaveLength(1) // 成功: 自挂+显式共用一飞
    const calls2: Call[] = []
    const mod2 = await importApiTrack(calls2, undefined, undefined, { code: 'SYS-500', message: '系统异常' })
    await mod2.ensureAssetBoot()
    await mod2.ensureAssetBoot()
    // 每次都失败清槽 → 模块自挂 1 发 + 显式两发 = 3 发 (成功路径下同形调用只发 1 发)
    expect(calls2.filter((c) => c.url === '/api/assetItems')).toHaveLength(3)
    vi.restoreAllMocks()
  })

  it('createAsset API 轨: 打 /asset/save 照 AssetForm 逐键 (编号人工化带 code), 吃整键重注并按编号找回新行', async () => {
    const calls: Call[] = []
    const manualWrite = {
      assetItems: [...dbItems, { ...dbItems[0], id: 'SMOKE-001', name: '上线探针机器' }],
      assetLogs: dbLogs,
    }
    const mod = await importApiTrack(calls, undefined, manualWrite)
    await mod.ensureAssetBoot()
    const created = await mod.createAsset({ code: 'SMOKE-001', org: 'ZGS', name: '上线探针机器', cat: 'XSQ', model: 'M1', sn: 'SN1', buyOn: '2026-10-01', price: 800, lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '2028-10-01', place: '', dept: '', project: '', note: '' })
    const save = calls.find((c) => c.url === '/api/asset/save')
    expect(save?.body).toMatchObject({ code: 'SMOKE-001', org: 'ZGS', name: '上线探针机器', cat: 'XSQ', price: 800 })
    expect(created.id).toBe('SMOKE-001') // 编号人工化: 新行 id = 手输编号原样 (服务端判重后落库)
    expect(mod.ASSET_ITEMS.map((a: { id: string }) => a.id)).toContain('SMOKE-001')
  })

  it('updateAsset / removeAsset 各打对端点并整键重注; 失败折原句一格不动', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, undefined, afterWrite)
    await mod.ensureAssetBoot()
    await mod.updateAsset('AS0001', { name: '改名机' })
    await mod.removeAsset('ZC-2026-001')
    expect(calls.find((c) => c.url === '/api/asset/save')?.body).toMatchObject({ id: 'AS0001', name: '改名机' })
    expect(calls.find((c) => c.url === '/api/asset/remove')?.body).toEqual({ id: 'ZC-2026-001' })
    expect(mod.ASSET_LOGS.some((l: { id: string }) => l.id === 'ALNEW1')).toBe(true) // 写后整键里的新日志已重注
    expect(mod.ASSET_ITEMS.some((a: { id: string }) => a.id === '01-03-2026-00009')).toBe(true)

    const calls2: Call[] = []
    const mod2 = await importApiTrack(calls2, undefined, undefined, { code: 'AST-0011', message: '「荣耀笔记本电脑」有 2 条流转记录，删掉之后这些记录会指向一件不存在的资产 —— 报废请走「资产报废申请」，不要删台账' })
    await mod2.ensureAssetBoot()
    const before = mod2.ASSET_ITEMS.map((a: { id: string }) => a.id)
    await expect(mod2.removeAsset('AS0001')).rejects.toThrow('有 2 条流转记录')
    expect(mod2.ASSET_ITEMS.map((a: { id: string }) => a.id)).toEqual(before)
  })

  it('repairCloseAsset API 轨: 打 /asset/repairClose 吃整键重注, 顺带重读 /assetRepairs (维修闭环页签刷新)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, undefined, afterWrite)
    await mod.ensureAssetBoot()
    const repairsBefore = mod.ASSET_REPAIRS.length
    await mod.repairCloseAsset('AS0001', '修好了')
    expect(calls.find((c) => c.url === '/api/asset/repairClose')?.body).toEqual({ assetCode: 'AS0001', note: '修好了' })
    expect(calls.filter((c) => c.url === '/api/assetRepairs')).toHaveLength(2) // 首次换水 1 发 + 闭环重读 1 发
    expect(mod.ASSET_REPAIRS).toHaveLength(repairsBefore) // 回包 rows=null 保持现值 (OPT-18), 不炸不洗
    expect(mod.ASSET_LOGS.some((l: { id: string }) => l.id === 'ALNEW1')).toBe(true) // 整键已重注
  })

  it('applyImport API 轨: 整单 csv 发 /asset/import, AS6 计数 {created, skipped} 取服务端返回 (落库以后端为准)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, undefined, {
      assetItems: dbItems,
      assetLogs: dbLogs,
      assetWarn: dbWarn,
      created: 1,
      skipped: 1,
    })
    await mod.ensureAssetBoot()
    const p = mod.parseImportCsv('资产编号,使用部门,名称,类别\nIMP-W1,总公司,显示器X,显示器')
    const out = await mod.applyImport(p, '资产编号,使用部门,名称,类别\nIMP-W1,总公司,显示器X,显示器')
    expect(calls.find((c) => c.url === '/api/asset/import')?.body).toEqual({ csv: '资产编号,使用部门,名称,类别\nIMP-W1,总公司,显示器X,显示器' })
    expect(out).toEqual({ created: 1, skipped: 1 })
  })

  it('saveAssetWarn API 轨: 整组提交打 /asset/warn, 吃回包 assetWarn 段重注', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, undefined, { assetWarn: [{ assetCat: 'TSJ', minQty: null }] })
    await mod.ensureAssetBoot()
    await mod.saveAssetWarn([{ assetCat: 'BJBDN', minQty: 5 }, { assetCat: 'TSJ', minQty: null }])
    expect(calls.find((c) => c.url === '/api/asset/warn')?.body).toEqual({ rows: [{ assetCat: 'BJBDN', minQty: 5 }, { assetCat: 'TSJ', minQty: null }] })
    expect(mod.ASSET_WARN).toEqual([{ assetCat: 'TSJ', minQty: null }]) // 服务端同步后的全量回包
  })

  it('kind 认不出的脏行归「盘点」(唯一不改状态的核对动作, acct dir 同款归一口径)', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(calls, { assetItems: { rows: dbItems }, assetLogs: { rows: [{ id: 'ALX', assetId: 'ZC-2026-001', kind: 99, who: '', at: '2026-10-01', note: null, by: 'x' }] } })
    await mod.ensureAssetBoot()
    expect(mod.ASSET_LOGS[0]?.kind).toBe('盘点')
  })
})
