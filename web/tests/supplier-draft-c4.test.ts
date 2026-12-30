// 丙4 · 抽屉保存草稿: localStorage 单源 + API 轨服务端副本 + 抽屉接线
// 钉四件事: ① mock 轨纯本地往返 (存/回填/清/脏数据拒收), 不发请求; ② API 轨同发
// /supplier/draft-save 且 body 走 saveBody 同一形状 (附件引用随行 = 已传即保留);
// ③ 抽屉源码扫描: 双钮两形态可用、回填轻提示、提交成功清草稿; ④ 后端跳格式闸的
// 集成断言在 server SupplierDraftTest (坏手机号可存/提交后清/SUP-0019), 本文件不重复。
// ⑤ B6b (2026-11-07) 读口: 本地无草稿时 data/supplierDraft.fetchSupplierDraft 向 GET /api/portal/draft
// 要服务端副本 (不带 id, 后端按会话 sid 定档), 请求体形状逆映射回抽屉草稿; 非本档 / 无草稿 / 读失败 = null。
// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  SUPPLIERS,
  draftFromSupplier,
  clearSupplierDraft,
  loadSupplierDraft,
  saveSupplier,
  saveSupplierDraft,
} from '@/data/suppliers'

const host = (): ReturnType<typeof draftFromSupplier> => draftFromSupplier(SUPPLIERS.find((s) => s.id === 'S-0030')!)

describe('草稿本地往返 (mock 轨, 不发请求)', () => {
  beforeEach(() => localStorage.clear())
  afterEach(() => localStorage.clear())

  it('存 → 读回同一份; 清 → 无', async () => {
    const d = host()
    d.scalars.name = '改了一半的名字'
    await saveSupplierDraft('S-0030', d)
    const back = loadSupplierDraft('S-0030')
    expect(back?.scalars.name).toBe('改了一半的名字')
    expect(back?.contacts).toEqual(d.contacts)
    clearSupplierDraft('S-0030')
    expect(loadSupplierDraft('S-0030')).toBeNull()
  })

  it('坏 JSON / 形状不对 → null (脏数据当没有, 不让恢复流炸抽屉)', () => {
    localStorage.setItem('oa-copy.sup-draft.S-0030', '{oops')
    expect(loadSupplierDraft('S-0030')).toBeNull()
    localStorage.setItem('oa-copy.sup-draft.S-0030', JSON.stringify({ foo: 1 }))
    expect(loadSupplierDraft('S-0030')).toBeNull()
  })

  it('mock 轨不发任何请求', async () => {
    const fetcher = vi.fn()
    vi.stubGlobal('fetch', fetcher)
    await saveSupplierDraft('S-0030', host())
    expect(fetcher).not.toHaveBeenCalled()
    vi.unstubAllGlobals()
  })

  it('数字型标量 (type=number 运行时值) 直改不炸: scalarDiffs 取值先转字符串', async () => {
    const d = host()
    // Vue 对 type="number" 的 v-model 自动写 JS number; Object.assign 模拟该运行时不查类型
    Object.assign(d.scalars, { capital: 300, people: 12 })
    const s = await saveSupplier('S-0030', d)
    expect(s.capital).toBe(300)
    expect(s.people).toBe(12)
  })
})

