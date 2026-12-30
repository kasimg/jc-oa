// @vitest-environment jsdom
// U10 / 【权限闸口】L3 前端权限落地的单测。三层各钉一件事:
//   ① 菜单过滤 (src/menus.ts 的纯函数) —— 无权菜单项不渲染、空组连组标题一起收;
//   ② 路由守卫 (src/router/index.ts) —— 菜单藏了手打 URL 也进不去, 重定向回该角色第一个可见页,
//      不新建 403 页, 且「要去的正是落地页」放行 (pa 项目助理没工作台授权, 否则重定向自环);
//   ③ 按钮一律不灰化不隐藏 (甲方 0923-3#4) —— 用源码扫描钉住「权限判定只出现在侧栏那枚气泡」,
//      任何人在视图层写 `v-if="hasPoint(...)"`/`:disabled="!hasPoint(...)"` 都是第二真相, 直接红。
// 会话 menus 一律取真库链实测形状 (dev PG oa_copy 上 GET /api/sysadmin/me 的 role.menus)。
// **mock 轨恒放行**: 这一轨没有后端没有 RoleView, 拿不到 menus 时必须全渲染 (登记行原样带这句防假红)。
import { beforeAll, describe, expect, it, vi } from 'vitest'
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
import { createPinia } from 'pinia'
import { createApp } from 'vue'

// C7 退役: 缺省=全实 API, 本测的守卫腿只验前端本地判定, 固定显式 'mock' 轨免得导航时真打接口
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import App from '@/App.vue'
import { MENU_GROUPS, filterMenuGroups, homePath, isAdmin, menuVisible, visibleMenuCount } from '@/menus'
import { router } from '@/router'
import { toasts } from '@/stores/toast'

/** 真库链实测: role 3「项目负责人」(pm) 的可见键 (2026-10-30 V189: 非供应商角色一律追加 menu:task/page:task;
 *  2026-11-15 起 workreport 菜单键退役, dashboard 菜单项随工作台退役删掉 —— 两键后端仍投影,
 *  前端无对应菜单项 = 不渲染) */
const PM = [
  'dashboard', 'projects', 'board', 'boardfin', 'suppliers', 'settle', 'rdproj', 'reim',
  'messages', 'mine', 'flowrec', 'adminres',
  'kb', 'project', 'supplier',
  'task', 'workreport',
]
/** 真库链实测: role 11「项目助理」(pa) —— 只有 projects, 连工作台都没授权 (V189 起 + 任务中心;
 *  P1 两代键投影: 继承 employee 载体 menu:attend 补发 attendance; workreport 键同上已无菜单项) */
const PA = ['projects', 'project', 'task', 'workreport', 'attendance']
/** 后端 sys_menu 目录里没有的键 = 本仓自造页, 只有管理员看得见 */
const NOT_IN_CATALOG = ['acctsubject']

const ALL_NAMES = MENU_GROUPS.flatMap((g) => g.items.map((i) => i.name))

function names(menus: string[] | undefined): string[] {
  return filterMenuGroups(menus).flatMap((g) => g.items.map((i) => i.name))
}

