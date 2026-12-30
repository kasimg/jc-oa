// OPT-20 (质量对比 §2.3「本地置态+换水收敛 5 处无收敛测试」条): 收敛语义钉子
// 「本地置态 + 刷新换水收敛」是本仓 API 轨写路径的既有模式 —— 端点无行回读 / 无端点时先本地置态,
// 页面刷新后整表 bootstrap 换水、以后端权威为准。本文件用跨模块实例(=模拟刷新)钉住三面:
// ① 置态立即可见(等待换水窗口内 UI 一致);
// ② 置态口径 ≡ 后端持久化口径(mark-paid, 刷新后不闪变);
// ③ 无端点的置态不伪装持久化 —— 发布即重拉收敛
//    (publishNotice 缺陷 1 修正: API 轨发布成功后重拉 GET /api/messages 换水, 首行即后端真实 id,
//     不再本地造假 id 行 → 假 id 发 /msg/read 打 MSG-0002 的根因已除;
//    setBillPayNote 已随上线线 L09 接真 → 改钉「写即落库」形态;
//    markRead 的单条端点已随上线线 L08 补齐 → 改钉「写即落库」形态, 见末段;
//    generateBillsFor·approveBill 已随上线线 L12 接真 → 同改「写即落库」形态)
// 注意: 本文件不静态 import 任何 data 模块(顶层静态 import 会以全实 API 档自发预取), 全走动态 import。
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { SettleBill } from '@/data/settles'
import type { Msg } from '@/data/messages'

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

const envelope = <T,>(data: T): { ok: boolean, json: () => Promise<{ code: string, message: string, data: T }> } => ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })

// —— settle 域权威行 fixture (形状对齐 B6 三读端点行) ——
const applyRow = (over: Record<string, unknown> = {}): {
  id: string, at: string, pm: string, sup: string, proj: string, month: string, payMonth: string,
  payer: string, way: string, state: string, ver: number, note: string,
  steps: Array<{ node: string, ok: boolean, who: string, role: string, at: string, note: string }>,
  lines: Array<{ type: string, unit: string, stage: string, qty: number, price: number, amount: number, bonus: number, note: string }>,
} => ({
  id: 'SA-2608-006', at: '2026-08-31 17:50', pm: '管理员', sup: 'S001', proj: 'PMU446KKY',
  month: '2026-08', payMonth: '2026-09', payer: '镇江嘉创', way: '月中（15日）全付',
  state: '待商务审批', ver: 1, note: '',
  steps: [{ node: 'PM 提交', ok: true, who: '管理员', role: '项目经理', at: '2026-08-31 17:50', note: '' }],
  lines: [{ type: '语音转写', unit: '条', stage: '标注', qty: 100, price: 10, amount: 1000, bonus: 0, note: '' }],
  ...over,
})
const billRow = (over: Partial<SettleBill> = {}): SettleBill => ({
  id: 'SB-2608-S001', sup: 'S001', payer: '镇江嘉创', month: '2026-08', payMonth: '2026-08',
  amount: 1000, bonus: 0, state: '待财务审批', mid: 0, end: 0,
  bank: '工商银行成都分行', acct: '4402****9981', applies: ['SA-2608-006'], released: [],
  genAt: '2026-09-22', genBy: '张云', batchNote: '',
  payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '', periods: ['2026-08'],
  supplement: false, ver: 1, rejectNote: '', rounds: [],
  stampFiles: [], invFiles: [],
  logs: [{ at: '2026-09-22 10:00', act: '发起结算单', who: '张云', detail: '聚合 1 张已结算申请，待财务审批' }],
  ...over,
})
const urgeRow = (): Record<string, unknown> => ({ pm: '管理员', month: '2026-09', by: '管理员', at: '2026-09-22 10:00', channel: '站内消息 / 企业微信', text: '还有 1 张结算申请未完成' })

