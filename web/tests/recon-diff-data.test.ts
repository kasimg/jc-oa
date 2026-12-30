// 逐票结算开票差异数据层与展示口径 (ticket 07): 双轨 (mock 内存演算 / API 换水与写端点) 与状态/差额色档。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  MOCK_RECON_DIFFS, confirmReconDiff, explainReconDiff, readInvoiceDiff, readReconDiffs, recheckReconDiff,
} from '@/data/reconDiff'
import { INVOICES, type Invoice } from '@/data/invoices'
import {
  reconCanAct, reconCheckClass, reconDiffAmountText, reconDiffSideClass, reconDiffSideText,
  reconHasConfirmed, reconProgressClass, reconProgressText,
} from '@/biz/reconcile'

function mockInv(id: string, links: Invoice['links'] = []): Invoice {
  return {
    id, no: `RCN-${id}`, dir: '销项', pay: '已收款', tax: '6%', date: '2026-11-15',
    proj: 'PRJ-D101', type: '专票', amount: 100, deduct: '全额抵扣', customer: 'C101',
    customerShort: '快手', linkStatus: links?.length ? '已关联' : '待关联结算',
    linkedAmount: '0.00', links, version: 1,
  }
}
const link = (id: string, settleAmount: string) => ({
  settleId: id, attributionMonth: '2026-10', startOn: '2026-10-01', endOn: '2026-10-31',
  linkAmount: settleAmount, settleAmount,
})

describe('逐票差异展示口径纯函数', () => {
  it('核对状态/进度色档、差额方向与金额文案、按钮闸', () => {
    expect(reconCheckClass('已确认')).toContain('info')
    expect(reconCheckClass('一致')).toContain('up')
    expect(reconCheckClass('待确认')).toContain('warn')
    expect(reconProgressClass('已解决')).toContain('up')
    expect(reconProgressClass('处理中')).toContain('info')
    expect(reconProgressClass('待处理')).toContain('warn')
    expect(reconProgressText('')).toBe('—')
    expect(reconProgressText('待办')).toBe('待办')
    expect(reconDiffSideText({ diffSide: '结算较高', diffAmount: '0.01' })).toBe('结算较高')
    expect(reconDiffSideText({ diffSide: '', diffAmount: '' })).toBe('待关联结算')
    expect(reconDiffAmountText({ diffAmount: '' })).toBe('—')
    expect(reconDiffAmountText({ diffAmount: '1234.5' })).toBe('1,234.50')
    expect(reconDiffSideClass({ diffAmount: '0.01' })).toContain('warn')
    expect(reconDiffSideClass({ diffAmount: '-0.01' })).toContain('info')
    expect(reconDiffSideClass({ diffAmount: '' })).toContain('ink-3')
    expect(reconCanAct({ checkStatus: '待确认' })).toBe(true)
    expect(reconCanAct({ checkStatus: '已确认' })).toBe(false)
    expect(reconHasConfirmed({ checkStatus: '已确认' })).toBe(true)
  })
})

