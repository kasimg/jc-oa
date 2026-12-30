// @vitest-environment jsdom
// 工单 14：财务配置与辅助台账（coacct / acctsubject / exptree / timeline / contracts / bank）
// 接入 useTopbarActions 与 useFilterRail（ListPane hide-top-bar）的行为与权限隔离测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import MainLayout from '@/layouts/MainLayout.vue'
import CoacctPage from '@/views/coacct/index.vue'
import AcctSubjectPage from '@/views/acctsubject/index.vue'
import ExptreePage from '@/views/exptree/index.vue'
import TimelinePage from '@/views/timeline/index.vue'
import ContractsPage from '@/views/contracts/index.vue'
import BankPage from '@/views/bank/index.vue'
import { BIZ_TIMELINE_ROWS, timelineRowOf } from '@/data/bizTimeline'
import { HIDDEN_PAGES, MENU_GROUPS, flattenMenuGroups } from '@/menus'
import { useAuthStore } from '@/stores/auth'
import { clearToasts } from '@/stores/toast'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.session'

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

const mountedList: Array<{ app: VueApp; host: HTMLElement }> = []

async function mountInLayout(
  initial: string,
  can: string[] = ['coacct.edit', 'exp.tree', 'exp.map', 'contract.edit', 'bank.import', 'bank.rule', 'flow.match'],
  menus: string[] = ['coacct', 'acctsubject', 'exptree', 'timeline', 'contracts', 'bank'],
): Promise<{ host: HTMLElement; router: Router }> {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'tester',
    name: '测试员',
    role: '财务',
    menus,
    can,
  }))

  const stub = { template: '<div data-test="stub">stub</div>' }
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/coacct', name: 'coacct', component: CoacctPage, meta: { group: '财务', title: '公司账户', menu: 'coacct' } },
      { path: '/acctsubject', name: 'acctsubject', component: AcctSubjectPage, meta: { group: '财务', title: '会计科目', menu: 'acctsubject' } },
      { path: '/exptree', name: 'exptree', component: ExptreePage, meta: { group: '财务', title: '支出分类', menu: 'exptree' } },
      { path: '/timeline', name: 'timeline', component: TimelinePage, meta: { group: '财务', title: '业务时间线', menu: 'timeline' } },
      { path: '/contracts', name: 'contracts', component: ContractsPage, meta: { group: '主业务', title: '客户合同', menu: 'contracts' } },
      { path: '/bank', name: 'bank', component: BankPage, meta: { group: '主业务', title: '银行流水', menu: 'bank' } },
      { path: '/messages', name: 'messages', component: stub, meta: { group: '个人中心', title: '消息中心', menu: 'messages' } },
      { path: '/login', name: 'login', component: stub },
    ],
  })
  await router.push(initial)
  await router.isReady()

  const pinia = createPinia()
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(MainLayout)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(host)

  const auth = useAuthStore()
  auth.account = {
    user: 'tester',
    name: '测试员',
    role: '财务',
    menus,
    can,
  }

  mountedList.push({ app, host })
  await tick()
  return { host, router }
}

function topbarText(host: HTMLElement): string {
  return host.querySelector('[data-test="topbar-actions"]')?.textContent ?? ''
}

function hasFilterRail(host: HTMLElement): boolean {
  return host.querySelector('[data-test="filter-rail"]') !== null
}

function clickButtonByText(container: ParentNode, text: string): HTMLButtonElement {
  const btn = [...container.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => b.textContent?.trim() === text || b.textContent?.includes(text))
  if (!btn) throw new Error(`找不到按钮「${text}」`)
  btn.click()
  return btn
}

beforeEach(() => {
  localStorage.clear()
  clearToasts()
  BIZ_TIMELINE_ROWS.splice(0, BIZ_TIMELINE_ROWS.length)
})

afterEach(() => {
  while (mountedList.length) {
    const item = mountedList.pop()!
    item.app.unmount()
    item.host.remove()
  }
  BIZ_TIMELINE_ROWS.splice(0, BIZ_TIMELINE_ROWS.length)
  localStorage.clear()
  clearToasts()
  document.body.innerHTML = ''
})

describe('隐藏台账菜单边界', () => {
  it('contracts 与 bank 仍保留在 HIDDEN_PAGES，未新增可见菜单项', () => {
    const visibleNames = flattenMenuGroups().map((x) => x.item.name)
    expect(visibleNames).not.toContain('contracts')
    expect(visibleNames).not.toContain('bank')
    expect(MENU_GROUPS.flatMap((g) => g.items.map((i) => i.name))).not.toContain('contracts')
    expect(MENU_GROUPS.flatMap((g) => g.items.map((i) => i.name))).not.toContain('bank')
    const hiddenNames = HIDDEN_PAGES.map((h) => h.item.name)
    expect(hiddenNames).toContain('contracts')
    expect(hiddenNames).toContain('bank')
  })
})

describe('公司账户 coacct 顶栏动作与侧栏筛选', () => {
  it('有权限时将新增账户注入顶栏，并接入 FilterRail；切到概览签隐藏 FilterRail', async () => {
    const { host } = await mountInLayout('/coacct', ['coacct.edit'])
    expect(topbarText(host)).toContain('新增账户')
    expect(hasFilterRail(host)).toBe(true)
    expect(host.querySelector('.page-bounded [data-testid="list-pane-top-bar"]')).toBeNull()

    clickButtonByText(host, '概览')
    await tick()
    expect(hasFilterRail(host)).toBe(false)
  })

  it('无 coacct.edit 权限时顶栏不渲染新增账户', async () => {
    const { host } = await mountInLayout('/coacct', [])
    expect(topbarText(host)).not.toContain('新增账户')
    expect(hasFilterRail(host)).toBe(true)
  })
})

