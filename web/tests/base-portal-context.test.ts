import { describe, expect, it } from 'vitest'
import {
  canSwitchPortalBase,
  resolveBaseSelection,
  type BasePortalContextView,
} from '../base-portal/src/context'

const baseA = { id: '1', deptId: '10', code: 'BJ', baseName: '北京基地', status: 1, operatingEnabled: true }
const baseB = { id: '2', deptId: '20', code: 'SH', baseName: '上海基地', status: 1, operatingEnabled: true }

describe('基地门户基地切换与单基地锁死逻辑', () => {
  it('单基地账号锁死所属基地，忽略伪造/越权 baseId', () => {
    const ctx: BasePortalContextView = {
      scopeMode: 'DEFAULT',
      canSwitchBase: false,
      defaultBaseId: '1',
      portalRole: 'employee',
      bases: [baseA],
      permissions: ['baseoperating.view'],
      zone: 2,
    }
    expect(canSwitchPortalBase(ctx)).toBe(false)
    expect(resolveBaseSelection(ctx, '2')).toBe('1')
    expect(resolveBaseSelection(ctx, '')).toBe('1')
  })

  it('总部兼管多基地账号可切换至授权列表内的任意基地，越权基地回退默认基地', () => {
    const ctx: BasePortalContextView = {
      scopeMode: 'SPECIFIED',
      canSwitchBase: true,
      defaultBaseId: '1',
      portalRole: 'hq_multi',
      bases: [baseA, baseB],
      permissions: ['baseoperating.view', 'baseoperating.expense'],
      zone: 2,
    }
    expect(canSwitchPortalBase(ctx)).toBe(true)
    expect(resolveBaseSelection(ctx, '2')).toBe('2')
    expect(resolveBaseSelection(ctx, '999')).toBe('1')
    expect(resolveBaseSelection(ctx, '')).toBe('1')
  })

  it('无可用基地时返回空字符串（fail-closed）', () => {
    const ctx: BasePortalContextView = {
      scopeMode: 'NONE',
      canSwitchBase: false,
      defaultBaseId: null,
      portalRole: 'employee',
      bases: [],
      permissions: [],
      zone: 2,
    }
    expect(canSwitchPortalBase(ctx)).toBe(false)
    expect(resolveBaseSelection(ctx, '1')).toBe('')
  })
})
