import { afterEach, describe, expect, it, vi } from 'vitest'
import { existsSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => {
  vi.stubEnv('VITE_API_DOMAINS', '')
})

import {
  buildInternalSettleHeaderColumns,
  buildInternalSettleLineColumns,
  buildSettlementMonthKey,
  calcInternalSettleLineAmount,
  filterInternalSettleHeaders,
  groupSettlementLinesByMonth,
  mergeApprovedYieldRef,
  resolveInternalSettleTone,
  validateInternalSettleForm,
  type ApprovedYieldRefRow,
  type InternalSettleFormInput,
  type InternalSettleGridHeaderRow,
  type InternalSettleGridLineRow,
} from '../base-portal/src/views/internal-settle/internalSettleModel'
import {
  deletePortalInternalSettleLine,
  loadApprovedYieldRefs,
  loadPortalInternalSettleDetail,
  loadPortalInternalSettleHeaders,
  savePortalInternalSettleLine,
} from '../base-portal/src/views/internal-settle/internalSettleApi'
import { buildHeaderRows, computeFooterTotals } from '../base-portal/src/components/gridModel'

const SAMPLE_HEADERS: InternalSettleGridHeaderRow[] = [
  {
    id: 's1',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    projectName: '智驾标注一期',
    baseId: '10',
    baseName: '合肥基地',
    attributionMonth: '2026-12',
    activeLineCount: 2,
    amountTotal: '1850.00',
    approvedQtyTotal: 320,
    approvedYieldRefTotal: 310,
    personalOverrunTotal: 25,
    status: 'SETTLED',
    statusText: '已结算',
    mountedCount: 2,
    canEdit: true,
    externalInvoice: false,
    externalPayment: false,
  },
  {
    id: 's2',
    projectId: 'p2',
    projectCode: 'PRJ-02',
    projectName: '语音转写二期',
    baseId: '10',
    baseName: '合肥基地',
    attributionMonth: '2026-12',
    activeLineCount: 1,
    amountTotal: '0.00',
    approvedQtyTotal: 0,
    approvedYieldRefTotal: 40,
    personalOverrunTotal: 8,
    status: 'SETTLED_ZERO',
    statusText: '已结算 0 元',
    mountedCount: 1,
    canEdit: true,
    externalInvoice: false,
    externalPayment: false,
  },
  {
    id: null,
    projectId: 'p3',
    projectCode: 'PRJ-03',
    projectName: '多模态评测',
    baseId: '10',
    baseName: '合肥基地',
    attributionMonth: '2026-12',
    activeLineCount: 0,
    amountTotal: '0.00',
    approvedQtyTotal: 0,
    approvedYieldRefTotal: 0,
    personalOverrunTotal: 0,
    status: 'UNSETTLED',
    statusText: '未结算',
    mountedCount: 1,
    canEdit: true,
    externalInvoice: false,
    externalPayment: false,
  },
]

const SAMPLE_LINES: InternalSettleGridLineRow[] = [
  {
    id: 'l1',
    settlementId: 's1',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    baseId: '10',
    attributionMonth: '2026-12',
    pricingDetailId: 'pd1',
    comboText: '初标 · 2D框 · 框',
    unit: '框',
    approvedYieldRefQty: 195,
    refDailyQty: 200,
    approvedQty: 200,
    personalOverrunQty: 18,
    unitPrice: '5.50',
    coef: 100,
    bonus: '50.00',
    lineAmount: '1150.00',
    remark: '',
  },
  {
    id: 'l2',
    settlementId: 's1',
    projectId: 'p1',
    projectCode: 'PRJ-01',
    baseId: '10',
    attributionMonth: '2026-12',
    pricingDetailId: 'pd2',
    comboText: '质检 · 2D框 · 框',
    unit: '框',
    approvedYieldRefQty: 115,
    refDailyQty: 120,
    approvedQty: 120,
    personalOverrunQty: 7,
    unitPrice: '6.00',
    coef: 100,
    bonus: '-20.00',
    lineAmount: '700.00',
    remark: '扣减复核',
  },
]

