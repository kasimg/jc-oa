// 业务时间线展示口径纯函数测试 (ticket 02): 筛选项词表、脱敏值渲染、原单据落点与变更/快照行视图。
import { describe, expect, it } from 'vitest'
import {
  TIMELINE_DOC_TYPE_OPTIONS, TIMELINE_KIND_OPTIONS, maskedValueText, timelineChangeViews,
  timelineDocLink, timelineDocText, timelineKindTone, timelineOccurredText, timelineProjectText,
  timelineSensitivityText, timelineSnapshotAmountViews, timelineValueText,
} from '@/biz/bizTimeline'

describe('biz/bizTimeline 筛选项与展示映射', () => {
  it('四类事件与九类单据筛选项 (码值与服务端枚举一致)', () => {
    expect(TIMELINE_KIND_OPTIONS.map((o) => o.v)).toEqual([
      'SOURCE_DOC', 'FIELD_CHANGE', 'STATUS_CHANGE', 'CONFIRM_SNAPSHOT',
    ])
    expect(TIMELINE_KIND_OPTIONS.map((o) => o.t)).toEqual([
      '原始凭证及识别结果', '字段变更', '状态流转', '对账确认快照',
    ])
    expect(TIMELINE_DOC_TYPE_OPTIONS.map((o) => o.v)).toEqual([
      'customer_settlement', 'sales_invoice', 'receivable', 'receipt', 'settle_apply',
      'settle_bill', 'settle_payment', 'reconcile_diff', 'reconcile_confirm',
    ])
    expect(TIMELINE_DOC_TYPE_OPTIONS.find((o) => o.v === 'settle_bill')?.t).toBe('结算单')
  })

  it('事件色档与敏感分类文案', () => {
    expect(timelineKindTone('SOURCE_DOC')).toBe('info')
    expect(timelineKindTone('FIELD_CHANGE')).toBe('warn')
    expect(timelineKindTone('STATUS_CHANGE')).toBe('teal')
    expect(timelineKindTone('CONFIRM_SNAPSHOT')).toBe('up')
    expect(timelineKindTone('OTHER')).toBe('mute')
    expect(timelineSensitivityText('AMOUNT')).toBe('金额')
    expect(timelineSensitivityText('TIME_ATTRIBUTION')).toBe('时间归属')
    expect(timelineSensitivityText('PROJECT_ATTRIBUTION')).toBe('项目归属')
    expect(timelineSensitivityText('NONE')).toBe('非关键')
    expect(timelineSensitivityText('CUSTOM_X')).toBe('CUSTOM_X')
  })

  it('值文本: 空值出 —, 对象缩进 JSON; 脱敏空值显已隐藏, 占位星号原样', () => {
    expect(timelineValueText(null)).toBe('—')
    expect(timelineValueText(undefined)).toBe('—')
    expect(timelineValueText('')).toBe('—')
    expect(timelineValueText('100.00')).toBe('100.00')
    expect(timelineValueText(12)).toBe('12')
    expect(timelineValueText({ amount: '88.00' })).toBe('{\n  "amount": "88.00"\n}')
    expect(maskedValueText(null, true)).toBe('已隐藏')
    expect(maskedValueText('***', true)).toBe('***')
    expect(maskedValueText(null, false)).toBe('—')
  })

  it('行文案: 业务发生日缺失待核实; 单据身份带版本; 项目名（编号）', () => {
    expect(timelineOccurredText({ occurredOn: '' })).toBe('待核实')
    expect(timelineOccurredText({ occurredOn: '2026-11-01' })).toBe('2026-11-01')
    expect(timelineDocText({ docType: 'sales_invoice', docTypeText: '销项发票', docCode: 'INV-001', docVersion: 3 }))
      .toBe('销项发票 INV-001（v3）')
    expect(timelineDocText({ docType: 'receipt', docId: '91' })).toBe('receipt 91')
    expect(timelineProjectText({ projectName: '项目A', projectCode: 'PRJ-A' })).toBe('项目A（PRJ-A）')
    expect(timelineProjectText({ projectName: '项目A', projectCode: '' })).toBe('项目A')
    expect(timelineProjectText({ projectName: '', projectCode: 'PRJ-A' })).toBe('PRJ-A')
    expect(timelineProjectText({ projectName: '', projectCode: '' })).toBe('')
  })

  it('原单据落点: 既有页深链, 对账侧暂无原单页返回 null', () => {
    expect(timelineDocLink({ docType: 'sales_invoice', docCode: 'INV-1' })).toBe('/invoices')
    expect(timelineDocLink({ docType: 'receivable', docCode: 'AR-1' })).toBe('/ar')
    expect(timelineDocLink({ docType: 'receipt', docCode: 'RC-1' })).toBe('/ar')
    expect(timelineDocLink({ docType: 'customer_settlement', docCode: 'CS-1' })).toBe('/projects')
    expect(timelineDocLink({ docType: 'settle_apply', docCode: 'SA-2608-006' })).toBe('/settle?id=SA-2608-006')
    expect(timelineDocLink({ docType: 'settle_apply', docCode: '' })).toBe('/settle')
    expect(timelineDocLink({ docType: 'settle_bill', docCode: 'SB-2608-S001' })).toBe('/settle?billId=SB-2608-S001')
    expect(timelineDocLink({ docType: 'settle_bill', docCode: '' })).toBe('/settle?tab=bill')
    expect(timelineDocLink({ docType: 'settle_payment', docCode: 'SB-1' })).toBe('/settle?tab=bill')
    expect(timelineDocLink({ docType: 'settle_apply', docCode: 'SA 1&2' })).toBe('/settle?id=SA%201%262')
    expect(timelineDocLink({ docType: 'reconcile_diff', docCode: 'RD-1' })).toBeNull()
    expect(timelineDocLink({ docType: 'reconcile_confirm', docCode: 'RC-1' })).toBeNull()
  })

  it('字段变更/快照金额视图: 敏感分类译中文, 脱敏项不还原原值', () => {
    const changes = timelineChangeViews([
      { field: 'amount', label: '金额', sensitivity: 'AMOUNT', before: '100.00', after: '120.00', masked: false },
      { field: 'amount', label: '金额', sensitivity: 'AMOUNT', before: null, after: '***', masked: true },
    ])
    expect(changes[0]).toEqual({
      key: 'amount-0', label: '金额', field: 'amount', before: '100.00', after: '120.00', sensitivity: '金额', masked: false,
    })
    expect(changes[1]).toMatchObject({ before: '已隐藏', after: '***', masked: true })
    const amounts = timelineSnapshotAmountViews([
      { label: '票面价税合计', field: 'amount', value: '80.00', sensitivity: 'AMOUNT', masked: false },
      { label: '客户金额', field: 'customerAmount', value: null, sensitivity: 'AMOUNT', masked: true },
    ])
    expect(amounts[0]).toMatchObject({ label: '票面价税合计', value: '80.00', sensitivity: '金额', masked: false })
    expect(amounts[1]).toMatchObject({ value: '已隐藏', sensitivity: '金额', masked: true })
  })
})
