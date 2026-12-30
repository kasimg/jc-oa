// @vitest-environment jsdom
// 保密区薪酬管理 (V333) 前端单源: 路径前缀改写 / 导出前缀 / 菜单可见性 (默认只人事可见)
import { afterEach, describe, expect, it } from 'vitest'
import { filterMenuGroups, flattenMenuGroups, menuVisible, MENU_GROUPS } from '@/menus'
import { currentPayrollZone, payrollExportName, payrollScopedPath } from '@/utils/payrollApi'

const originalPath = window.location.pathname

afterEach(() => {
  window.history.replaceState({}, '', originalPath)
})

function visit(path: string): void {
  window.history.replaceState({}, '', path)
}

describe('保密区薪酬管理菜单与权限', () => {
  it('菜单位于人力资源管理中心组末尾 (2026-12-23 自财务组挪入), 名称/路径/锁图标正确', () => {
    const center = MENU_GROUPS.find((g) => g.title === '人力资源管理中心')
    if (!center) throw new Error('测试前置不满足: 缺人力资源管理中心组')
    const names = center.items.map((i) => i.name)
    expect(names[names.length - 1]).toBe('payroll-confidential')
    const fin = MENU_GROUPS.find((g) => g.title === '财务')
    expect(fin?.items.map((i) => i.name)).not.toContain('payroll-confidential')
    const hit = flattenMenuGroups().find((x) => x.item.name === 'payroll-confidential')
    expect(hit?.group.title).toBe('人力资源管理中心')
    expect(hit?.item.title).toBe('保密区薪酬管理')
    expect(hit?.item.path).toBe('/payroll-confidential')
  })

  it('菜单键 menu:payroll-confidential: 有键可见, 无键不可见, 管理员通配可见', () => {
    expect(menuVisible(['payroll-confidential'], 'payroll-confidential')).toBe(true)
    expect(menuVisible(['payroll'], 'payroll-confidential')).toBe(false)
    expect(menuVisible(['*'], 'payroll-confidential')).toBe(true)
    const groups = filterMenuGroups(['payroll-confidential'])
    const visible = groups.flatMap((g) => g.items.map((i) => i.name))
    expect(visible).toEqual(['payroll-confidential'])
  })
})

describe('payrollScopedPath / payrollExportName — 保密区路由前缀', () => {
  it('普通 /payroll 路由: 路径与导出文件名不变', () => {
    visit('/payroll')
    expect(currentPayrollZone()).toBe('normal')
    expect(payrollScopedPath('/payroll/items')).toBe('/payroll/items')
    expect(payrollScopedPath('/approval/candidates')).toBe('/approval/candidates')
    expect(payrollExportName('月度计薪单_2026_11.xlsx')).toBe('月度计薪单_2026_11.xlsx')
  })

  it('保密区路由: /payroll/* 改走镜像前缀, 导出名加「保密区」前缀', () => {
    visit('/payroll-confidential')
    expect(currentPayrollZone()).toBe('confidential')
    expect(payrollScopedPath('/payroll/items')).toBe('/payroll-confidential/items')
    expect(payrollScopedPath('/payroll/monthly/export?x=1')).toBe('/payroll-confidential/monthly/export?x=1')
    expect(payrollScopedPath('/approval/candidates')).toBe('/approval/candidates')
    expect(payrollExportName('月度计薪单_2026_11.xlsx')).toBe('保密区月度计薪单_2026_11.xlsx')
  })
})