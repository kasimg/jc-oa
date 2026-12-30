// 供应商域双轨接线单测 (契约 docs/api-contracts/suppliers.md §2/§3)
// ① mock 轨 ('mock' 显式): 6 个写函数只改内存 (reactive 数组原地 mutate + 校验/留痕文案与原视图逐字一致), 零网络
// ② API 轨: vi.stubEnv 换轨 + 假 fetch, 验读端点壳换水 (B8b)、写端点响应行重注与 envelope 错误码上抛
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  FIELD_LABELS,
  FORM_ROWS,
  INVITE_NAME_MSG,
  SUPPLIERS,
  SUP_API_ON,
  inviteSupplier,
  resendInvite,
  reviewChangeReq,
  saveSupplier,
  submitChangeReq,
  toggleSupplierStatus,
  type SupEditDraft,
  type Supplier,
} from '@/data/suppliers'
import { SUPPLIER_STATES } from '@/biz/state-texts.gen'

/** 从现档抄一份全量标量 (F105 后 25 键) 的表单字符串值 (布尔 'true'/'false', 数字十进制串) */
function scalarsOf(s: Supplier): Record<string, string> {
  const d: Record<string, string> = {}
  for (const row of FORM_ROWS) {
    const raw = s[row.k]
    d[row.k as string] = typeof raw === 'boolean' ? String(raw) : String(raw ?? '')
  }
  return d
}

/** 日志是 push 追加: 记长度 → 断言 at(-1) → 截断还原 */
function truncateLogs(s: Supplier, before: number): void {
  s.logs.splice(before)
}

