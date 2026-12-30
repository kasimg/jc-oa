// 客户回款批量确认 (reconcile ticket 05): 十进制合计/核对规则 + 数据层双轨 (mock 内存/API 回读行重注)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { receiptBatchIssue, receiptBatchTotal } from '@/biz/receivables'
import {
  RECEIVABLES,
  arConfirmPayBatch,
  type Receivable,
} from '@/data/receivables'
import { PROJECTS } from '@/data/projects'
import { PROJECT_STATES } from '@/biz/state-texts.gen'

function ar(id: string, amount: number, customer = 'C101', proj = 'PRJ-D101', state: Receivable['state'] = '已录入'): Receivable {
  return {
    id, customer, customerShort: customer === 'C101' ? '快手' : '其他', proj, amount, state,
    due: '2027-01-10', gotAt: '', invoice: '', dunning: 0, logs: [], dunLogs: [], settleFiles: [],
  }
}

describe('回款批量核对纯规则', () => {
  it('按十进制精确求和, 不受浮点误差影响', () => {
    expect(receiptBatchTotal([ar('A', 90), ar('B', 10)])).toBe('100.00')
    expect(receiptBatchTotal([ar('A', 0.1), ar('B', 0.2)])).toBe('0.30')
    expect(receiptBatchTotal([])).toBe('0.00')
  })

  it('校验同客户/待收/日期/合计与转账金额一致', () => {
    const rows = [ar('A', 90), ar('B', 10, 'C101', 'PRJ-D102')]
    expect(receiptBatchIssue(rows, '2027-01-20', '100.00')).toBe('')
    expect(receiptBatchIssue([], '2027-01-20', '100')).toBe('请选择要批量确认的待收应收单')
    expect(receiptBatchIssue(rows, '', '100')).toBe('实际到账日必填')
    expect(receiptBatchIssue(rows, '2027-01-20', '99.99')).toBe('所选应收单合计与本笔转账金额不一致')
    expect(receiptBatchIssue([...rows, ar('C', 5, 'C102')], '2027-01-20', '105'))
      .toBe('批量确认收款只能选择同一客户的应收单')
    expect(receiptBatchIssue([ar('A', 90, 'C101', 'PRJ-D101', '已回款')], '2027-01-20', '90'))
      .toBe('已回款不可重复确认')
  })
})

describe('回款批量确认数据层 mock 轨', () => {
  const fetchSpy = vi.fn()
  let keepAr: Receivable[]
  let keepProj: typeof PROJECTS

  beforeEach(() => {
    vi.stubGlobal('localStorage', {
      getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
      setItem: () => undefined,
      removeItem: () => undefined,
    })
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
    keepAr = JSON.parse(JSON.stringify(RECEIVABLES))
    keepProj = JSON.parse(JSON.stringify(PROJECTS))
    RECEIVABLES.splice(0, RECEIVABLES.length,
      ar('AR-B1', 90, 'C101', 'PRJ-D101'),
      ar('AR-B2', 10, 'C101', 'PRJ-D102'),
      ar('AR-B3', 5, 'C102', 'PRJ-D103'))
  })

  afterEach(() => {
    RECEIVABLES.splice(0, RECEIVABLES.length, ...keepAr)
    PROJECTS.splice(0, PROJECTS.length, ...keepProj)
    vi.unstubAllGlobals()
  })

  it('跨项目同客户批量确认: 各自按实际到账日置已回款并独立推进项目; 失败不改本地行', async () => {
    const p1 = PROJECTS.find((p) => p.id === 'PRJ-D101')
    const p2 = PROJECTS.find((p) => p.id === 'PRJ-D102')
    if (p1) p1.state = PROJECT_STATES.invoiced
    if (p2) p2.state = PROJECT_STATES.invoiced
    await expect(arConfirmPayBatch(['AR-B1', 'AR-B2'], '2027-01-20', '99.99')).rejects.toThrow('所选应收单合计')
    expect(RECEIVABLES.find((r) => r.id === 'AR-B1')?.state).toBe('已录入')
    const rows = await arConfirmPayBatch(['AR-B1', 'AR-B2'], '2027-01-20', '100.00')
    expect(rows.map((r) => r.id)).toEqual(['AR-B1', 'AR-B2'])
    for (const r of rows) {
      expect(r.state).toBe('已回款')
      expect(r.gotAt).toBe('2027-01-20')
      expect(r.logs.at(-1)?.what).toBe('确认收款到账')
    }
    expect(RECEIVABLES.find((r) => r.id === 'AR-B3')?.state).toBe('已录入')
    if (p1) expect(p1.state).toBe('已收款')
    if (p2) expect(p2.state).toBe('已收款')
    expect(fetchSpy).not.toHaveBeenCalled()
  })
})

