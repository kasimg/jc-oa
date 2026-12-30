// 菜单管理数据层单测 (L01 只读化, 2026-10-02) — 原站 sys/menu 编辑语义按用户裁决
// 「不要做任何有关停用菜单的逻辑」整体删除: 启停/排序/表单/删除/补齐/恢复默认/留痕的
// 五条「侧边栏已生效」断言随之退役, 本文件钉住的改为「只读现状 + 写逻辑零残留」。
// 2026-10-21: 权限树出厂恒空 (演示行清出 src)，菜单树改为按权限树 computed 现派生 ——
// 本测的树内容一律由夹具/自造权限树注入，不再直接 mutate 菜单数组。
import { readFileSync } from 'node:fs'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { PERM_TREE } from '@/data/perm-tree'
import * as sysmenu from '@/data/sysmenu'
import { MENU_PAGES, MENU_TREE, isMenuGroup, menuGroups, pageOf, roleNamesOf } from '@/data/sysmenu'
import { injectSystemBaseline } from './fixtures/system-baseline'

/** 自造小树: 两个分组三个入口 (分组号由派生现算, 与权限树 grp 键无关) */
function seedPermTree(): void {
  PERM_TREE.splice(0, PERM_TREE.length,
    { k: 'grp:G1', t: '主业务', group: true, children: [{ k: 'menu:dashboard', t: '工作台' }, { k: 'menu:customers', t: '客户管理' }] },
    { k: 'grp:G2', t: '财务', group: true, children: [{ k: 'menu:ar', t: '收款管理 AR' }] },
  )
}

let restore: (() => void) | null = null

/** 灌夹具基线树 (要全量分组与角色引用时用) */
function useBaseline(): void {
  restore = injectSystemBaseline()
}

afterEach(() => {
  restore?.()
  restore = null
  PERM_TREE.splice(0, PERM_TREE.length)
})

describe('sysmenu 菜单管理数据层 (只读派生)', () => {
  beforeEach(seedPermTree)

  it('全量基线: 页面注册表与权限树同源, 现状树按权限树出全部分组', () => {
    useBaseline()
    expect(MENU_PAGES.value.length).toBeGreaterThan(40)
    // 工作台页已退役 (2026-11-15): 后端 sys_menu 行仍在, 注册表保留该键但落点折到员工中心
    expect(pageOf('dashboard')).toMatchObject({ name: '工作台', url: '/mine' })
    expect(pageOf('mine')).toMatchObject({ url: '/mine' })
    expect(menuGroups().map((g) => g.group.name)).toEqual(['主业务', '财务', '人事', '行政', '流程审批', '组织与配置'])
  })

  it('节点无启停态: 现状树每一行都不带 enabled (假逻辑字段清零)', () => {
    useBaseline()
    expect(MENU_TREE.value.every((n) => !('enabled' in n))).toBe(true)
  })

  it('派生跟随权限树: 树空则菜单空, 换一棵树立刻是一棵新菜单 (不再有烘死的现状树)', () => {
    expect(menuGroups().map((g) => g.group.name)).toEqual(['主业务', '财务'])
    PERM_TREE.splice(0, PERM_TREE.length,
      { k: 'grp:G9', t: '只有一组', group: true, children: [{ k: 'menu:assets', t: '资产管理' }] })
    expect(menuGroups().map((g) => g.group.name)).toEqual(['只有一组'])
    PERM_TREE.splice(0, PERM_TREE.length)
    expect(MENU_TREE.value).toEqual([])
    expect(menuGroups()).toEqual([])
  })

  it('分组视图: 顶层按 ord 序 + 组内按 ord 序', () => {
    const g1 = menuGroups()[0]
    expect(g1.items.map((n) => n.name)).toEqual(['工作台', '客户管理'])
    expect(menuGroups().map((g) => g.group.name)).toEqual(['主业务', '财务'])
  })

  it('分组判定与角色引用: isMenuGroup 区分分组/入口, roleNamesOf 从 SYS_ROLES 的 menu:xxx 勾选现算', () => {
    useBaseline()
    expect(isMenuGroup(MENU_TREE.value.find((n) => n.id.startsWith('G'))!)).toBe(true)
    expect(isMenuGroup(MENU_TREE.value.find((n) => n.path === 'dashboard')!)).toBe(false)
    expect(roleNamesOf('dashboard')).toContain('管理员')
    expect(roleNamesOf('nosuch')).toBe('')
  })

  it('写逻辑清零: 数据层导出面不再携带启停/排序/增删/补齐/恢复/校验/留痕 (原「侧边栏已生效」回显成历史)', () => {
    for (const gone of [
      'MENU_LOGS',
      'toggleMenuNode',
      'moveMenuNode',
      'applyMenuForm',
      'saveMenuNode',
      'deleteMenuNode',
      'fillUnboundMenuPages',
      'restoreDefaultMenuOrder',
      'validateTree',
      'unboundPages',
      'orphanGroupNames',
      'MENU_ICON_OPTIONS',
    ]) {
      expect(sysmenu).not.toHaveProperty(gone)
    }
  })

  it('菜单管理页签为只读清单: 无「侧边栏已生效」回显、无编辑入口、无变更记录区 (页头说明句 2026-11-02 提示文案精简退役)', () => {
    const tab = readFileSync('src/components/SysMenuTab.vue', 'utf8')
    expect(tab).not.toContain('侧边栏已生效')
    expect(tab).not.toContain('变更记录')
    expect(tab).not.toContain('SysMenuModal')
    expect(tab).not.toContain('停用整组')
  })
})
