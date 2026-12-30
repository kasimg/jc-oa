// @vitest-environment jsdom
// 业务时间线数据/菜单/路由接线测试 (ticket 02):
// ① mock 轨: 本域无种子, 开关关时零网络;
// ② API 轨: GET /api/bizTimeline 带多维筛选串, 行形状归一 (四类详情桶), 业务失败挂 BOOT_ERRORS,
//    retry 成功清错, rows=null 保持现值, reqSeq 晚到响应丢弃;
// ③ 菜单/路由: 财务组业务时间线、/timeline 路由已实现 (非占位) 且 meta 带 menu 键。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  BIZ_TIMELINE_API_ON, BIZ_TIMELINE_ROWS, EMPTY_TIMELINE_FILTERS, loadBizTimeline,
  timelineQueryString, timelineRowOf,
} from '@/data/bizTimeline'
import { MENU_GROUPS, flattenMenuGroups } from '@/menus'
import { router } from '@/router'

const wireRow = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  id: '101', kind: 'FIELD_CHANGE', kindText: '字段变更', action: 'CORRECT', actionText: '更正',
  docType: 'customer_settlement', docTypeText: '客户结算', docId: '9102', docCode: 'CS-2026-11', docVersion: 1,
  projectCode: 'PRJ-A', projectName: '项目A', projectCodes: ['PRJ-A'], supplierCode: 'S0001', supplierName: '留痕供应商',
  occurredOn: '2026-11-01', operatedAt: '2026-12-24 10:30:15', actorName: '张三',
  source: 'USER', sourceText: '人工', reason: '金额更正',
  changes: [{
    field: 'amount', label: '金额', sensitivity: 'AMOUNT', before: '100.00', after: '120.00', masked: false,
  }],
  status: null, sourceDoc: null, snapshot: null,
  ...over,
})

describe('bizTimeline 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('mock 轨开关关: 零网络, 空筛选不起请求', async () => {
    expect(BIZ_TIMELINE_API_ON).toBe(false)
    await loadBizTimeline({ ...EMPTY_TIMELINE_FILTERS, project: 'PRJ-A' })
    expect(fetchSpy).not.toHaveBeenCalled()
    expect(BIZ_TIMELINE_ROWS).toHaveLength(0)
  })
})

describe('bizTimeline 查询串与行归一', () => {
  it('空条件不落键; 有值去空白并按 URLSearchParams 编码', () => {
    expect(timelineQueryString({})).toBe('')
    expect(timelineQueryString({ project: ' PRJ-A ', doc: '', operator: '张三', event: 'FIELD_CHANGE' }))
      .toBe('?project=PRJ-A&operator=%E5%BC%A0%E4%B8%89&event=FIELD_CHANGE')
    expect(timelineQueryString({
      project: 'P', doc: 'CS', docType: 'customer_settlement', operator: '王五',
      from: '2026-11-01', to: '2026-11-30', event: 'STATUS_CHANGE',
    })).toBe('?project=P&doc=CS&docType=customer_settlement&operator=%E7%8E%8B%E4%BA%94&from=2026-11-01&to=2026-11-30&event=STATUS_CHANGE')
  })

  it('行归一: 缺键/坏值兜底, 四类详情桶逐键映射', () => {
    const row = timelineRowOf(wireRow({
      status: { fromStatus: '草稿', toStatus: '待商务审批' },
      sourceDoc: {
        attachments: [{ id: 'a1', name: '发票.jpg', size: '2048', type: 'image/jpeg', path: 'ar/inv.jpg' }],
        ocrRaw: { amount: '88.00' }, confirmed: { amount: '80.00' }, diff: { amount: { before: '88.00', after: '80.00' } },
      },
      snapshot: {
        documents: [{ docType: 'sales_invoice', docTypeText: '销项发票', docId: '9201', docCode: 'INV-1', docVersion: 2 }],
        relations: ['CS-1'], basis: { rule: 'P05' }, ruleVersion: 'R1',
        amounts: [{ label: '票面价税合计', field: 'amount', value: '80.00', sensitivity: 'AMOUNT', masked: false }],
        diff: '8.00', conclusion: '接受差异', confirmedBy: '财务王五', confirmedAt: '2026-12-05 09:00:00',
      },
    }))
    expect(row).toMatchObject({
      id: '101', kind: 'FIELD_CHANGE', docCode: 'CS-2026-11', docVersion: 1,
      projectCodes: ['PRJ-A'], occurredOn: '2026-11-01', actorName: '张三',
    })
    expect(row.changes[0]).toMatchObject({ field: 'amount', before: '100.00', after: '120.00', masked: false })
    expect(row.status).toEqual({ fromStatus: '草稿', toStatus: '待商务审批' })
    expect(row.sourceDoc?.attachments[0]).toEqual({
      id: 'a1', name: '发票.jpg', size: 2048, type: 'image/jpeg', path: 'ar/inv.jpg',
    })
    expect(row.snapshot?.documents[0]).toMatchObject({ docCode: 'INV-1', docVersion: 2, docTypeText: '销项发票' })
    expect(row.snapshot?.amounts[0]).toMatchObject({ value: '80.00', sensitivity: 'AMOUNT' })
    expect(row.snapshot?.confirmedBy).toBe('财务王五')

    const bare = timelineRowOf({ id: 1, docVersion: '', projectCodes: 'bad', changes: 'bad', status: 'bad', sourceDoc: null })
    expect(bare).toMatchObject({
      id: '1', docVersion: null, projectCodes: [], changes: [], status: null, sourceDoc: null, snapshot: null,
    })
  })
})