/** 进入一个 settle 域 API 轨实例; tables 由调用方给 —— 两个实例给不同权威形状 = 模拟「置态 → 刷新」两幕。
 *  每次响应深拷贝: 真 bootstrap 是独立响应, 实例 1 的本地 mutate 不得泄漏进实例 2 的「权威」 */
async function importSettleTrack(tables: Record<string, unknown>, extra?: (url: string, body?: unknown) => unknown): Promise<typeof import('@/data/settles')> {
  stubSession()
  vi.resetModules()
  vi.stubEnv('VITE_API_DOMAINS', 'settle')
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
    // B6 三读端点壳: URL 尾段即 tables 键名, rows=深拷贝权威行
    const name = (['settleApplies', 'settleBills', 'urgeLogs'] as const).find((k) => url.endsWith(`/api/${k}`))
    if (name) {
      const rows = JSON.parse(JSON.stringify(tables[name] ?? [])) as unknown[]
      return envelope({ rows, hiddenColumns: {} })
    }
    return extra?.(url, init?.body ? JSON.parse(String(init.body)) : undefined) ?? envelope({})
  }))
  const settles = await import('@/data/settles')
  await settles.ensureSettlesBoot()
  return settles
}

/** 进入一个 msg 域 API 轨实例 (同上两幕法); init 带回给断言方核对写请求体 */
async function importMsgTrack(messages: Msg[], extra?: (url: string) => unknown): Promise<typeof import('@/data/messages')> {
  stubSession()
  vi.resetModules()
  vi.stubEnv('VITE_API_DOMAINS', 'msg')
  vi.stubGlobal('fetch', vi.fn(async (url: string, init?: { body?: string }) => {
    void init
    // B8b 读端点壳: messages 走 GET /api/messages (bootstrap 轨退役)
    if (url.endsWith('/api/messages')) return envelope({ rows: JSON.parse(JSON.stringify(messages)), hiddenColumns: {} })
    return extra?.(url) ?? envelope({})
  }))
  const msgs = await import('@/data/messages')
  await msgs.ensureMsgsBoot()
  return msgs
}

const msgRow = (over: Partial<Msg> = {}): Msg => ({
  id: 51, type: 'notice_broadcast', title: '后端公告', body: '正文', link: '',
  to: ['管理员'], at: '2026-09-27 10:00', createdAt: '2026-09-27 10:00:00', read: false,
  ...over,
})

describe('markPaid: 置态立即可见 + 刷新收敛为后端口径', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.restoreAllMocks()
  })

  it('实例 1 本地置「支付成功」立即可见; 实例 2(刷新) 后端已持久化同形状 → 不闪变', async () => {
    // 实例 1: 后端当前权威 = 待付款 (付款待办行)
    const mod = await importSettleTrack({
      settleApplies: [applyRow()],
      settleBills: [billRow({ state: '待付款' })],
      urgeLogs: [urgeRow()],
    }, (url) => (url.endsWith('/api/settle/mark-paid') ? envelope({ updated: 1 }) : envelope({})))
    const b = mod.SETTLE_BILLS[0]!
    await mod.markPaid([b.id], '9 月网银批次')
    expect(b.state).toBe('支付成功') // 置态立即可见 (响应只有 {updated:n}, 等待换水窗口内 UI 一致)
    expect(b.costNode).toBe('E2-4')
    expect(b.costAt).not.toBe('')
    expect(b.payNoteLogs.at(-1)).toMatchObject({ from: '—', to: '9 月网银批次' })
    expect(mod.SETTLE_APPLIES[0]!.steps).toHaveLength(1) // 0924-01: 付款进度不写回申请链(申请侧只有五节点), 明细那一格由 payNodeText 现算

    // 实例 2 = 刷新: 后端已持久化, bootstrap 读出的就是落库后的形状 → 前端口径与之一致
    const mod2 = await importSettleTrack({
      settleApplies: [applyRow()],
      settleBills: [billRow({ state: '支付成功', costAt: '2026-09-27', costNode: 'E2-4' })],
      urgeLogs: [urgeRow()],
    })
    const b2 = mod2.SETTLE_BILLS[0]!
    expect(b2.state).toBe('支付成功')
    expect(b2.costNode).toBe('E2-4')
    expect(b2.costAt).toBe('2026-09-27')
    expect(mod2.SETTLE_APPLIES[0]!.steps).toHaveLength(1)
  })
})