describe('逐票差异数据层 mock 轨', () => {
  const added: string[] = []
  beforeEach(() => {
    added.length = 0
  })
  afterEach(() => {
    for (const id of added) {
      const i = INVOICES.findIndex((v) => v.id === id)
      if (i >= 0) INVOICES.splice(i, 1)
      delete MOCK_RECON_DIFFS[id]
    }
  })
  function add(inv: Invoice): void {
    INVOICES.push(inv)
    added.push(inv.id!)
  }

  it('未关联发票: 待关联结算/待办, 差额空; 关联后正负差额方向与逐票不互抵', async () => {
    add(mockInv('907'))
    const un = await readInvoiceDiff('907')
    expect(un).toMatchObject({
      checkStatus: '待关联结算', progressStatus: '待办', diffAmount: '', linkedAmount: '0.00',
      id: 'mock-diff-907', invoiceId: '907',
    })
    const filtered = await readReconDiffs({ invoice: '907', checkStatus: '待关联结算' })
    expect(filtered).toHaveLength(1)
    expect(filtered[0]?.id).toBe('mock-diff-907')
  })

  it('关联结算算到分: 尾差 0.01 待确认; 说明→处理中; 确认→已确认带快照; 依据变更重核保留快照', async () => {
    const inv = mockInv('908', [link('s1', '80.00'), link('s2', '20.01')])
    add(inv)
    const row = await readInvoiceDiff('908')
    expect(row).toMatchObject({
      checkStatus: '待确认', progressStatus: '待处理', diffAmount: '0.01', diffSide: '结算较高',
      linkedAmount: '100.01', invoiceAmount: '100.00', basisVersion: 1,
    })
    await expect(explainReconDiff('908', '   ')).rejects.toThrow('请填写差异说明')
    const explained = await explainReconDiff('908', '结算尾差')
    expect(explained).toMatchObject({ progressStatus: '处理中', explanation: '结算尾差' })
    await expect(confirmReconDiff('908', 2, '尾差', '接受差异')).rejects.toThrow('核对依据已变化')
    const confirmed = await confirmReconDiff('908', 1, '尾差属实', '接受差异')
    expect(confirmed).toMatchObject({
      checkStatus: '已确认', progressStatus: '已确认', confirmedBy: '演示财务',
      confirmedReason: '尾差属实', confirmedConclusion: '接受差异', confirmedDiff: '0.01',
    })
    expect(confirmed.snapshots).toHaveLength(1)
    expect(confirmed.snapshots[0]?.documents[0]).toMatchObject({ docCode: 'RCN-908', docVersion: 1 })

    inv.links = [link('s1', '80.00'), link('s2', '20.00')]
    const fixed = await readInvoiceDiff('908')
    expect(fixed).toMatchObject({
      checkStatus: '一致', progressStatus: '已解决', diffAmount: '0.00', basisVersion: 2,
      confirmedBy: '',
    })
    expect(fixed?.snapshots).toHaveLength(1)

    inv.links = [link('s1', '80.00'), link('s2', '20.02')]
    const regressed = await readInvoiceDiff('908')
    expect(regressed).toMatchObject({
      checkStatus: '待确认', progressStatus: '待处理', diffAmount: '0.02', basisVersion: 3,
    })
    expect(regressed?.snapshots).toHaveLength(1)
    const rechecked = await recheckReconDiff('908')
    expect(rechecked.basisVersion).toBe(3)
  })

  it('关联出现负差额 → 开票较高; 重新核对未变更时保持现状', async () => {
    add(mockInv('909', [link('s1', '99.99')]))
    const row = await readInvoiceDiff('909')
    expect(row).toMatchObject({ diffAmount: '-0.01', diffSide: '开票较高', checkStatus: '待确认' })
    expect((await recheckReconDiff('909')).basisVersion).toBe(1)
  })
})

