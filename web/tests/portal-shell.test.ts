// 门户壳可见性口径单测 (F141, SRC biz/portal.js portalAreaOff/portalPathOff + biz/supplier.js pendingSupplierPath)
// 纯逻辑钉住: 灰项原因、待完善钉资料页、受限判定与主站 F59 横幅同源、档案缺失中性放行
import { describe, expect, it } from 'vitest'
import {
  portalAreaOff,
  portalBlockedText,
  portalNav,
  portalNavOn,
  portalPathOff,
  pendingSupplierPath,
  portalState,
} from '@/biz/portal'
import type { Supplier } from '@/data/suppliers'

function sup(d: Partial<Supplier>): Supplier {
  return {
    id: 'S-T', name: '测试供应商', status: '启用', type: '企业',
    creditExp: '', licenseExp: '', idExp: '', legalIdExp: '', ...d,
  } as Supplier
}

const OFF = { blocked: false, pending: false }
const BLOCKED = { blocked: true, pending: false }
const PENDING = { blocked: false, pending: true }

describe('F141 portalAreaOff (SRC portalAreaOff)', () => {
  it('home/profile 恒开放; pending 时项目/结算灰掉并写明原因', () => {
    expect(portalAreaOff('home', PENDING)).toBe('')
    expect(portalAreaOff('profile', PENDING)).toBe('')
    expect(portalAreaOff('projects', PENDING)).toBe('我方确认你的资料之后开放')
    expect(portalAreaOff('settle', PENDING)).toBe('我方确认你的资料之后开放')
  })
  it('blocked 不灰项目/结算 (SRC 只停 area=work 的产量填报, 本仓已裁) —— 结算停了单会卡死在待确认', () => {
    expect(portalAreaOff('projects', BLOCKED)).toBe('')
    expect(portalAreaOff('settle', BLOCKED)).toBe('')
    expect(portalAreaOff('projects', OFF)).toBe('')
  })
})

describe('F141 portalPathOff / portalNavOn (SRC portalPathOff/portalNavOn)', () => {
  it('详情页 /portal/projects/:id 落 projects 区判; 带 query 也认', () => {
    expect(portalPathOff('/portal/projects/P1', PENDING)).toBe('我方确认你的资料之后开放')
    expect(portalPathOff('/portal/settle?tab=bill', PENDING)).toBe('我方确认你的资料之后开放')
    expect(portalPathOff('/portal/profile', PENDING)).toBe('')
  })
  it('非门户路径返回空串 (守卫不拦)', () => {
    expect(portalPathOff('/login', PENDING)).toBe('')
  })
  it('高亮: 首页只认精确匹配, 列表页认前缀', () => {
    const home = { path: '/portal', title: '首页', area: 'home' as const, exact: true }
    const proj = { path: '/portal/projects', title: '我的项目', area: 'projects' as const }
    expect(portalNavOn(home, '/portal')).toBe(true)
    expect(portalNavOn(home, '/portal/messages')).toBe(false)
    expect(portalNavOn(proj, '/portal/projects/P1')).toBe(true)
    expect(portalNavOn(proj, '/portal/profile')).toBe(false)
  })
  it('portalNav 把 off 写进每一项', () => {
    const groups = portalNav(PENDING)
    const flat = groups.flatMap((g) => g.items)
    expect(flat.find((i) => i.path === '/portal/settle')?.off).toBe('我方确认你的资料之后开放')
    expect(flat.find((i) => i.path === '/portal/profile')?.off).toBe('')
  })
})

describe('F141 pendingSupplierPath (SRC pendingSupplierPath)', () => {
  const rows = [sup({ id: 'S-0025', status: '待供应商完善' }), sup({ id: 'S001' })]
  it('待完善钉资料页; 启用不钉; sid 空/档案缺失不拦', () => {
    expect(pendingSupplierPath('S-0025', rows)).toBe('/portal/profile')
    expect(pendingSupplierPath('S001', rows)).toBe('')
    expect(pendingSupplierPath('', rows)).toBe('')
    expect(pendingSupplierPath('S-404', rows)).toBe('')
  })
})

describe('F141 portalState / portalBlockedText (与主站 F59 受限横幅同源)', () => {
  it('材料过期 → blocked (任一证过期即受限)', () => {
    expect(portalState(sup({ licenseExp: '2000-01-01' })).blocked).toBe(true)
    // 2026-10-30 并轨: 企业档证件行吃 legalIdExp, 个人档吃 idExp —— 两轨各钉一枚
    expect(portalState(sup({ legalIdExp: '2000-01-01' })).blocked).toBe(true)
    expect(portalState(sup({ type: '个人', licenseExp: '2099-01-01', idExp: '2000-01-01' })).blocked).toBe(true)
    expect(portalBlockedText(sup({ licenseExp: '2000-01-01' }))).toContain('营业执照 2000-01-01 已过期')
  })
  it('证齐全/临近到期都不是受限; 未维护不是受限 (个人档不出营业执照同口径)', () => {
    expect(portalState(sup({ licenseExp: '2099-01-01', idExp: '2099-01-01' })).blocked).toBe(false)
    expect(portalState(sup({ licenseExp: '', idExp: '' })).blocked).toBe(false)
  })
  it('受限只看真材料 (信用报告/营业执照/法人证件): 无合同台账可挂, 材料串里没有「供应商合同」(2026-11-07 合同行撤)', () => {
    // 三样真材料全正常 ⇒ 不受限 —— 合同域已删, 没有任何口径能把「没合同」算成受限
    expect(portalState(sup({ licenseExp: '2099-01-01', idExp: '2099-01-01', creditExp: '2099-01-01' })).blocked).toBe(false)
    const text = portalBlockedText(sup({ licenseExp: '2000-01-01', legalIdExp: '2000-01-01', creditExp: '2000-01-01' }))
    expect(text).toContain('营业执照 2000-01-01 已过期')
    expect(text).toContain('法人证件 2000-01-01 已过期')
    expect(text).toContain('信用报告 2000-01-01 已过期')
    expect(text).not.toContain('供应商合同')
  })
  it('待完善 → pending; 档案缺失双 false 中性放行', () => {
    expect(portalState(sup({ status: '待供应商完善' })).pending).toBe(true)
    expect(portalState(null)).toEqual({ blocked: false, pending: false })
  })
})