describe('API 轨服务端副本 (假 fetch)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
    localStorage.clear()
  })

  it('saveSupplierDraft 同发 /supplier/draft-save, body 走 saveBody 形状 (files 六/七组引用随行)', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    const calls: Array<{ url: string, body: Record<string, unknown> }> = []
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url: String(url), body: init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : {} })
      const data = String(url).endsWith('/api/suppliers')
        ? { rows: [SUPPLIERS.find((s) => s.id === 'S-0030')], hiddenColumns: {} }
        : SUPPLIERS.find((s) => s.id === 'S-0030')
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
    }))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    calls.length = 0
    const d = mod.draftFromSupplier(mod.SUPPLIERS.find((s) => s.id === 'S-0030')!)
    // 草稿带附件引用 (抽屉 buildDraft 两形态中供应商形态才带 files; 这里钉 saveBody 对 files 的透传)
    d.files = { bases: [{ name: 'draft-keep.png', size: 8 }] }
    await mod.saveSupplierDraft('S-0030', d)
    expect(calls).toHaveLength(1)
    expect(calls[0]!.url).toBe('/api/supplier/draft-save')
    expect(calls[0]!.body.id).toBe('S-0030')
    // saveBody 同形状: 草稿里带的附件组原样随行 (后端跳校验只存不重写主档)
    expect(calls[0]!.body.bases).toEqual([{ name: 'draft-keep.png', size: 8 }])
  })

  it('saveSupplierDraft 标量先去首尾空白再上送 (校验与上送同一份值)', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    const calls: Array<{ url: string, body: Record<string, unknown> }> = []
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url: String(url), body: init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : {} })
      const data = String(url).endsWith('/api/suppliers')
        ? { rows: [SUPPLIERS.find((s) => s.id === 'S-0030')], hiddenColumns: {} }
        : SUPPLIERS.find((s) => s.id === 'S-0030')
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
    }))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    calls.length = 0
    const d = mod.draftFromSupplier(mod.SUPPLIERS.find((s) => s.id === 'S-0030')!)
    // 企业档 usci/name 都是显式行; 前后各留空格 = 上送前必须 trim 掉
    d.scalars.usci = ' 91320481MAC4160121 '
    d.scalars.name = ' 新型建材企业 '
    await mod.saveSupplierDraft('S-0030', d)
    expect(calls).toHaveLength(1)
    expect(calls[0]!.url).toBe('/api/supplier/draft-save')
    expect(calls[0]!.body.usci).toBe('91320481MAC4160121')
    expect(calls[0]!.body.name).toBe('新型建材企业')
    // 本来就没有空白字符的既有值逐字不变
    expect(calls[0]!.body.type).toBe('企业')
  })

  it('数字型标量 (type=number 运行时值) 提交不炸: 数字化字段上送为真数字', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    const calls: Array<{ url: string, body: Record<string, unknown> }> = []
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url: String(url), body: init?.body ? JSON.parse(String(init.body)) as Record<string, unknown> : {} })
      const data = String(url).endsWith('/api/suppliers')
        ? { rows: [SUPPLIERS.find((s) => s.id === 'S-0030')], hiddenColumns: {} }
        : SUPPLIERS.find((s) => s.id === 'S-0030')
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
    }))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    calls.length = 0
    const d = mod.draftFromSupplier(mod.SUPPLIERS.find((s) => s.id === 'S-0030')!)
    // Vue 对 type="number" 的 v-model 自动写 JS number; Object.assign 模拟该运行时不查类型
    Object.assign(d.scalars, { capital: 300, people: 12 })
    await mod.submitChangeReq('S-0030', d)
    expect(calls).toHaveLength(1)
    expect(calls[0]!.url).toBe('/api/supplier/change-submit')
    expect(calls[0]!.body.capital).toBe(300)
    expect(calls[0]!.body.people).toBe(12)
  })
})