describe('bizTimeline 数据层 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  async function importApiTrack(handlers: ((url: string) => unknown)[]): Promise<typeof import('@/data/bizTimeline')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'bizTimeline')
    let i = 0
    vi.stubGlobal('fetch', vi.fn(async (input: unknown) => {
      const handler = handlers[Math.min(i, handlers.length - 1)]
      i += 1
      return handler(String(input))
    }))
    return await import('@/data/bizTimeline')
  }

  const envelope = (data: unknown): unknown => ({ ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data }) })

  it('GET /api/bizTimeline 带全部筛选串; 行原地覆写; 成功清域级错误', async () => {
    const calls: string[] = []
    const mod = await importApiTrack([(url) => {
      calls.push(url)
      return envelope({ rows: [wireRow()], hiddenColumns: {} })
    }])
    expect(mod.BIZ_TIMELINE_API_ON).toBe(true)
    const ref = mod.BIZ_TIMELINE_ROWS
    await mod.loadBizTimeline({
      ...EMPTY_TIMELINE_FILTERS, project: ' PRJ-A ', doc: 'CS', docType: 'customer_settlement',
      operator: '张三', from: '2026-11-01', to: '2026-11-30', event: 'FIELD_CHANGE',
    })
    expect(calls).toHaveLength(1)
    expect(calls[0]).toContain('/api/bizTimeline?')
    expect(calls[0]).toContain('project=PRJ-A')
    expect(calls[0]).toContain('doc=CS')
    expect(calls[0]).toContain('docType=customer_settlement')
    expect(calls[0]).toContain('operator=%E5%BC%A0%E4%B8%89')
    expect(calls[0]).toContain('from=2026-11-01')
    expect(calls[0]).toContain('to=2026-11-30')
    expect(calls[0]).toContain('event=FIELD_CHANGE')
    expect(ref).toBe(mod.BIZ_TIMELINE_ROWS)
    expect(ref).toHaveLength(1)
    expect(ref[0]?.kindText).toBe('字段变更')
    const { BOOT_ERRORS } = await import('@/data/helpers')
    expect(BOOT_ERRORS.bizTimeline).toBeUndefined()
  })

  it('业务失败挂 BOOT_ERRORS 不抛不覆写; 重试成功清错; rows=null 保持现值', async () => {
    const warnSpy = vi.spyOn(console, 'warn').mockImplementation(() => {})
    const mod = await importApiTrack([
      () => ({ ok: true, status: 200, json: async () => ({ code: 'TRL-0007', message: '查询条件非法', data: null }) }),
      () => envelope({ rows: [wireRow()], hiddenColumns: {} }),
      () => envelope({ rows: null, hiddenColumns: {} }),
    ])
    const { BOOT_ERRORS } = await import('@/data/helpers')
    await mod.loadBizTimeline({ ...EMPTY_TIMELINE_FILTERS, event: 'NOPE' })
    expect(mod.BIZ_TIMELINE_ROWS).toHaveLength(0)
    expect(BOOT_ERRORS.bizTimeline).toContain('查询条件非法')
    await mod.loadBizTimeline()
    expect(BOOT_ERRORS.bizTimeline).toBeUndefined()
    expect(mod.BIZ_TIMELINE_ROWS).toHaveLength(1)
    await mod.loadBizTimeline()
    expect(mod.BIZ_TIMELINE_ROWS).toHaveLength(1) // rows=null 不清空现值
    warnSpy.mockRestore()
  })

  it('reqSeq 竞态: 晚到响应被丢弃, 只认最后一次请求', async () => {
    const deferred = (): { promise: Promise<unknown>, resolve: (v: unknown) => void } => {
      let resolve: (v: unknown) => void = () => undefined
      const promise = new Promise<unknown>((r) => { resolve = r })
      return { promise, resolve }
    }
    const first = deferred()
    const second = deferred()
    const mod = await importApiTrack([() => first.promise, () => second.promise])
    const p1 = mod.loadBizTimeline({ ...EMPTY_TIMELINE_FILTERS, project: 'PRJ-OLD' })
    const p2 = mod.loadBizTimeline({ ...EMPTY_TIMELINE_FILTERS, project: 'PRJ-NEW' })
    second.resolve(envelope({ rows: [wireRow({ id: '202', docCode: 'CS-NEW', projectCode: 'PRJ-NEW' })], hiddenColumns: {} }))
    await p2
    first.resolve(envelope({ rows: [wireRow({ id: '101', docCode: 'CS-OLD', projectCode: 'PRJ-OLD' })], hiddenColumns: {} }))
    await p1
    expect(mod.BIZ_TIMELINE_ROWS).toHaveLength(1)
    expect(mod.BIZ_TIMELINE_ROWS[0]).toMatchObject({ id: '202', docCode: 'CS-NEW' })
  })
})

describe('业务时间线菜单与路由接线', () => {
  it('财务组含业务时间线 (财务看板之后), 路由 /timeline 为实页并挂 menu 权限键', () => {
    const fin = MENU_GROUPS.find((g) => g.title === '财务')
    expect(fin?.items.map((i) => i.name)).toEqual([
      'ar', 'ap', 'cost', 'invoices', 'finboard', 'timeline', 'operating', 'reconcile', 'reconcileexceptions', 'reim', 'exptree', 'coacct', 'acctsubject', 'payroll',
    ])
    expect(flattenMenuGroups().find((x) => x.item.name === 'timeline')?.item.title).toBe('业务时间线')
    const route = router.resolve('/timeline')
    expect(route.name).toBe('timeline')
    expect(route.meta.title).toBe('业务时间线')
    expect(route.meta.placeholder).not.toBe(true)
    expect(route.path).toBe('/timeline')
  })
})
