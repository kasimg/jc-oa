// 项目全期预估与经营核算 (operating-accounts ticket 07): 数据层收/发形状与展示口径
// (未知不补零 / 已确认零元有效 / 收入侧 hiddenColumns 整项隐藏 / 结算缺失不判亏).
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
}))

import { get, post } from '@/api/http'
import {
  FORECAST_HIDDEN, FORECAST_ROWS, adjustForecastRemaining, confirmForecastItem,
  forecastRowOf, loadProjectForecast, saveForecastOriginal,
} from '@/data/projectForecast'
import {
  accountingStateTone, buildForecastKv, forecastMoney, resultStateTone,
} from '@/biz/projectForecast'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const RAW_ROW = {
  project: 'PRJ-FC-1', projectName: '预估项目', accountingState: 'pending', accountingStateText: '待核算完成',
  workEnded: true, customerSettled: false, settlementMissing: true, missingSettlementMonths: ['2026-11'],
  revenueConfirmed: false, supplierCostConfirmed: true, otherExpenseConfirmed: false, expenseConfirmedComplete: false,
  revenueOriginalKnown: true, revenueOriginalAmount: '100000.00', revenueOriginalBasis: '合同',
  revenueOriginalBy: '财务', revenueOriginalAt: '2026-11-01 10:00:00',
  revenueConfirmedKnown: false, revenueConfirmedAmount: null,
  revenueRemainingKnown: true, revenueRemainingAmount: '500.00', revenueRemainingBasis: '补充协议',
  revenueLatestKnown: false, revenueLatestAmount: null,
  revenueDeviationKnown: false, revenueDeviationAmount: null,
  revenueAdjustments: [{ id: '1', amount: '500.00', unknown: false, basis: '补充协议', operatorName: '财务', createdAt: '2026-11-02 10:00:00' }],
  expenseOriginalKnown: false, expenseOriginalAmount: null, expenseOriginalBasis: '',
  expenseConfirmedAmount: '30000.00', supplierCostAmount: '30000.00', otherExpenseAmount: '0.00',
  expenseRemainingKnown: false, expenseRemainingAmount: null, expenseAdjustments: [],
  resultState: 'settlement_missing', resultStateText: '结算缺失',
  expectedBalanceKnown: false, expectedBalanceAmount: null,
  confirmedBalanceKnown: false, confirmedBalanceAmount: null,
  confirmations: [],
}

describe('项目全期预估展示口径', () => {
  it('未知用「未知」不用 0.00；已确认零元正常显示 0.00；结算缺失保留已知成本', () => {
    expect(forecastMoney('', false)).toBe('未知')
    expect(forecastMoney('0.00', true)).toBe('0.00')
    expect(forecastMoney('30000.00', true)).toBe('30,000.00')
    expect(forecastMoney('', false, '未结算')).toBe('未结算')
    const row = forecastRowOf({ ...RAW_ROW, revenueConfirmedKnown: true, revenueConfirmedAmount: '0.00' })
    const kv = buildForecastKv(row, new Set())
    expect(kv.find((x) => x.k === '已确认收入')?.v).toBe('0.00')
    expect(kv.find((x) => x.k === '原始预估支出')?.v).toBe('未知')
    expect(kv.find((x) => x.k === '结算缺失')?.v).toContain('2026-11')
    expect(kv.find((x) => x.k === '预计结余')?.v).toBe('未知')
    expect(kv.find((x) => x.k === '支出合计')?.hint).toContain('30,000.00')
  })

  it('收入侧 hiddenColumns 命中时对应项不渲染，支出侧与状态保留', () => {
    const row = forecastRowOf(RAW_ROW)
    const hidden = new Set([
      'revenueOriginalAmount', 'revenueConfirmedAmount', 'revenueRemainingAmount',
      'revenueLatestAmount', 'revenueDeviationAmount', 'expectedBalanceAmount',
      'confirmedBalanceAmount', 'resultStateText',
    ])
    const keys = buildForecastKv(row, hidden).map((x) => x.k)
    expect(keys).toContain('经营核算状态')
    expect(keys).toContain('支出合计')
    expect(keys).toContain('原始预估支出')
    expect(keys).not.toContain('原始预估收入')
    expect(keys).not.toContain('已确认收入')
    expect(keys).not.toContain('预计结余')
    expect(keys).not.toContain('经营结果判定')
  })

  it('核算状态/结果色档', () => {
    expect(accountingStateTone('completed')).toBe('up')
    expect(accountingStateTone('pending')).toBe('warn')
    expect(accountingStateTone('running')).toBe('info')
    expect(resultStateTone('profit')).toBe('up')
    expect(resultStateTone('loss')).toBe('down')
    expect(resultStateTone('settlement_missing')).toBe('warn')
  })
})