describe('基地门户内部结算纯模型（08 号工单）', () => {
  it('按「项目 × 基地 × 自然月」生成唯一月单键并归组明细', () => {
    expect(buildSettlementMonthKey('p1', '10', '2026-12')).toBe('p1__10__2026-12')
    const grouped = groupSettlementLinesByMonth([
      ...SAMPLE_LINES,
      {
        ...SAMPLE_LINES[0]!,
        id: 'l3',
        projectId: 'p1',
        baseId: '20',
        attributionMonth: '2026-12',
      },
    ])
    expect(grouped.size).toBe(2)
    expect(grouped.get('p1__10__2026-12')?.map((r) => r.id)).toEqual(['l1', 'l2'])
    expect(grouped.get('p1__20__2026-12')?.map((r) => r.id)).toEqual(['l3'])
  })

  it('按核准量 × 单价 × 系数% + 奖惩核算金额，严禁把个人超量替代核准量', () => {
    const amount = calcInternalSettleLineAmount({
      approvedQty: '200',
      unitPrice: '5.50',
      coef: 100,
      bonus: '50',
    })
    expect(amount).toBe('1150.00')

    const withCoef = calcInternalSettleLineAmount({
      approvedQty: '100',
      unitPrice: '3.25',
      coef: 80,
      bonus: '-10',
    })
    expect(withCoef).toBe('250.00')

    // 即使传入个人超量值，计算结果仍严格只用核准量 approvedQty
    const refs: ApprovedYieldRefRow[] = [
      {
        projectId: 'p1',
        pricingDetailId: 'pd1',
        ym: '2026-12',
        approvedYieldQty: 210,
        approvedEntryCount: 5,
        employeeCount: 3,
        personalOverrunExcluded: true,
      },
    ]
    const merged = mergeApprovedYieldRef(SAMPLE_LINES, refs)
    expect(merged[0]?.approvedYieldRefQty).toBe(210)
    expect(merged[0]?.approvedQty).toBe(200)
    expect(merged[0]?.personalOverrunQty).toBe(18)
    expect(merged[0]?.lineAmount).toBe('1150.00')
  })

  it('公共网格列定义支持底部合计行累加与纯底色状态映射', () => {
    const headerCols = buildInternalSettleHeaderColumns()
    const headerLayout = buildHeaderRows(headerCols)
    const headerTotals = computeFooterTotals(headerLayout.leafColumns, SAMPLE_HEADERS)
    const amountTotalCell = headerTotals.find((c) => c.key === 'amountTotal')
    const approvedQtyCell = headerTotals.find((c) => c.key === 'approvedQtyTotal')
    const refQtyCell = headerTotals.find((c) => c.key === 'approvedYieldRefTotal')
    expect(amountTotalCell?.text).toBe('1850.00')
    expect(approvedQtyCell?.text).toBe('320')
    expect(refQtyCell?.text).toBe('350')

    const lineCols = buildInternalSettleLineColumns()
    const lineLayout = buildHeaderRows(lineCols)
    const lineTotals = computeFooterTotals(lineLayout.leafColumns, SAMPLE_LINES)
    expect(lineTotals.find((c) => c.key === 'approvedQty')?.text).toBe('320')
    expect(lineTotals.find((c) => c.key === 'lineAmount')?.text).toBe('1850.00')

    expect(resolveInternalSettleTone('SETTLED')).toBe('ok')
    expect(resolveInternalSettleTone('SETTLED_ZERO')).toBe('warn')
    expect(resolveInternalSettleTone('UNSETTLED')).toBe('muted')
  })

  it('筛选逻辑支持项目、自然月、状态与关键词过滤', () => {
    expect(
      filterInternalSettleHeaders(SAMPLE_HEADERS, {
        baseId: '10',
        ym: '2026-12',
        status: 'SETTLED',
        keyword: '智驾',
      }).map((r) => r.id),
    ).toEqual(['s1'])

    // 跨基地隔离：过滤条件 baseId=20 时不返回 baseId=10 的行
    expect(
      filterInternalSettleHeaders(SAMPLE_HEADERS, {
        baseId: '20',
        ym: '2026-12',
        status: 'all',
        keyword: '',
      }),
    ).toEqual([])
  })

  it('新建/编辑月单弹窗校验：强制 baseId 隔离、禁止外部开票/付款、编辑必填原因', () => {
    const valid: InternalSettleFormInput = {
      baseId: '10',
      currentBaseId: '10',
      projectCode: 'PRJ-01',
      attributionMonth: '2026-12',
      pricingDetailId: 'pd1',
      approvedQty: '100',
      unitPrice: '5.00',
      coef: 100,
      bonus: '0',
      reason: '',
      externalInvoice: false,
      externalPayment: false,
    }
    expect(validateInternalSettleForm(valid, '2026-12')).toEqual([])

    expect(validateInternalSettleForm({ ...valid, baseId: '' }, '2026-12')).toContain('请先选择基地')
    expect(validateInternalSettleForm({ ...valid, baseId: '20' }, '2026-12')).toContain(
      '禁止跨基地提交内部结算',
    )
    expect(validateInternalSettleForm({ ...valid, externalInvoice: true }, '2026-12')).toContain(
      '内部结算禁止进入外部开票池',
    )
    expect(validateInternalSettleForm({ ...valid, externalPayment: true }, '2026-12')).toContain(
      '内部结算禁止进入对外付款池',
    )
    expect(validateInternalSettleForm({ ...valid, attributionMonth: '2027-01' }, '2026-12')).toContain(
      '不能录入未来月份的内部结算',
    )
    expect(validateInternalSettleForm({ ...valid, lineId: 'l1', reason: '  ' }, '2026-12')).toContain(
      '编辑内部结算明细须填写原因',
    )
  })
})

