// 字段权限登记簿展示映射单源钉测 (走查反馈): 键集合对齐 permission-policy.json fieldAcl 登记
// (14 readKey / 21 个去重 field), 值非空 —— 缺键时界面回退英文标识, 登记扩键须同步此表
import { describe, expect, it } from 'vitest'
import { FIELD_LABELS, READ_KEY_LABELS } from '@/biz/fieldAcl'

const READ_KEYS = [
  'bankAccounts', 'bankFlows', 'contracts', 'costs', 'custMap', 'customers', 'invoices',
  'projects', 'receivables', 'reimbursements', 'settleApplies', 'settleBills', 'suppliers',
  'assetItems', // B8a 资产域首键 (assetItems.projectName 唯一格, 其余三键无格不进登记簿)
]
const FIELDS = [
  'balance', 'amount', 'ar', 'ap', 'name', 'short', 'tax', 'price', 'bonus',
  'mid', 'end', 'capital', 'lastRevenue', 'revShare',
  'note', 'invoices', // B2 客户域新挂格 (note 备注 / invoices 开票资料, 均 VISIBLE)
  'customerName', 'customerShort', // B3 项目域新挂格 (客户全称 HIDE / 客户简称 VISIBLE, pm 基线=只能看简称)
  'supplierName', // B6 结算域新挂格 (settleApplies/settleBills 供应商名称, 登记默认 VISIBLE)
  'projName', // B7a 财务域新挂格 (bankFlows 项目归属, 登记默认 VISIBLE)
  'projectName', // B8a 资产域新挂格 (assetItems 使用项目, 登记默认 VISIBLE)
]

describe('biz/fieldAcl 登记簿展示文案', () => {
  it('readKey 覆盖登记簿 14 键, 无多余键', () => {
    expect(Object.keys(READ_KEY_LABELS).sort()).toEqual([...READ_KEYS].sort())
  })

  it('field 覆盖登记簿 21 个去重键, 无多余键', () => {
    expect(Object.keys(FIELD_LABELS).sort()).toEqual([...FIELDS].sort())
  })

  it('所有值非空中文文案', () => {
    for (const v of [...Object.values(READ_KEY_LABELS), ...Object.values(FIELD_LABELS)]) {
      expect(v.trim().length).toBeGreaterThan(0)
    }
  })
})