describe('项目全期预估数据层', () => {
  beforeEach(() => {
    getMock.mockReset()
    postMock.mockReset()
    for (const k of Object.keys(FORECAST_ROWS)) delete FORECAST_ROWS[k]
    for (const k of Object.keys(FORECAST_HIDDEN)) delete FORECAST_HIDDEN[k]
  })

  it('读口保存行与 hiddenColumns；缺键字段归一为空串/false', async () => {
    getMock.mockResolvedValue(ok({
      rows: [{ project: 'PRJ-FC-1', accountingState: 'pending', expenseConfirmedAmount: '30000.00' }],
      hiddenColumns: { projectForecast: ['revenueOriginalAmount', 'revenueAdjustments'] },
    }))
    const row = await loadProjectForecast('PRJ-FC-1')
    expect(getMock.mock.calls[0]?.[0]).toBe('/projectForecast?project=PRJ-FC-1')
    expect(FORECAST_HIDDEN['PRJ-FC-1']).toEqual(['revenueOriginalAmount', 'revenueAdjustments'])
    expect(row?.expenseConfirmedAmount).toBe('30000.00')
    expect(row?.revenueOriginalAmount).toBe('')
    expect(row?.revenueOriginalKnown).toBe(false)
    expect(row?.revenueAdjustments).toEqual([])
    expect(FORECAST_ROWS['PRJ-FC-1']?.projectName).toBe('')
  })

  it('三个写动作路径/载荷正确且写后重读', async () => {
    getMock.mockResolvedValue(ok({ rows: [RAW_ROW], hiddenColumns: {} }))
    postMock.mockResolvedValue(ok(RAW_ROW))
    await saveForecastOriginal('PRJ-FC-1', { kind: 'revenue', amount: '100000', unknown: false, basis: '合同' })
    expect(postMock.mock.calls[0]?.[0]).toBe('/projectForecast/original')
    expect(postMock.mock.calls[0]?.[1]).toMatchObject({ project: 'PRJ-FC-1', kind: 'revenue', amount: '100000', unknown: false, basis: '合同' })
    await adjustForecastRemaining('PRJ-FC-1', { kind: 'revenue', unknown: true, basis: '待定' })
    expect(postMock.mock.calls[1]?.[0]).toBe('/projectForecast/remaining')
    expect(postMock.mock.calls[1]?.[1]).toMatchObject({ unknown: true, basis: '待定' })
    await confirmForecastItem('PRJ-FC-1', { item: 'other_expense', basis: '无其他费用' })
    expect(postMock.mock.calls[2]?.[0]).toBe('/projectForecast/confirm')
    expect(postMock.mock.calls[2]?.[1]).toMatchObject({ project: 'PRJ-FC-1', item: 'other_expense', basis: '无其他费用' })
    expect(getMock).toHaveBeenCalledTimes(3)
    expect(FORECAST_ROWS['PRJ-FC-1']?.revenueOriginalAmount).toBe('100000.00')
  })

  it('写失败抛后端消息', async () => {
    postMock.mockResolvedValue({ code: 'ACC-0002', message: '原始预估已录入，不可覆盖', data: null })
    await expect(saveForecastOriginal('PRJ-FC-1', {
      kind: 'revenue', amount: '1', unknown: false, basis: '重复',
    })).rejects.toThrow('原始预估已录入，不可覆盖')
  })
})
