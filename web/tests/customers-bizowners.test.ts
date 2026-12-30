// 客户域「商务负责人」数据层单测 (0924-01 · diff-R11 §1.4, F66)
// 钉的是这条链的四件事: ① nameList 的「数组优先、空则回落单值」读法 ② wire 三形态 (数组/逗号串/缺键) 都能进 Customer
// ③ 留痕: 商务负责人用顿号、简称补名称、对接人/联系电话 退出可写集后存量值不被抹掉 ④ 写载荷带 bizOwners + 首位单值
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  compactInvoices,
  CUSTOMERS,
  custShortDefault,
  invoiceBlank,
  rowToCustomer,
  saveCustomer,
  type Customer,
  type CustomerDraft,
} from '@/data/customers'
import { custBizOwners } from '@/biz/people'
import { nameList } from '@/utils/format'

const blankInv = { title: '', taxNo: '', tel: '', bank: '', acct: '', addr: '', mail: '' }

describe('nameList (数组优先, 空则回落单值)', () => {
  it('数组非空用数组, 顺带去空去重去空白', () => {
    expect(nameList([' 李强 ', '高明', '', '李强'])).toEqual(['李强', '高明'])
  })
  it('数组空/缺键回落单值; 两者都空则是空名单', () => {
    expect(nameList([], '王建国')).toEqual(['王建国'])
    expect(nameList(undefined, '王建国')).toEqual(['王建国'])
    expect(nameList(undefined, '  ')).toEqual([])
    expect(nameList(null, null)).toEqual([])
  })
  it('逗号串 wire 形态照收 (后端 F67 落库形状, 与 industry 同型)', () => {
    expect(nameList('李强,高明')).toEqual(['李强', '高明'])
    expect(nameList('李强, 高明 ,')).toEqual(['李强', '高明'])
  })
  it('custBizOwners 对 undefined 行安全', () => {
    expect(custBizOwners(undefined)).toEqual([])
    expect(custBizOwners({ bizOwners: ['林川'] })).toEqual(['林川'])
  })
})

describe('rowToCustomer 的 bizOwners 三形态', () => {
  const raw = { id: '9', code: 'T9', name: '单测客户', short: '单测', industry: '', status: '启用', invoices: [] }
  it('数组直接用', () => {
    expect(rowToCustomer({ ...raw, bizOwners: ['李强', '高明'] } as never).bizOwners).toEqual(['李强', '高明'])
  })
  it('逗号串 split 回数组', () => {
    expect(rowToCustomer({ ...raw, bizOwners: '李强,高明' } as never).bizOwners).toEqual(['李强', '高明'])
  })
  it('只有存量单值 bizOwner 时兜成一位 (F67 未落地前的后端行)', () => {
    expect(rowToCustomer({ ...raw, bizOwner: '王建国' } as never).bizOwners).toEqual(['王建国'])
  })
  it('两键都不发 = 空名单, 不是 undefined (视图直接 join 不吃 undefined)', () => {
    expect(rowToCustomer(raw as never).bizOwners).toEqual([])
  })
})

describe('rowToCustomer 的 contacts 映射', () => {
  const raw = { id: '9', code: 'T9', name: '单测客户', short: '单测', industry: '', status: '启用', invoices: [] }
  it('id/name 逐条映射; 缺键 = 空名单', () => {
    expect(rowToCustomer({ ...raw, contacts: [{ id: '9-1', name: '张三' }] } as never).contacts)
      .toEqual([{ id: '9-1', name: '张三' }])
    expect(rowToCustomer(raw as never).contacts).toEqual([])
  })
})

describe('开票信息「空条不算」与简称默认', () => {
  it('整条空白不算, 只有抬头也算填过', () => {
    expect(invoiceBlank(blankInv)).toBe(true)
    expect(invoiceBlank({ ...blankInv, title: '某公司' })).toBe(false)
    expect(compactInvoices([blankInv, { ...blankInv, taxNo: 'X' }, blankInv])).toHaveLength(1)
    expect(compactInvoices(undefined)).toEqual([])
  })
  it('简称不填默认为客户名称, 填了则 trim', () => {
    expect(custShortDefault('', ' 北京某某有限公司 ')).toBe('北京某某有限公司')
    expect(custShortDefault(' 某某 ', '北京某某有限公司')).toBe('某某')
    expect(custShortDefault('', '')).toBe('')
  })
})