describe('setBillPayNote: L09 付款备注接真 —— 写即落库, 不再依赖刷新收敛', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.restoreAllMocks()
  })

  it('API 轨 PATCH /settle/bill-paynote 后回读行重注; 同值短路零请求; 失败上抛不置态', async () => {
    const tables = {
      settleApplies: [applyRow()],
      settleBills: [billRow({ state: '待付款' })],
      urgeLogs: [urgeRow()],
    }
    const okPaynote = (body: { note?: string }): ReturnType<typeof envelope> => {
      const row = billRow({ state: '待付款', payNote: (body.note ?? '').trim(),
        payNoteLogs: [{ at: '2026-10-03 08:00', who: '管理员', from: '—', to: (body.note ?? '').trim() || '—' }] })
      return envelope(row)
    }
    const mod = await importSettleTrack(tables, (url, body) =>
      url.endsWith('/api/settle/bill-paynote') ? okPaynote((body ?? {}) as { note?: string }) : undefined)
    const b = mod.SETTLE_BILLS[0]!
    await mod.setBillPayNote(b, '网银备注 · 月中批')
    const row = mod.SETTLE_BILLS[0]! // 回读行整行 splice 重注 (引用已换新, 须重取下标)
    expect(row.payNote).toBe('网银备注 · 月中批')
    expect(row.payNoteLogs).toHaveLength(1)
    expect(row.payNoteLogs[0]).toMatchObject({ who: '管理员', from: '—', to: '网银备注 · 月中批' })
    const calls = vi.mocked(fetch).mock.calls
    expect(calls.map((c) => c[0])).toContain('/api/settle/bill-paynote') // 单条端点真发 (原「零写请求」缺口钉已随 L09 退役)
    expect(calls.at(-1)?.[1]?.method).toBe('PATCH')

    calls.length = 0
    await mod.setBillPayNote(row, '网银备注 · 月中批') // 同值再点 = 无变化不发请求
    expect(calls).toEqual([])

    const failing = await importSettleTrack(tables, (url) =>
      url.endsWith('/api/settle/bill-paynote') ? { ok: false, status: 500, json: async () => ({}) } : undefined)
    await expect(failing.setBillPayNote(failing.SETTLE_BILLS[0]!, 'x')).rejects.toThrow()
    expect(failing.SETTLE_BILLS[0]!.payNote).toBe('') // 后端失败不落本地 (与 markRead 同纪律)
  })
})