describe('菜单过滤 (L3 纯函数)', () => {
  it('拿不到 menus 的轨 (mock 轨/老会话/me 回灌失败) 全渲染 = 恒放行', () => {
    expect(names(undefined)).toEqual(ALL_NAMES)
    expect(filterMenuGroups(undefined).length).toBe(6) // 2026-11-05 追加: 6 组终态 (个人中心/主业务/财务/行政/人力资源管理中心/系统)
    expect(visibleMenuCount(undefined)).toBe(42) // 个人中心6+主业务8+财务14+行政3+中心10+系统1 (2026-12-29 任务量填报 +1)
    expect(menuVisible(undefined, 'sysadmin')).toBe(true)
  })

  it('管理员的 ["*"] 与放行同效, 不是「一张 42 项清单」', () => {
    expect(names(['*'])).toEqual(ALL_NAMES)
    expect(visibleMenuCount(["*"])).toBe(42)
  })

  it('isAdmin: 只有 menus 含 "*" 才是管理员; undefined = 拿不到权限上下文, 一律非管理员', () => {
    expect(isAdmin(['*'])).toBe(true)
    expect(isAdmin(['payroll'])).toBe(false)
    expect(isAdmin([])).toBe(false)
    expect(isAdmin(undefined)).toBe(false)
    // 管理员通配对任意键都可见 (含本仓自造页/目录里没有的键)
    expect(menuVisible(['*'], '任意键')).toBe(true)
    expect(menuVisible(['*'], NOT_IN_CATALOG[0])).toBe(true)
    // 非管理员逐点不变: 无该键仍隐藏
    expect(menuVisible(['payroll'], 'sysadmin')).toBe(false)
  })

  it('项目负责人 (role 3): 客户管理/看板并入后的容器余项与财务组除报销都不渲染, 空组连组标题一起收', () => {
    expect(names(PM)).toEqual([
      'mine', 'workreport', 'messages', 'task', // 个人中心 (工作汇报 2026-12-24 升一级菜单)
      'projects', 'suppliers', 'settle', // 主业务 (工作台 2026-11-15 退役; board/boardfin 并进 projects 容器)
      'reim',
    ])
    expect(visibleMenuCount(PM)).toBe(8)
    const groups = filterMenuGroups(PM)
    expect(groups.map((g) => g.title)).toEqual(
      ['个人中心', '主业务', '财务'])
    // 行政组两项 pm 都没授权 → 整组不出现 (不是「组还在、项空着」)
    expect(groups.some((g) => g.title === '行政')).toBe(false)
    expect(groups.some((g) => g.title === '人力资源管理中心')).toBe(false)
    expect(groups.find((g) => g.title === '个人中心')!.items.map((i) => i.name)).toEqual(['mine', 'workreport', 'messages', 'task'])
  })

  it('隐藏页不参与侧边栏过滤: pm 有 contracts 授权也不出现在菜单里, 但路由仍进得去 (flowform 已随 V169 退役)', () => {
    expect(names(PM)).not.toContain('contracts')
    expect(names(['*'])).not.toContain('bank')
    expect(menuVisible(['*'], 'contracts')).toBe(true)
  })

  it('空权限表 = 一个都不给看 (不是「拿不到」), 与放行分支必须分开', () => {
    expect(filterMenuGroups([])).toEqual([])
    expect(visibleMenuCount([])).toBe(0)
    expect(menuVisible([], 'dashboard')).toBe(false)
  })

  it('后端目录里没有的键: 除管理员外一律不渲染, 前端不给它编造可见性', () => {
    for (const key of NOT_IN_CATALOG) {
      expect(menuVisible(PM, key)).toBe(false)
      expect(menuVisible(['finance'], key)).toBe(false)
      expect(menuVisible(['*'], key)).toBe(true)
    }
  })

  it('落地页 = 该角色第一个可见菜单 (2026-12-24 起工作汇报为个人中心一级菜单: pm 落 /mine; pa 首可见 workreport 落 /reports)', () => {
    expect(homePath(PM)).toBe('/mine')
    expect(homePath(PA)).toBe('/reports')
    expect(homePath(undefined)).toBe('/mine')
    expect(homePath([])).toBe('/')
  })
})