/** 深拷贝快照 → 用例后整体还原 (mock 轨直接 mutate 共享数组) */
function snap(): Customer[] {
  return JSON.parse(JSON.stringify(CUSTOMERS)) as Customer[]
}
function restore(before: Customer[]): void {
  CUSTOMERS.splice(0, CUSTOMERS.length, ...before)
}

function draft(over: Partial<CustomerDraft> & { id?: string }): CustomerDraft {
  return {
    id: '',
    name: '单测·商务负责人客户',
    code: 'UT-BIZ',
    short: '',
    industry: ['电商'],
    bizOwners: [],
    contacts: [],
    status: '启用',
    note: '',
    invoices: [],
    ...over,
  }
}

describe('mock 轨保存: 留痕 / 存量值不抹 / 简称补名称', () => {
  let before: Customer[]
  beforeEach(() => { before = snap() })
  afterEach(() => restore(before))

  it('改商务负责人产一条顿号留痕 (与显示口径一致, 行业那条仍是逗号)', async () => {
    const target = CUSTOMERS.find((c) => c.id === '1')!
    target.bizOwners = ['王经理']
    target.logs = []
    await expect(saveCustomer(draft({
      id: '1',
      name: target.name,
      code: target.code,
      short: target.short,
      industry: [...target.industry],
      bizOwners: ['李强', '高明'],
    }))).resolves.toBeUndefined()
    expect(target.bizOwners).toEqual(['李强', '高明'])
    const log = target.logs!.find((l) => l.field === '商务负责人')
    expect(log).toMatchObject({ from: '王经理', to: '李强、高明' })
    // 行业没动 → 不该产留痕
    expect(target.logs!.some((l) => l.field === '行业')).toBe(false)
  })

  it('表单不再带 对接人/联系电话 → 存量值留在行上, 也不产留痕', async () => {
    const target = CUSTOMERS.find((c) => c.id === '1')!
    target.logs = []
    expect(target.contact).toBe('王经理')
    await saveCustomer(draft({ id: '1', name: target.name, code: target.code, short: target.short, industry: [...target.industry] }))
    expect(target.contact).toBe('王经理')
    expect(target.phone).toBe('13800005566')
    expect(target.logs!.length).toBe(0)
  })

  it('简称留空 → 落库补成客户名称; 新建行 bizOwners 落数组', async () => {
    await expect(saveCustomer(draft({ bizOwners: ['林川', '林川', ' 高明 '] }))).resolves.toBeUndefined()
    const created = CUSTOMERS.at(-1)!
    expect(created.short).toBe('单测·商务负责人客户')
    expect(created.bizOwners).toEqual(['林川', '高明'])
    expect(created.contact).toBe('')
  })

  it('对接人: trim/丢空/同名去重(first-wins), 存量 id 改名不换号, 新行发号, 未提交旧行移除', async () => {
    const target = CUSTOMERS.find((c) => c.id === '1')!
    target.contacts = [{ id: '1-1', name: '王经理' }, { id: '1-2', name: '旧人' }]
    await saveCustomer(draft({
      id: '1',
      name: target.name,
      code: target.code,
      short: target.short,
      industry: [...target.industry],
      contacts: [
        { id: '1-1', name: ' 王经理 ' },
        { id: '1-1', name: '王经理' },
        { id: '', name: ' 新人 ' },
        { id: '1-9', name: '  ' },
      ],
    }))
    expect(target.contacts).toEqual([
      { id: '1-1', name: '王经理' },
      { id: `CC-${CUSTOMERS.length}-1`, name: '新人' },
    ])
  })

  it('新建客户的对接人落 normalize 结果 (空 id 保持空, 由后端发号)', async () => {
    await saveCustomer(draft({ name: '单测·对接人客户', code: 'UT-CC', contacts: [{ id: '', name: ' 小张 ' }] }))
    expect(CUSTOMERS.at(-1)?.contacts).toEqual([{ id: '', name: '小张' }])
  })

  it('查重与改名的既有语义不动', async () => {
    await expect(saveCustomer(draft({ name: '字节跳动', code: 'UT-DUP' }))).rejects.toThrow('客户名称或代号已存在 —— 两者全局唯一')
  })
})