describe('会计科目 acctsubject 顶栏动作与侧栏筛选', () => {
  it('导出科目表注入顶栏；两个页签均接入 FilterRail 且不渲染旧顶栏', async () => {
    const { host } = await mountInLayout('/acctsubject', [])
    expect(topbarText(host)).toContain('导出科目表')
    expect(hasFilterRail(host)).toBe(true)

    const rail = host.querySelector('[data-test="filter-rail"]')!
    expect(rail.textContent).toContain('类别')

    clickButtonByText(host, '细目映射')
    await tick()
    expect(hasFilterRail(host)).toBe(true)
    expect(host.querySelector('[data-test="filter-rail"]')!.textContent).toContain('借方科目')
  })
})

describe('支出分类树 exptree 顶栏动作与结构保护', () => {
  it('新增一级分类与新增映射注入顶栏（按权限闸），不强行挤占 FilterRail 破坏树结构', async () => {
    const { host } = await mountInLayout('/exptree', ['exp.tree', 'exp.map'])
    host.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await tick()
    expect(topbarText(host)).toContain('新增一级分类')
    expect(topbarText(host)).toContain('新增映射')
    expect(hasFilterRail(host)).toBe(false)
    expect(host.textContent).toContain('单据分类挂点')
    expect(host.textContent).toContain('备注映射自检')
  })

  it('受限账号无 exp.tree / exp.map 权限时不显示对应顶栏动作', async () => {
    const { host } = await mountInLayout('/exptree', [])
    expect(topbarText(host)).not.toContain('新增一级分类')
    expect(topbarText(host)).not.toContain('新增映射')
  })
})

describe('业务时间线 timeline 顶栏动作、侧栏筛选与深链日期条', () => {
  it('刷新按钮注入顶栏，FilterRail 接管搜索与列筛选，日期查询条与深链胶囊保留', async () => {
    BIZ_TIMELINE_ROWS.push(
      timelineRowOf({ id: '1', docCode: 'CS-001', kind: 'FIELD_CHANGE', kindText: '字段变更', actorName: '张三', reason: '测试' }),
    )
    const { host } = await mountInLayout('/timeline?project=PRJ-A&doc=CS-001', [])
    expect(topbarText(host)).toContain('刷新')
    expect(hasFilterRail(host)).toBe(true)
    expect(host.textContent).toContain('项目：PRJ-A')
    expect(host.textContent).toContain('单据：CS-001')
    expect(host.textContent).toContain('查询')
  })
})

describe('客户合同 contracts（隐藏台账）顶栏动作、侧栏筛选与权限闸', () => {
  it('合同台账签将导出与新建注入顶栏（受权限闸），两签均接入 FilterRail', async () => {
    const { host } = await mountInLayout('/contracts', ['contract.edit'])
    host.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await tick()
    expect(topbarText(host)).toContain('导出合同台账')
    expect(topbarText(host)).toContain('新建合同')
    expect(hasFilterRail(host)).toBe(true)

    clickButtonByText(host, '要盯的')
    await tick()
    expect(topbarText(host)).not.toContain('新建合同')
    expect(hasFilterRail(host)).toBe(true)
  })

  it('受限账号无 contract.edit 时顶栏不显示新建合同', async () => {
    const { host } = await mountInLayout('/contracts', [])
    expect(topbarText(host)).toContain('导出合同台账')
    expect(topbarText(host)).not.toContain('新建合同')
  })
})

describe('银行流水 bank（隐藏台账）顶栏动作、侧栏筛选与权限闸', () => {
  it('流水明细签接入 FilterRail 与顶栏动作；切到导入批次/解析规则隐藏 FilterRail', async () => {
    const { host } = await mountInLayout('/bank', ['bank.import', 'bank.rule', 'flow.match'])
    const moreBtn = host.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')
    if (moreBtn) {
      moreBtn.click()
      await tick()
    }
    expect(topbarText(host)).toContain('导出流水统计表')
    expect(topbarText(host)).toContain('导入流水')
    expect(topbarText(host)).toContain('手工录入')
    expect(host.querySelector('[data-test="topbar-actions"]')?.textContent ?? '').toContain('支出解析流程')
    expect(hasFilterRail(host)).toBe(true)

    clickButtonByText(host, '导入批次')
    await tick()
    expect(topbarText(host)).toContain('上传银行流水')
    expect(hasFilterRail(host)).toBe(false)

    clickButtonByText(host, '解析规则')
    await tick()
    expect(topbarText(host)).toContain('新增规则')
    expect(hasFilterRail(host)).toBe(false)
  })

  it('受限账号无 bank.import / bank.rule 时不渲染对应写动作', async () => {
    const { host } = await mountInLayout('/bank', [])
    expect(topbarText(host)).not.toContain('导入流水')
    expect(topbarText(host)).not.toContain('手工录入')
    expect(topbarText(host)).not.toContain('支出解析流程')
    expect(topbarText(host)).toContain('导出流水统计表')
  })
})