describe('generateBillsFor / approveBill: 无端点的写动作不伪装持久化, 刷新后回后端权威', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.restoreAllMocks()
  })

  it('generateBillsFor (L12 接真): 请求 /settle/bill-generate, 行来自响应; 刷新后行还在 = 真落库', async () => {
    const tables = {
      settleApplies: [applyRow({ state: '已结算' })],
      settleBills: [], // 该键尚无在用单 → 生成的是首张 (非 -B)
      urgeLogs: [urgeRow()],
    }
    const generated = billRow({ id: 'SB-2609-S001', state: '待财务审批', supplement: false, genBy: '管理员' })
    const mod = await importSettleTrack(tables, (url, body) => {
      expect(url).toBe('/api/settle/bill-generate')
      expect(body).toEqual({ sup: 'S001', acct: '4402****9981' }) // 账户发起必选; 协议号/签署日期服务端读档案
      return envelope({ created: [generated] })
    })
    const { created } = await mod.generateBillsFor('S001', { acct: '4402****9981' })
    expect(created).toHaveLength(1)
    expect(created[0]!.id).toBe('SB-2609-S001')
    expect(created[0]!.state).toBe('待财务审批')
    expect(mod.SETTLE_BILLS.some((x) => x.id === 'SB-2609-S001')).toBe(true) // 响应行重注立即可见

    const tables2 = { ...tables, settleBills: [generated] } // 写即落库: 刷新后行还在 (后端权威)
    const mod2 = await importSettleTrack(tables2)
    expect(mod2.SETTLE_BILLS.map((x) => x.id)).toEqual(['SB-2609-S001'])
  })

  it('approveBill (L12 接真): 发 /settle/bill-approve 且响应行重注; 刷新后状态=后端权威', async () => {
    const tables = {
      settleApplies: [applyRow()],
      settleBills: [billRow()],
      urgeLogs: [urgeRow()],
    }
    const approved = billRow({ state: '待供应商上传确认' }) // 账户发起时已绑, 审批不改绑
    const mod = await importSettleTrack(tables, (url, body) => {
      expect(url).toBe('/api/settle/bill-approve')
      expect(body).toEqual({ id: 'SB-2608-S001', pass: true })
      return envelope(approved)
    })
    await mod.approveBill(mod.SETTLE_BILLS[0]!, true)
    expect(mod.SETTLE_BILLS[0]!.state).toBe('待供应商上传确认')
    expect(mod.SETTLE_BILLS[0]!.acct).toBe('4402****9981') // 响应行重注 (发起时绑定的账户原样保留)

    const mod2 = await importSettleTrack({ ...tables, settleBills: [approved] })
    expect(mod2.SETTLE_BILLS[0]!.state).toBe('待供应商上传确认') // 刷新: 权威=已落库的推进态
  })})

describe('messages.markRead: L08 单条已读接真 —— 写即落库, 不再依赖刷新收敛', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.restoreAllMocks()
  })

  it('API 轨 await /msg/read 后本地置 read:true; 失败上抛不置态', async () => {
    const seed = [msgRow()]
    const mod = await importMsgTrack(seed, (url) => (url.endsWith('/api/msg/read') ? envelope({ updated: 1 }) : envelope({})))
    await mod.markRead(51)
    const calls = vi.mocked(fetch).mock.calls
    expect(calls.map((c) => c[0])).toContain('/api/msg/read') // 单条端点真发 (原缺口钉「零写请求」已随 L08 退役)
    expect(mod.MSGS[0]!.read).toBe(true)

    const failing = await importMsgTrack([msgRow()], () => ({ ok: false, status: 500, json: async () => ({}) }))
    await expect(failing.markRead(51)).rejects.toThrow()
    expect(failing.MSGS[0]!.read).toBe(false) // 后端失败不落本地 (与 publishNotice/markAllRead 同纪律)
  })
})

describe('messages.publishNotice: 发布成功即重拉收敛 (首行 = 后端真实 id)', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.restoreAllMocks()
  })

  it('发布后重拉 GET /api/messages 换水, 首行 = 后端真实 id 行 (不再本地造假 id 行)', async () => {
    const seed = [msgRow()]
    const published = msgRow({ id: 52, title: '9 月结算提醒', body: '请各 PM 尽快确认', at: '刚刚', createdAt: '2026-09-27 11:00:00' })
    const mod = await importMsgTrack(seed, (url) => {
      if (!url.endsWith('/api/msg/publish')) return envelope({})
      seed.unshift(published) // 发布落库: 发布后的重拉看到后端权威已含新行
      return envelope({ inserted: 1 })
    })
    await mod.publishNotice('9 月结算提醒', '请各 PM 尽快确认')
    const urls = vi.mocked(fetch).mock.calls.map((c) => c[0])
    expect(urls.filter((u) => u === '/api/messages')).toHaveLength(2) // boot 一次 + 发布后重拉一次
    expect(mod.MSGS).toHaveLength(2)
    expect(mod.MSGS[0]).toMatchObject({ id: 52, title: '9 月结算提醒', read: false }) // 后端真实 id, 非 Date.now 假 id
  })
})