describe('API 轨写载荷 (F67 落地前后向兼容)', () => {
  const calls: Array<{ url: string, body?: unknown }> = []

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
    calls.length = 0
  })

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(bootstrapBiz: Record<string, unknown>): Promise<typeof import('@/data/customers')> {
    vi.stubGlobal('localStorage', {
      getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
      setItem: () => undefined,
      removeItem: () => undefined,
    })
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'customers')
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/customers')) {
        // 读端点壳 {rows, hiddenColumns} (B2 样板批, GET /api/customers 换水)
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows: [bootstrapBiz], hiddenColumns: {} } }) }
      }
      if (url.endsWith('/api/customer/save')) {
        const body = JSON.parse(String(init?.body)) as Record<string, unknown> & { id: string }
        // 回读行按 F67 的落库形状: 数组键回逗号串 (industry 同型先例), 读侧 split 回数组
        const data = {
          ...body,
          id: body.id || '91',
          createdAt: '2026-09-28 10:00:00',
          industry: Array.isArray(body.industry) ? body.industry.join(',') : body.industry,
          bizOwners: Array.isArray(body.bizOwners) ? body.bizOwners.join(',') : body.bizOwners,
        }
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) }
      }
      throw new Error(`未预置的 URL: ${url}`)
    }))
    const mod = await import('@/data/customers')
    await mod.ensureCustomersBoot()
    return mod
  }

  it('端点换水把逗号串读成数组', async () => {
    const mod = await importApiTrack({
      id: '9', code: 'T9', name: '单测客户', short: '单测', industry: '电商,游戏',
      bizOwners: '李强,高明', contact: '', phone: '', status: '启用', note: '', invoices: [],
    })
    expect(mod.CUSTOMERS).toHaveLength(1)
    expect(mod.CUSTOMERS[0].industry).toEqual(['电商', '游戏'])
    expect(mod.CUSTOMERS[0].bizOwners).toEqual(['李强', '高明'])
  })

  it('保存请求体带 bizOwners 数组 + 首位单值 bizOwner, 且不再有 contact/phone', async () => {
    const mod = await importApiTrack({
      id: '9', code: 'T9', name: '单测客户', short: '单测', industry: '',
      contact: '老对接人', phone: '123', status: '启用', note: '', invoices: [],
    })
    calls.length = 0
    await expect(mod.saveCustomer(draft({ id: '9', name: '单测客户', code: 'T9', short: '单测', bizOwners: ['李强', '高明'] }))).resolves.toBeUndefined()
    const body = calls.at(-1)?.body as Record<string, unknown>
    expect(body).toMatchObject({ id: '9', bizOwners: ['李强', '高明'], bizOwner: '李强' })
    expect('contact' in body).toBe(false)
    expect('phone' in body).toBe(false)
    // 回读行的逗号串再被 split 回数组 —— 与 F67 的落库形状对得上
    expect(mod.CUSTOMERS.find((c) => c.id === '9')?.bizOwners).toEqual(['李强', '高明'])
  })

  it('保存请求体带 contacts: 空 id 省略 (= 新增), 存量 id 原样保留', async () => {
    const mod = await importApiTrack({
      id: '9', code: 'T9', name: '单测客户', short: '单测', industry: '',
      contact: '', phone: '', status: '启用', note: '', invoices: [],
    })
    calls.length = 0
    await mod.saveCustomer(draft({
      id: '9', name: '单测客户', code: 'T9', short: '单测',
      contacts: [{ id: '9-1', name: '张三' }, { id: '', name: ' 李四 ' }],
    }))
    const body = calls.at(-1)?.body as Record<string, unknown>
    expect(body.contacts).toEqual([{ id: '9-1', name: '张三' }, { name: '李四' }])
  })
})