describe('基地门户内部结算 API 与路由/守卫', () => {
  afterEach(() => {
    vi.restoreAllMocks()
  })

  it('API 层强制携带 baseId，阻断空 baseId 与外部开票/付款标记', async () => {
    await expect(loadPortalInternalSettleHeaders({ baseId: '' })).rejects.toThrow('请先选择基地')
    await expect(loadApprovedYieldRefs({ baseId: '', ym: '2026-12' })).rejects.toThrow('请先选择基地')

    await expect(
      savePortalInternalSettleLine({
        baseId: '10',
        projectCode: 'PRJ-01',
        attributionMonth: '2026-12',
        pricingDetailId: 'pd1',
        approvedQty: '10',
        unitPrice: '5',
        coef: 100,
        bonus: '0',
        externalInvoice: true,
      }),
    ).rejects.toThrow('外部开票')

    const fetchMock = vi.spyOn(globalThis, 'fetch').mockImplementation(async (input) => {
      const url = String(input)
      if (url.includes('/base-portal/internal-settle/approved-yield-ref')) {
        return new Response(
          JSON.stringify({
            code: 'OK',
            data: {
              rows: [
                {
                  projectId: 'p1',
                  pricingDetailId: 'pd1',
                  ym: '2026-12',
                  approvedYieldQty: '210',
                  approvedEntryCount: 5,
                  employeeCount: 3,
                  personalOverrunExcluded: true,
                },
              ],
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        )
      }
      if (url.includes('/base-operating/internal-settlement/list')) {
        return new Response(
          JSON.stringify({ code: 'OK', data: { rows: [] } }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        )
      }
      if (url.includes('/base-operating/internal-settlement/detail')) {
        return new Response(
          JSON.stringify({
            code: 'OK',
            data: {
              rows: [{ header: SAMPLE_HEADERS[0], mountedDetails: [], lines: [], logs: [], canEdit: true }],
            },
          }),
          { status: 200, headers: { 'Content-Type': 'application/json' } },
        )
      }
      return new Response(
        JSON.stringify({
          code: 'OK',
          data: { header: SAMPLE_HEADERS[0], mountedDetails: [], lines: [], logs: [], canEdit: true },
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      )
    })

    await loadPortalInternalSettleHeaders({ baseId: '10', ym: '2026-12' })
    const refs = await loadApprovedYieldRefs({ baseId: '10', ym: '2026-12', projectId: 'p1' })
    expect(refs[0]?.approvedYieldQty).toBe(210)
    expect(refs[0]?.personalOverrunExcluded).toBe(true)

    await loadPortalInternalSettleDetail({ baseId: '10', projectCode: 'PRJ-01', ym: '2026-12' })
    await savePortalInternalSettleLine({
      baseId: '10',
      projectCode: 'PRJ-01',
      attributionMonth: '2026-12',
      pricingDetailId: 'pd1',
      approvedQty: '100',
      unitPrice: '5',
      coef: 100,
      bonus: '0',
    })
    await deletePortalInternalSettleLine({ baseId: '10', lineId: 'l1', reason: '错录月份' })

    const urls = fetchMock.mock.calls.map((c) => String(c[0]))
    expect(urls.some((u) => u.includes('/base-operating/internal-settlement/list?baseId=10'))).toBe(true)
    expect(urls.some((u) => u.includes('/base-portal/internal-settle/approved-yield-ref?baseId=10'))).toBe(
      true,
    )
    expect(urls.some((u) => u.includes('/base-operating/internal-settlement/line/save'))).toBe(true)
    expect(urls.some((u) => u.includes('/base-operating/internal-settlement/line/delete'))).toBe(true)
  })

  it('页面与导航守卫：复用 BasePortalGrid / FilterRail / 顶栏动作且清除 ticketHint', () => {
    const viewPath = resolve(
      process.cwd(),
      'base-portal/src/views/internal-settle/InternalSettleView.vue',
    )
    expect(existsSync(viewPath)).toBe(true)
    const viewSrc = readFileSync(viewPath, 'utf-8')
    expect(viewSrc).toContain('BasePortalGrid')
    expect(viewSrc).toContain('BasePortalFilterRail')
    expect(viewSrc).toContain('#bp-topbar-page-actions')
    expect(viewSrc).toContain('show-footer')

    const routerSrc = readFileSync(resolve(process.cwd(), 'base-portal/src/router.ts'), 'utf-8')
    expect(routerSrc).toContain('InternalSettleView')

    const navSrc = readFileSync(resolve(process.cwd(), 'base-portal/src/nav.ts'), 'utf-8')
    expect(navSrc).toMatch(/key:\s*'internal-settle'[^}]*\}/)
    const line = navSrc.split('\n').find((l) => l.includes("key: 'internal-settle'")) ?? ''
    expect(line).not.toContain('ticketHint')
  })
})