describe('B6b 读口: 本地无草稿时向服务端副本要 (假 fetch)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 后端 PortalDraftView 的 draft = /draft-save 请求体原样 (saveBody 形状: 布尔/数字是真类型, 附件组平铺) */
  const BODY = {
    id: 'S-0030', name: '换了电脑的草稿', type: '企业', overseas: false, capital: 300, people: 12,
    revShare: '25', legal: null, special: true,
    contacts: [{ name: '王五', title: '', phone: '13800001234', email: null, wechat: '', role: '主对接人', main: true }],
    accounts: [{ bank: '招商银行', bankNo: '308', acct: '6225000012345678', holder: '换了电脑的草稿', def: true }],
    bases: [{ name: 'site.png', size: '8', path: 'supplier/2026/11/site.png' }],
  }

  /** 假后端: /api/suppliers 回行集 (模块换水), /api/portal/draft 回给定 data; 记下所有 URL */
  async function withDraftApi(data: unknown, fail = false): Promise<{ mod: typeof import('@/data/supplierDraft'), urls: string[] }> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    const urls: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      urls.push(String(url))
      if (fail && String(url).includes('/portal/draft')) throw new TypeError('network down')
      const payload = String(url).endsWith('/api/suppliers') ? { rows: [], hiddenColumns: {} } : data
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: payload }) }
    }))
    return { mod: await import('@/data/supplierDraft'), urls }
  }

  it('本档有草稿: 不带 id 请求读口, 请求体形状逆映射回抽屉草稿 (标量转表单串, 空缺键不出现)', async () => {
    const { mod, urls } = await withDraftApi({ id: 'S-0030', draft: BODY })
    const d = await mod.fetchSupplierDraft('S-0030')
    expect(urls.filter((u) => u.includes('/portal/draft'))).toEqual(['/api/portal/draft'])
    expect(d?.scalars).toMatchObject({ name: '换了电脑的草稿', type: '企业', overseas: 'false', capital: '300', people: '12', revShare: '25', special: 'true' })
    // legal 为 null (隐藏行/未送键) 不进 scalars —— 抽屉叠在主档种子上, 不该把种子值抹成空串
    expect(d?.scalars).not.toHaveProperty('legal')
    expect(d?.contacts).toEqual([{ name: '王五', title: '', phone: '13800001234', email: '', wechat: '', role: '主对接人', main: true }])
    expect(d?.accounts).toEqual([{ bank: '招商银行', bankNo: '308', acct: '6225000012345678', holder: '换了电脑的草稿', def: true }])
    expect(d?.files?.bases).toEqual([{ name: 'site.png', size: 8, path: 'supplier/2026/11/site.png' }])
    expect(d?.files).not.toHaveProperty('licenseFiles')
  })

  it('非本档 (响应 id 与抽屉档案不符) / 无草稿 / 非供应商会话 → null', async () => {
    expect(await (await withDraftApi({ id: 'S-0031', draft: BODY })).mod.fetchSupplierDraft('S-0030')).toBeNull()
    expect(await (await withDraftApi({ id: 'S-0030', draft: null })).mod.fetchSupplierDraft('S-0030')).toBeNull()
    expect(await (await withDraftApi({ id: null, draft: null })).mod.fetchSupplierDraft('S-0030')).toBeNull()
  })

  it('读失败当没有 (增刊不打断抽屉); mock 轨不发请求', async () => {
    expect(await (await withDraftApi(null, true)).mod.fetchSupplierDraft('S-0030')).toBeNull()
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'mock')
    const fetcher = vi.fn()
    vi.stubGlobal('fetch', fetcher)
    const mod = await import('@/data/supplierDraft')
    expect(await mod.fetchSupplierDraft('S-0030')).toBeNull()
    expect(fetcher).not.toHaveBeenCalled()
  })
})

describe('抽屉接线 (源码扫描)', () => {
  const read = (rel: string): string => readFileSync(join(process.cwd(), rel), 'utf8')
  const drawer = read('src/components/SupplierChangeDrawer.vue')
  const layer = read('src/data/suppliers.ts')

  it('双钮两形态可用: 保存草稿钮在 footer 且不吃 isSupplier 分支; 回填轻提示在挂载段', () => {
    expect(drawer).toContain("'保存草稿'")
    expect(drawer).toContain('已恢复未提交的草稿')
    expect(drawer).toContain('loadSupplierDraft(s.id)')
    expect(drawer).toContain('草稿已保存，下次打开自动恢复')
  })

  it('提交成功清草稿: clearSupplierDraft 挂在 saveEdit 成功路径 (submit 与直改两路共用)', () => {
    expect(drawer).toMatch(/clearSupplierDraft\(s\.id\)/)
    // 顺序钉住: 清草稿在 emit('close') 之前 —— 关了抽屉就没机会清了
    expect(drawer.indexOf('clearSupplierDraft(s.id)')).toBeLessThan(drawer.indexOf("emit('close')"))
  })

  it('数据层三层齐全: save(不校验)/load(形状判别)/clear', () => {
    expect(layer).toContain('export async function saveSupplierDraft')
    expect(layer).toContain('export function loadSupplierDraft')
    expect(layer).toContain('export function clearSupplierDraft')
    expect(layer).toContain('/supplier/draft-save')
  })

  it('B6b 回填顺序: 本地优先, 本地没有且是供应商形态才读服务端副本; 读口调用只住数据层', () => {
    const local = drawer.indexOf('const saved = loadSupplierDraft(s.id)')
    const remote = drawer.indexOf('fetchSupplierDraft(s.id)')
    expect(local).toBeGreaterThan(-1)
    expect(remote).toBeGreaterThan(local)
    expect(drawer.slice(local, remote)).toContain('} else if (isSupplier) {')
    // 组件不直连端点 (协调口径: 读端点调用落 data 层)
    expect(drawer).not.toContain('/portal/draft')
    expect(read('src/data/supplierDraft.ts')).toContain("'/portal/draft'")
  })
})
