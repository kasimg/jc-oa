// @vitest-environment jsdom
// UI10 · 系统管理「菜单管理」页头停用菜单汇总 (问题汇总 :185, oa-src 3f80cd7 10-14 甲方拍板)。
// 口径: 整组停用只报组一次 (组内被级联的入口不逐条列)、停用入口带所在组名、全启用 = 提示不常驻;
// 「停用」定义以菜单数据现值为准 (后端 sys_menu.status → /sysadmin/roles tree 行 enabled, mock 种子无停用行)。
// L01 只读纪律不动: 纯展示, 不加启停。(挂载收在唯一 createApp helper 里, vue/one-component-per-file 按调用点计数)
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import SysMenuTab from '@/components/SysMenuTab.vue'
import { PERM_TREE, type PermNode } from '@/data/perm-tree'
import { disabledMenuNodes, disabledMenuText } from '@/data/sysmenu'
import { injectSystemBaseline } from './fixtures/system-baseline'

/** 合成树: 不碰 PERM_TREE 单例的纯函数用例输入 */
function tree(): PermNode[] {
  return [
    { k: 'grp:G1', t: '主业务', group: true, children: [
      { k: 'menu:projects', t: '项目管理', children: [] },
      { k: 'menu:assets', t: '资产', enabled: false, children: [] },
    ] },
    { k: 'grp:G2', t: '知识库', group: true, enabled: false, children: [
      { k: 'menu:kb', t: '知识条目', enabled: false, children: [] },
    ] },
  ]
}

function mountTab(): { host: HTMLElement, app: VueApp } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(SysMenuTab)
  app.mount(host)
  return { host, app }
}

describe('disabledMenuNodes UI10 口径', () => {
  it('整组停用只报组一次, 组里被级联停用的入口不逐条列; 零散停用入口带所在组名', () => {
    expect(disabledMenuNodes(tree())).toEqual([
      { name: '资产', group: '主业务' },
      { name: '知识库', wholeGroup: true },
    ])
  })

  it('启用行与缺 enabled 键 (mock 种子现状) 都不算停用 → 空数组, 提示不常驻', () => {
    expect(disabledMenuNodes([{ k: 'grp:G1', t: '主业务', group: true, children: [{ k: 'menu:projects', t: '项目管理' }] }])).toEqual([])
    expect(disabledMenuNodes([])).toEqual([])
  })

  it('mock 种子现值无停用行 (现网口径: 汇总条不应常驻)', () => {
    expect(disabledMenuNodes()).toEqual([])
  })

  it('点名串: 组级「（整组）」、入口级「（在「xx」组）」、顿号相连', () => {
    expect(disabledMenuText(disabledMenuNodes(tree()))).toBe('资产（在「主业务」组）、知识库（整组）')
  })
})

describe('UI10 真轨接线与页头渲染', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  it('API 轨: /sysadmin/roles tree 行 enabled=false 原地灌进 PERM_TREE → 汇总命中', async () => {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'auth')
    const envelope = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } => ({
      ok: true,
      json: async () => ({ code: 'OK', message: '成功', data }),
    })
    vi.stubGlobal('fetch', vi.fn(async (url: string) => {
      if (String(url).endsWith('/api/sysadmin/users')) return envelope({ users: [] })
      return envelope({
        tree: [{ k: 'grp:G2', t: '知识库', group: true, enabled: false, children: [{ k: 'menu:kb', t: '知识条目', enabled: false }] }],
        roles: [],
        bases: [],
      })
    }))
    const mod = await import('@/data/sysadmin')
    await mod.ensureSysadmin()
    const { PERM_TREE: fresh } = await import('@/data/perm-tree')
    const { disabledMenuNodes: disabled } = await import('@/data/sysmenu')
    expect(fresh[0]?.enabled).toBe(false)
    expect(disabled()).toEqual([{ name: '知识库', wholeGroup: true }])
  })

  it('页头汇总条: 有停用才渲染, 点名整组与组内入口; 复原后不渲染', async () => {
    const restoreBaseline = injectSystemBaseline() // 权限树出厂恒空 (2026-10-21): 页头条要有树才有停用可点名
    const g1 = PERM_TREE[0]
    try {
      g1.enabled = false
      const { host, app } = mountTab()
      await nextTick()
      expect(host.textContent).toContain('个菜单处于')
      expect(host.textContent).toContain('主业务（整组）')
      app.unmount()
      host.remove()

      delete g1.enabled
      const idle = mountTab()
      await nextTick()
      expect(idle.host.textContent).not.toContain('个菜单处于')
      idle.app.unmount()
      idle.host.remove()
    } finally {
      restoreBaseline()
    }
  })
})