describe('路由守卫 (手打 URL 也进不去, 不新建 403 页)', () => {
  const app = createApp(App)
  app.use(createPinia())
  app.use(router)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  // 挂载即触发首次导航 (未登录被守卫送往 /login, 懒加载登录页)。须等它落定再开跑: 否则首例
  // router.replace('/login') 并发二次懒加载同一组件, 高负载下 vite-node 回出未就绪模块,
  // 路由把空组件缓存死, 全组连挂「Invalid route component」(全量跑必现、单跑过; 浏览器原生 ESM 无此竞态)
  beforeAll(async () => {
    await router.isReady()
  })

  function login(menus?: string[]): void {
    localStorage.setItem('oa-copy.session', JSON.stringify({
      user: 'demo_pm1', name: '演示经理甲', role: '项目经理', ...(menus ? { menus } : {}),
    }))
  }

  async function go(path: string): Promise<string> {
    toasts.splice(0)
    await router.replace('/login')
    await router.isReady()
    await router.push(path)
    return router.currentRoute.value.path
  }

  it('无权菜单页: 弹回该角色首页 + 一句人话 toast', async () => {
    login(PM)
    expect(await go('/customers')).toBe('/mine')
    expect(toasts.length).toBe(1)
    expect(toasts[0]!.msg).toContain('客户管理')
    expect(toasts[0]!.kind).toBe('err')
  })

  it('有权的详情页放行; 无权的详情页拦 (菜单键吃后端 page: 代号, 不是列表页键)', async () => {
    login(PM)
    expect(await go('/project/PRJ-D101')).toBe('/project/PRJ-D101')
    expect(await go('/supplier/S-0001')).toBe('/supplier/S-0001')
    // pm 没有 page:customer —— 菜单藏了但 URL 手打才是真漏洞
    expect(await go('/customer/C101')).toBe('/mine')
  })

  it('pa 项目助理: 手打未授权页弹去其首可见页 (工作汇报 /reports), 且不会重定向自环; 首页 / 归员工中心', async () => {
    login(PA)
    expect(await go('/projects')).toBe('/projects')
    expect(toasts.length).toBe(0)
    // 未授权页仍弹去首可见页 (pa 个人中心组 workreport 键), 落地页本身放行 → 不会再弹回来 (防自环)
    expect(await go('/settle')).toBe('/reports')
    expect(toasts.length).toBe(1)
    // 工作台退役 (2026-11-15) 后 / 折到 /mine; 员工中心不吃菜单键 (内容会话自闸) → 不再弹去 /reports
    expect(await go('/')).toBe('/mine')
  })

  it('权限表是空数组 (不是「拿不到」) 时: 无处可去, 首页折到员工中心兜底, 不能自环', async () => {
    login([])
    expect(await go('/')).toBe('/mine')
    expect(await go('/settle')).toBe('/mine')
  })

  it('拿不到 menus 的老会话: 守卫恒放行 (mock 轨不参与权限验收)', async () => {
    login()
    expect(await go('/sysadmin')).toBe('/sysadmin')
    expect(await go('/customer/C101')).toBe('/customer/C101')
    expect(toasts.length).toBe(0)
  })
})

describe('按钮权限闸 (P2 2026-10-15 翻案: 写按钮按端点 @RequiresPoint 点位隐藏)', () => {
  // 旧裁决 (甲方 0923-3#4「按钮一律不灰化不隐藏」) 已被 P2 翻案 —— 真轨 RBAC 下「配置错了
  // 按钮照显、点击才 403」就是要修的 bug, 写按钮按后端写端点挂点判可见 (问题汇总定案①)。
  // 不翻案的半边: 权限判定只许走 auth store 单源 (hasPoint/hasAnyPoint, 带 mock 轨放行兜底),
  // 视图/组件散摸会话 can/menus 数组 = 绕过兜底语义, 仍然红。
  const views: string[] = []
  function walk(dir: string): void {
    for (const e of readdirSync(dir, { withFileTypes: true })) {
      const p = join(dir, e.name)
      if (e.isDirectory()) walk(p)
      else if (p.endsWith('.vue') || p.endsWith('.ts')) views.push(p)
    }
  }
  walk(join(process.cwd(), 'src/views'))
  walk(join(process.cwd(), 'src/components'))

  it('视图/组件层禁散摸会话权限表 (can/menus), 判定只许走 auth.hasPoint/hasAnyPoint', () => {
    const gated = views.filter((f) => /account\?\.menus|\.menus\b|\.can\b/.test(readFileSync(f, 'utf8')))
    expect(gated).toEqual([])
  })
})