describe('回款批量确认数据层 API 轨', () => {
  const row = (id: string, amount: number, state: Receivable['state'] = '已录入'): Receivable => ({
    ...ar(id, amount, 'C101', 'PRJ-D101', state),
    gotAt: state === '已回款' ? '2027-01-20' : '',
    logs: [{ at: '2027-01-20 10:00:00', who: '管理员', what: '确认收款到账' }],
  })
  const shell = <T>(rows: T[]) => ({
    ok: true,
    json: async () => ({ code: 'OK', message: 'ok', data: { rows, hiddenColumns: {} } }),
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  async function importApiTrack(calls: Array<{ url: string, body?: unknown }>) {
    vi.stubGlobal('localStorage', {
      getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
      setItem: () => undefined,
      removeItem: () => undefined,
    })
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'ar')
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/receivables')) return shell([row('AR-B1', 90)])
      if (url.endsWith('/api/invoices')) return shell([])
      if (url.endsWith('/api/custMap')) return shell([])
      if (url.endsWith('/api/ar/confirm-pay-batch')) {
        const body = JSON.parse(String(init?.body)) as { ids: string[], receivedOn: string, transferAmount: string }
        if (body.transferAmount === '99.00') {
          return { ok: true, json: async () => ({ code: 'AR-0016', message: '所选应收单合计与本笔转账金额不一致', data: null }) }
        }
        return {
          ok: true,
          json: async () => ({
            code: 'OK', message: 'ok',
            data: {
              batchId: '9', updated: 2, receivedOn: body.receivedOn, transferAmount: '100.00', totalAmount: '100.00',
              receivables: [row('AR-B1', 90, '已回款'), row('AR-B2', 10, '已回款')], receipts: [],
            },
          }),
        }
      }
      throw new Error(`未预置的 URL: ${url}`)
    }))
    const mod = await import('@/data/receivables')
    await (await import('@/data/invoices')).ensureArsBoot()
    return mod
  }

  it('POST /ar/confirm-pay-batch: 请求体形状 + 回读应收行按 id 重注; 失败上抛且不改本地行', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const mod = await importApiTrack(calls)
    calls.length = 0
    await expect(mod.arConfirmPayBatch(['AR-B1', 'AR-B2'], '2027-01-20', '99.00')).rejects.toThrow('所选应收单合计')
    expect(mod.RECEIVABLES.find((r) => r.id === 'AR-B1')?.state).toBe('已录入')

    const rows = await mod.arConfirmPayBatch(['AR-B1', 'AR-B2'], '2027-01-20', '100.00')
    expect(calls.at(-1)).toEqual({
      url: '/api/ar/confirm-pay-batch',
      body: { ids: ['AR-B1', 'AR-B2'], receivedOn: '2027-01-20', transferAmount: '100.00' },
    })
    expect(rows).toHaveLength(2)
    expect(mod.RECEIVABLES.find((r) => r.id === 'AR-B1')).toMatchObject({ state: '已回款', gotAt: '2027-01-20' })
    expect(mod.RECEIVABLES.find((r) => r.id === 'AR-B2')).toMatchObject({ state: '已回款', gotAt: '2027-01-20' })
  })
})