describe('逐票差异数据层 API 轨', () => {
  interface Call { url: string, method: string, body?: unknown }
  const rawRow = {
    id: '11', invoiceId: '7', invoiceNo: 'INV-001', invoiceVersion: '2', issuedOn: '2026-11-15',
    proj: 'PRJ-D101', projectName: '快手项目', customer: 'C101', customerName: '北京快手', customerShort: '快手',
    invoiceAmount: '100.00', linkedAmount: '100.01', diffAmount: '0.01', diffSide: '结算较高',
    checkStatus: '待确认', progressStatus: '处理中', basisVersion: '3', linkedSettleIds: ['1'],
    explanation: '说明', explainedBy: '商务', explainedAt: '2026-12-01 10:00:00',
    confirmedBy: '', confirmedAt: '', confirmedReason: '', confirmedConclusion: '', confirmedDiff: null,
    snapshots: [{ trailId: '9', confirmedBy: '财务', diff: '0.01', documents: [], amounts: [], relations: [], basis: {} }],
    events: [{ id: '5', eventType: 'RECHECK', eventText: '重新核对', basisVersion: 3 }],
  }
  const shell = <T,>(data: T) => ({
    ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }),
  })
  const fail = (code: string, message: string) => ({
    ok: true, status: 200, json: async () => ({ code, message, data: null }),
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  async function importApiTrack(
    handler: (url: string, init?: RequestInit) => unknown, calls: Call[],
  ): Promise<typeof import('@/data/reconDiff')> {
    vi.stubGlobal('localStorage', {
      getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
      setItem: () => undefined, removeItem: () => undefined,
    })
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'reconDiff')
    vi.stubGlobal('fetch', vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({
        url, method: init?.method ?? 'GET',
        body: init?.body ? JSON.parse(String(init.body)) : undefined,
      })
      return handler(url, init)
    }))
    return await import('@/data/reconDiff')
  }

  it('读端点: 查询参数拼装、行归一化与空 rows 兜底', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(() => shell({ rows: [rawRow], hiddenColumns: {} }), calls)
    const row = await mod.readInvoiceDiff('7')
    expect(calls[0]).toMatchObject({ url: '/api/reconInvoiceDiffs?invoice=7', method: 'GET' })
    expect(row).toMatchObject({
      id: '11', invoiceId: '7', invoiceVersion: 2, basisVersion: 3, linkedSettleIds: ['1'],
      confirmedDiff: '', checkStatus: '待确认', progressStatus: '处理中', diffAmount: '0.01',
    })
    expect(row?.snapshots[0]).toMatchObject({ trailId: '9', confirmedBy: '财务', diff: '0.01' })
    expect(row?.events[0]).toMatchObject({ id: '5', eventType: 'RECHECK', eventText: '重新核对' })

    calls.length = 0
    const rows = await mod.readReconDiffs({ invoice: ' 7 ', project: 'PRJ-D101', checkStatus: '待确认', progressStatus: '处理中' })
    const u = new URL(calls[0]!.url, 'http://x')
    expect(u.pathname).toBe('/api/reconInvoiceDiffs')
    expect(u.searchParams.get('invoice')).toBe('7')
    expect(u.searchParams.get('project')).toBe('PRJ-D101')
    expect(u.searchParams.get('checkStatus')).toBe('待确认')
    expect(u.searchParams.get('progressStatus')).toBe('处理中')
    expect(rows).toHaveLength(1)
  })

  it('读 rows 为 null 返回空集; 无匹配返回 null', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(() => shell({ rows: null, hiddenColumns: {} }), calls)
    expect(await mod.readReconDiffs()).toEqual([])
    expect(await mod.readInvoiceDiff('7')).toBeNull()
  })

  it('写端点: explain/confirm/recheck 路径与载荷, 业务码错误上抛原文', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack((url) => {
      if (url.endsWith('/diff-explain')) return shell(rawRow)
      if (url.endsWith('/diff-confirm')) return shell({ ...rawRow, checkStatus: '已确认', progressStatus: '已确认' })
      if (url.endsWith('/diff-recheck')) return shell(rawRow)
      return fail('RCN-0003', '核对依据已变化，请查看最新内容并重新核对后再确认')
    }, calls)
    const explained = await mod.explainReconDiff('7', '尾差说明')
    expect(calls[0]).toEqual({ url: '/api/reconcile/diff-explain', method: 'POST', body: { invoiceId: '7', note: '尾差说明' } })
    expect(explained.progressStatus).toBe('处理中')

    const confirmed = await mod.confirmReconDiff('7', 3, '尾差属实', '接受差异')
    expect(calls[1]).toEqual({
      url: '/api/reconcile/diff-confirm', method: 'POST',
      body: { invoiceId: '7', basisVersion: 3, reason: '尾差属实', conclusion: '接受差异' },
    })
    expect(confirmed.checkStatus).toBe('已确认')

    const rechecked = await mod.recheckReconDiff('7')
    expect(calls[2]).toEqual({ url: '/api/reconcile/diff-recheck', method: 'POST', body: { invoiceId: '7' } })
    expect(rechecked.invoiceId).toBe('7')
  })

  it('业务失败信封 (依据过期等) 抛 message 原文', async () => {
    const calls: Call[] = []
    const mod = await importApiTrack(() => fail('RCN-0003', '核对依据已变化，请查看最新内容并重新核对后再确认'), calls)
    await expect(mod.confirmReconDiff('7', 1, '原因', '接受差异'))
      .rejects.toThrow('核对依据已变化，请查看最新内容并重新核对后再确认')
  })
})