describe('suppliers 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, 且 SUPPLIERS 仍是 mock 种子行", () => {
    expect(SUP_API_ON).toBe(false)
    expect(SUPPLIERS.length).toBeGreaterThanOrEqual(12)
    expect(SUPPLIERS.some((s) => s.id === 'S-0001')).toBe(true)
  })

  it('inviteSupplier: 空名/重名校验文案逐字 + 建号 S-0031/s0031 + 邀约链接不含口令', async () => {
    // F107 改的是这一句措辞: SRC SupplierInvite.vue:36 用「供应商名称必填」，与本域其它必填句
    // (「这家供应商已经在系统里了」)同一种「X 必填」句式；旧断言把自拟文案钉成了契约 (F105 先例)
    await expect(inviteSupplier('  ')).rejects.toThrow(INVITE_NAME_MSG)
    await expect(inviteSupplier('数点科技有限公司')).rejects.toThrow('这家供应商已经在系统里了')

    const before = SUPPLIERS.length
    const res = await inviteSupplier('测试邀约供应商甲')
    expect(res.id).toBe('S-0031')
    expect(res.account).toBe('s0031')
    expect(res.url).toMatch(/^http:\/\/localhost:5175\/invite\//)
    expect(SUPPLIERS.length).toBe(before + 1)
    const row = SUPPLIERS.find((s) => s.id === 'S-0031')!
    expect(row.status).toBe('待供应商完善')
    expect(row.contacts).toEqual([])
    expect(row.logs[0]).toMatchObject({ who: '管理员', field: '创建', from: '—', to: '邀约建号(s0031)' })
    SUPPLIERS.splice(before) // 清理本用例建行
  })

  it('saveSupplier: 企业必填校验 + 标量落值 + 逐字段留痕 (who=管理员)', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S-0001')!
    const logsBefore = s.logs.length
    const base = scalarsOf(s)

    await expect(saveSupplier('S-0001', { scalars: { ...base, name: ' ' }, contacts: [], accounts: [] }))
      .rejects.toThrow('供应商名称必填')
    // 「必填」只对**把已有值清空**较真 (SRC checkSupplier 原注释：历史主档缺几项不该挡住改电话)
    await expect(saveSupplier('S-0001', { scalars: { ...base, legal: '' }, contacts: [], accounts: [] }))
      .rejects.toThrow('法人姓名原来有值，不能清空')

    await saveSupplier('S-0001', { scalars: { ...base, taxRate: '9%' }, contacts: s.contacts, accounts: s.accounts })
    expect(s.taxRate).toBe('9%')
    expect(s.logs.at(-1)).toMatchObject({ who: '管理员', field: '开票税点', from: '6%', to: '9%' })
    // 未改动的标量不留痕
    expect(s.logs.length).toBe(logsBefore + 1)
    s.taxRate = '6%'
    truncateLogs(s, logsBefore)
  })

  it('submitChangeReq: 联系人规则校验 + fields diff (标量/联系人/收款账户) + 无改动拦截', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S-0030')!
    const logsBefore = s.logs.length
    const reqsBefore = s.changeReqs.length
    const base = scalarsOf(s)
    const contactsCopy = JSON.parse(JSON.stringify(s.contacts)) as typeof s.contacts
    const draft: SupEditDraft = {
      scalars: { ...base, taxRate: '9%' },
      contacts: contactsCopy.map((c, i) => (i === 0 ? { ...c, title: '经理' } : { ...c })),
      accounts: JSON.parse(JSON.stringify(s.accounts)) as typeof s.accounts,
    }

    await expect(submitChangeReq('S-0030', { ...draft, contacts: [] }))
      .rejects.toThrow('至少需要 2 位联系人')
    const noChange: SupEditDraft = {
      scalars: scalarsOf(s),
      contacts: JSON.parse(JSON.stringify(s.contacts)) as typeof s.contacts,
      accounts: JSON.parse(JSON.stringify(s.accounts)) as typeof s.accounts,
    }
    await expect(submitChangeReq('S-0030', noChange)).rejects.toThrow('没有需要提交的改动')

    await submitChangeReq('S-0030', draft)
    expect(s.changeReqs.length).toBe(reqsBefore + 1)
    const req = s.changeReqs.at(-1)!
    expect(req.state).toBe('待商务确认')
    expect(req.by).toBe(s.name)
    expect(req.id).toMatch(/^SR/)
    // EP1 (2026-10-16): 联系人逐字段 diff —— 只改职务 (条数不变) 出逐字段行, 不再是「2 位→2 位」
    expect(req.fields).toEqual([
      { k: 'taxRate', label: '开票税点', from: '6%', to: '9%' },
      { k: 'contacts.13900000030.title', label: '联系人 · [UI测试]联系人甲 · 职务', from: '—', to: '经理' },
    ])
    // 主档不被改动
    expect(s.taxRate).toBe('6%')
    expect(logsBefore).toBe(s.logs.length)
    s.changeReqs.splice(reqsBefore)
  })

  it('submitChangeReq: 联系人换号 = 删旧号+增新号两行, 增/删各出一行汇总 (EP1 三规则)', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S-0030')!
    const reqsBefore = s.changeReqs.length
    const contacts = JSON.parse(JSON.stringify(s.contacts)) as typeof s.contacts
    // 乙换手机号: 同一姓名/角色挂到新号下 (phone 是身份键, 不做内容 diff)
    contacts[1].phone = '13900000099'
    await submitChangeReq('S-0030', {
      scalars: scalarsOf(s), contacts, accounts: JSON.parse(JSON.stringify(s.accounts)),
    })
    expect(s.changeReqs.at(-1)!.fields).toEqual([
      { k: 'contacts.13900000099', label: '联系人 · [UI测试]联系人乙', from: '—',
        to: '[UI测试]联系人乙 13900000099 · 备用对接人' },
      { k: 'contacts.13900000031', label: '联系人 · [UI测试]联系人乙', from: '[UI测试]联系人乙 13900000031 · 备用对接人',
        to: '—' },
    ])
    s.changeReqs.splice(reqsBefore)
  })

  it('壳档首填 (BP2 B 案): 恒补开闸状态行(标量之后) + 仅状态行纯空单拒(BP1 口径) + 确认置启用', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S-0030')!
    const statusBefore = s.status
    s.status = SUPPLIER_STATES.pending // 借启用档模拟邀约壳档 (S-0025 无联系人, 过不了首填必填)
    try {
      const base = scalarsOf(s)
      const contacts = JSON.parse(JSON.stringify(s.contacts)) as typeof s.contacts
      const accounts = JSON.parse(JSON.stringify(s.accounts)) as typeof s.accounts
      // 摘掉状态行后无业务字段 = 纯空单, BP1 口径照拒 (激活不建单后壳档建不出空单)
      const reqsBefore = s.changeReqs.length
      await expect(submitChangeReq(s.id, { scalars: base, contacts, accounts }))
        .rejects.toThrow('没有需要提交的改动')
      expect(s.changeReqs).toHaveLength(reqsBefore)
      // 首填单: 状态行紧跟标量之后 (与后端 diff 顺序同构), 词取 SUPPLIER_STATES 不写死
      await submitChangeReq(s.id, { scalars: { ...base, taxRate: '9%' }, contacts, accounts })
      const req = s.changeReqs.at(-1)!
      expect(req.fields.map((f) => f.k)).toEqual(['taxRate', 'status'])
      expect(req.fields[1]).toEqual({
        k: 'status', label: FIELD_LABELS.status,
        from: SUPPLIER_STATES.pending, to: SUPPLIER_STATES.active,
      })
      // 确认 → writeField 把 status 落到启用 (对齐后端 applyPayload 确认壳档置启用), 门户待完善横幅随之消失
      const logsBefore = s.logs.length
      await reviewChangeReq(s.id, req.id, 'confirm')
      expect(s.status).toBe(SUPPLIER_STATES.active)
      expect(s.logs.slice(logsBefore)).toContainEqual(expect.objectContaining({
        field: FIELD_LABELS.status, from: SUPPLIER_STATES.pending, to: SUPPLIER_STATES.active,
      }))
      s.changeReqs.pop()
      s.logs.splice(logsBefore)
      s.taxRate = '6%'
    } finally {
      s.status = statusBefore
    }
  })

  it('reviewChangeReq: confirm 写主档+逐字段留痕+req 已生效; reject 留痕已驳回', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S-0002')!
    const logsBefore = s.logs.length
    const reqsBefore = s.changeReqs.length
    const taxBefore = s.taxRate
    s.changeReqs.push(
      { id: 'SRzz000001', at: '2026-09-22 10:00:00', by: 'kasim', state: '待商务确认', fields: [{ k: 'taxRate', label: '开票税点', from: '9%', to: '6%' }] },
      { id: 'SRzz000002', at: '2026-09-22 10:01:00', by: 'kasim', state: '待商务确认', fields: [{ k: 'revShare', label: '近一年合作收入占比', from: '9', to: '12' }] },
    )

    await reviewChangeReq(s.id, 'SRzz000001', 'confirm')
    expect(s.taxRate).toBe('6%')
    expect(s.logs.at(-1)).toMatchObject({ who: '管理员', field: '开票税点', from: '9%', to: '6%' })
    expect(s.changeReqs.find((q) => q.id === 'SRzz000001')?.state).toBe('已生效')

    // F106 起 reject 没有原因直接抛（旧断言把「可以不写原因」钉成了契约，改的是这条而不是把校验改回去）
    await reviewChangeReq(s.id, 'SRzz000002', 'reject', '占比口径要和合同一致')
    expect(s.revShare).toBe('9') // 驳回不落主档
    expect(s.logs.at(-1)).toMatchObject({ field: '变更申请', from: '待商务确认', to: '已驳回 (SRzz000002) · 原因：占比口径要和合同一致' })
    expect(s.changeReqs.find((q) => q.id === 'SRzz000002')?.rejectNote).toBe('占比口径要和合同一致')

    s.taxRate = taxBefore
    s.changeReqs.splice(reqsBefore)
    truncateLogs(s, logsBefore)
  })

  it('toggleSupplierStatus: 启用↔停用 + 状态留痕', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S002')!
    const logsBefore = s.logs.length
    await toggleSupplierStatus(s.id)
    expect(s.status).toBe('停用')
    expect(s.logs.at(-1)).toMatchObject({ who: '管理员', field: '状态', from: '启用', to: '停用' })
    await toggleSupplierStatus(s.id)
    expect(s.status).toBe('启用')
    truncateLogs(s, logsBefore)
  })

  it('resendInvite: 新链接 + 留痕「作废旧链接，生成一次性 token 新链接」+ account 回填', async () => {
    const s = SUPPLIERS.find((x) => x.id === 'S-0025')!
    const logsBefore = s.logs.length
    const res = await resendInvite(s.id)
    expect(res.id).toBe('S-0025')
    expect(res.account).toBe('s0025')
    expect(res.url).toMatch(/^http:\/\/localhost:5175\/invite\//)
    expect(s.logs.at(-1)).toMatchObject({ who: '管理员', field: '重发邀请', from: '—', to: '作废旧链接，生成一次性 token 新链接' })
    truncateLogs(s, logsBefore)
  })

  it('mock 轨全程零网络', () => {
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('suppliers 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  /** 假后端行: 契约 §1 聚合形状 (S-0001 同源) */
  const apiRow = (): Supplier => ({
    id: 'S-0001',
    name: '数点科技有限公司',
    status: '启用',
    type: '企业',
    cat: '标注团队',
    overseas: false,
    legal: '肥嘟嘟',
    regAddr: '的风格梵蒂冈电饭锅的',
    addrDetail: '的风格梵蒂冈电饭锅地方',
    capital: 555,
    foundedAt: '2020-01-06',
    firstCoop: '2026-09-03',
    lastRevenue: 222,
    revShare: '20',
    people: 2,
    usci: '564564565464564564',
    licenseExp: '2026-09-02',
    special: true,
    taxRate: '6%',
    agreement: true,
    credit: '1',
    agreementNo: '5464565',
    agreementSignedOn: '',
    legalIdNo: '440300199001010024',
    legalIdExp: '',
    idType: '身份证',
    idNo: '440300199001010024',
    idExp: '2026-09-25',
    creditExp: '2026-09-26',
    tags: [],
    // 手机号取合规值：F105 起「联系人手机号要填 11 位」在两条轨的 change-submit 前都要过，
    // 而本用例钉的是请求体形状与重读回灌，不是脏数据兜底（脏数组兜底见上面 sparse 那一段）
    contacts: [
      { name: '护甲', title: '', phone: '13900000001', email: '', wechat: '', role: '主对接人', main: true },
      { name: '规划局和', title: '', phone: '13900000002', email: '', wechat: '', role: '备用对接人', main: false },
    ],
    accounts: [{ bank: '刚刚好结核杆菌', bankNo: '564564560013', acct: '4564645654', holder: '规范化鼓风机', def: true }],
    bases: [],
    licenseFiles: [],
    legalIdFrontFiles: [],
    legalIdBackFiles: [],
    creditFiles: [],
    taxFiles: [],
    otherFiles: [],
    exp: [],
    changeReqs: [],
    logs: [{ at: '2026-09-17 10:12:01', who: '沈枭雄', field: '创建', from: '—', to: '新增供应商' }],
    createdAt: '2026-09-17 10:12:01',
  })

  function fakeFetch(calls: Array<{ url: string; body?: unknown }>): ReturnType<typeof vi.fn> {
    const envelope = <T>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/suppliers')) {
        // 行包数组键缺省 → 验 normalizeRow 兜底 (B8b 端点壳 {rows, hiddenColumns})
        const sparse = { ...apiRow(), changeReqs: undefined, taxFiles: undefined }
        return envelope({ rows: [sparse], hiddenColumns: {} })
      }
      if (url.endsWith('/api/supplier/invite')) {
        return envelope({ id: 'S-0031', url: 'http://localhost:5175/invite/tok123abc', token: 'tok123abc', expiresAt: '2026-09-29 10:00:00', account: 's0031' })
      }
      if (url.endsWith('/api/supplier/resend-invite')) {
        return envelope({ id: 'S-0001', url: 'http://localhost:5175/invite/tokresend9', token: 'tokresend9', expiresAt: '2026-09-29 10:00:00', account: 's0001' })
      }
      if (url.endsWith('/api/supplier/save')) {
        return envelope({ ...apiRow(), taxRate: '9%' })
      }
      if (url.endsWith('/api/supplier/change-submit')) {
        const row = apiRow()
        row.changeReqs = [{ id: 'SRt000002', at: '2026-09-22 10:00:00', by: '数点科技有限公司', state: '待商务确认', fields: [{ k: 'taxRate', label: '开票税点', from: '6%', to: '7%' }] }]
        return envelope(row)
      }
      if (url.endsWith('/api/supplier/change-review')) {
        const row = apiRow()
        row.changeReqs = [{ id: 'SRt000002', at: '2026-09-22 10:00:00', by: '数点科技有限公司', state: '已生效', fields: [{ k: 'taxRate', label: '开票税点', from: '6%', to: '7%' }] }]
        row.taxRate = '7%'
        row.logs.push({ at: '2026-09-22 10:00:00', who: '管理员', field: '开票税点', from: '6%', to: '7%' })
        return envelope(row)
      }
      if (url.endsWith('/api/supplier/toggle')) {
        const body = JSON.parse(String(init?.body)) as { id: string }
        if (body.id === 'nope') {
          return { ok: true, json: async () => ({ code: 'SUP-0002', message: '供应商不存在或已删除', data: null }) }
        }
        return envelope({ ...apiRow(), status: '停用' })
      }
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(calls: Array<{ url: string; body?: unknown }>): Promise<typeof import('@/data/suppliers')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    vi.stubGlobal('fetch', fakeFetch(calls))
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot()
    return mod
  }

  it('读端点换水: mock 行清空替成后端行包, 缺省数组键兜底为 []', async () => {
    const mod = await importApiTrack([])
    expect(mod.SUP_API_ON).toBe(true)
    expect(mod.SUPPLIERS).toHaveLength(1)
    expect(mod.SUPPLIERS[0]?.id).toBe('S-0001')
    expect(mod.SUPPLIERS[0]?.changeReqs).toEqual([])
    expect(mod.SUPPLIERS[0]?.taxFiles).toEqual([])
    expect(mod.SUPPLIERS[0]?.logs).toHaveLength(1)
  })

  it('inviteSupplier: data 为邀约结果对象 + 本地合成待完善占位行', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    const res = await mod.inviteSupplier('测试邀约供应商乙')
    expect(res).toMatchObject({ id: 'S-0031', account: 's0031', token: 'tok123abc' })
    expect(calls.at(-1)).toEqual({ url: '/api/supplier/invite', body: { name: '测试邀约供应商乙' } })
    expect(mod.SUPPLIERS).toHaveLength(2)
    const placeholder = mod.SUPPLIERS.find((s: Supplier) => s.id === 'S-0031')
    expect(placeholder?.status).toBe('待供应商完善')
  })

  it('save/resend: 请求体形状(标量类型转换+contacts/accounts 全量) + 响应行重注', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    const cur = mod.SUPPLIERS[0]!

    const scalars = scalarsOf(cur)
    scalars.taxRate = '9%'
    const row = await mod.saveSupplier(cur.id, { scalars, contacts: cur.contacts, accounts: cur.accounts })
    expect(row.taxRate).toBe('9%')
    expect(mod.SUPPLIERS[0]?.taxRate).toBe('9%') // 重读行已 splice 重注
    expect(calls.at(-1)).toEqual({
      url: '/api/supplier/save',
      body: expect.objectContaining({
        id: 'S-0001',
        taxRate: '9%',
        capital: 555, // 数字串已转 number
        special: true, // 布尔串已转 boolean
        contacts: cur.contacts,
        accounts: cur.accounts,
      }),
    })

    const res = await mod.resendInvite(cur.id)
    expect(res.url).toBe('http://localhost:5175/invite/tokresend9')
    expect(calls.at(-1)).toEqual({ url: '/api/supplier/resend-invite', body: { id: 'S-0001' } })
  })

  it('change-submit → change-review: req 状态随重读行回灌 + 请求体 id/req/action/reason', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    const cur = mod.SUPPLIERS[0]!

    const draft: SupEditDraft = { scalars: scalarsOf(cur), contacts: cur.contacts, accounts: cur.accounts }
    draft.scalars.taxRate = '9%'
    await mod.submitChangeReq(cur.id, draft)
    expect(mod.SUPPLIERS[0]?.changeReqs[0]?.state).toBe('待商务确认')
    expect(calls.at(-1)?.url).toBe('/api/supplier/change-submit')

    await mod.reviewChangeReq(cur.id, 'SRt000002', 'confirm')
    const reloaded = mod.SUPPLIERS[0]!
    expect(reloaded.taxRate).toBe('7%')
    expect(reloaded.changeReqs[0]?.state).toBe('已生效')
    // 线上键是 req（后端 @NotBlank String req）；曾写成 code ⇒ 真库链 100% COMMON-0001，F104 写链实测抓出来的
    // reason (F106): confirm 也带这一键（空串），后端只在 reject 判必填、confirm 分支不写 note 列
    expect(calls.at(-1)).toEqual({ url: '/api/supplier/change-review', body: { id: 'S-0001', req: 'SRt000002', action: 'confirm', reason: '' } })
  })

  it('toggle: 错误码 SUP-0002 上抛不重注; 成功回停用行', async () => {
    const calls: Array<{ url: string; body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0

    await expect(mod.toggleSupplierStatus('nope')).rejects.toThrow('供应商不存在或已删除')
    expect(mod.SUPPLIERS[0]?.status).toBe('启用')

    await mod.toggleSupplierStatus('S-0001')
    expect(mod.SUPPLIERS[0]?.status).toBe('停用')
    expect(calls.at(-1)).toEqual({ url: '/api/supplier/toggle', body: { id: 'S-0001' } })
  })

  it('预取失败后挂域级错误+数组保持空, 重试落位 (L23)', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'sup')
    vi.stubGlobal('fetch', vi.fn(async () => {
      throw new Error('network down')
    }))
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
    const mod = await import('@/data/suppliers')
    await mod.ensureSuppliersBoot() // 失败不回落种子, 域级错误挂 BOOT_ERRORS (L23 显式警示)
    expect(warn).toHaveBeenCalled()
    const { BOOT_ERRORS } = await import('@/data/helpers') // 同一模块实例 (resetModules 后)
    expect(BOOT_ERRORS['suppliers']).toContain('连不上服务器') // http 层折的人话, 域级错误挂出 (DataLoadBanner 消费)
    expect(mod.SUPPLIERS).toHaveLength(0) // 真轨初始空, 失败不回落种子 (L23)

    // 换上可用的 fetch 再兜一次 → 换水成功
    const calls: Array<{ url: string }> = []
    vi.stubGlobal('fetch', fakeFetch(calls as Array<{ url: string; body?: unknown }>))
    await mod.ensureSuppliersBoot()
    expect(mod.SUPPLIERS).toHaveLength(1)
    expect(BOOT_ERRORS['suppliers']).toBeUndefined() // 落位清错误 (警示条消失)
    warn.mockRestore()
  })
})
