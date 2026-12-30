// F150（甲方 0923-2#7）侧边栏一级分组折叠 — groupOpen 口径断言（照 SRC nav.js groupOpen 逐条）+ 钉住分组名
import { describe, expect, it } from 'vitest'
import { DEFAULT_OPEN_GROUP, RAIL_OPEN_KEY, groupOpen } from '@/layouts/railCollapse'
import { MENU_GROUPS } from '@/menus'

const GROUPS = ['主业务', '流程审批', '财务', '组织与配置', '员工']

describe('groupOpen 口径（SRC nav.js 同源）', () => {
  it('无存档无当前页：主业务展开，其余全部折叠', () => {
    expect(groupOpen('主业务', { groups: GROUPS })).toBe(true)
    for (const g of GROUPS.slice(1)) expect(groupOpen(g, { groups: GROUPS })).toBe(false)
  })

  it('人手 toggle 过的按存档——手动折叠立即生效 (2026-11-04 放开当前组强制展开)', () => {
    const saved = { 主业务: false, 员工: true }
    expect(groupOpen('主业务', { saved, groups: GROUPS })).toBe(false)
    expect(groupOpen('员工', { saved, groups: GROUPS })).toBe(true)
    expect(groupOpen('财务', { saved, groups: GROUPS })).toBe(false) // 没记录的仍走默认
  })

  it('当前页所在分组不再强制展开（2026-11-04 放开）——存档记着折叠就收着，跳转自动展开由 MainLayout watch 兜', () => {
    const saved = { 财务: false }
    expect(groupOpen('财务', { saved, groups: GROUPS })).toBe(false)
  })

  it('「主业务」被改了名：默认展开兜底为排第一的那组（按显示顺序）', () => {
    const groups = ['客户与项目', '财务', '组织与配置']
    expect(groupOpen('客户与项目', { groups })).toBe(true)
    expect(groupOpen('财务', { groups })).toBe(false)
  })

  it('存档缺记录的组（新增分组）走默认规则：非默认组折叠', () => {
    const saved = { 主业务: true }
    expect(groupOpen('行政', { saved, groups: [...GROUPS, '行政'] })).toBe(false)
  })
})

describe('钉住约定', () => {
  it('MENU_GROUPS 里存在「主业务」分组——分组名一改，默认展开判定会悄悄失效（行备注明示要钉）', () => {
    expect(MENU_GROUPS.some(g => g.title === DEFAULT_OPEN_GROUP)).toBe(true)
  })

  it('存档键带本仓域前缀，且不复用会话键', () => {
    expect(RAIL_OPEN_KEY).toMatch(/^oa-copy\./)
    expect(RAIL_OPEN_KEY).not.toBe('oa-copy.session')
  })
})
