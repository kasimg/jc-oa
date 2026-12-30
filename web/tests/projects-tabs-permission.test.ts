// @vitest-environment jsdom
// 项目列表 5 签按权限点显隐 (数据域页签权限 2026-12-17 计划档 §3.1/§3.3):
// ① 9 个新权限点词面全在 permPoints.PT; ② 5 签固定顺序按点显隐 + 默认第一个有权限签 (纯函数);
// ③ 真挂页 (api/http 打桩): 默认签拉 GET /api/projectTabs?tab=…, 切签拉对应 tab, 行直渲染不前端过滤,
//    无权签不渲染, 接口报错原句上屏且不回落别的签/旧接口, 刷新钮重拉当前签。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn(),
}))

import { createApp, defineComponent, h, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { createPinia } from 'pinia'
import ProjectsPage from '@/views/projects/index.vue'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import FilterRail from '@/components/FilterRail.vue'
import { provideFilterRail } from '@/components/filterRailBridge'
import { get } from '@/api/http'
import { PT } from '@/permPoints'
import { BOOT_ERRORS } from '@/data/helpers'
import { PROJ_TABS, PROJ_TAB_ROWS, defaultProjTab, projTabPoint, visibleProjTabs } from '@/data/projectTabs'
import { clearToasts, toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'

/** 授这些点, 其余全无 (与 auth.hasPoint 同形的纯谓词) */
const granting = (...points: string[]): ((p: string) => boolean) => {
  const set = new Set(points)
  return (p) => set.has(p)
}

/** 后端项目行最小形状 (normalizeRow 补数组键) */
function projRow(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id, name, pm: '沈枭雄', state: '执行中', customer: 'C101', customerShort: '甲客户',
    started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
    parties: [], pricing: [], stages: [], tags: [], logs: [], ...extra,
  }
}

/** 会话带 can 数组 (auth.hasPoint 直接读 can) */
function login(can: string[]): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '项目经理', can }))
}

interface Host { el: HTMLDivElement, app: App, router: Router }
const hosts: Host[] = []

async function mountProjects(can: string[]): Promise<Host> {
  login(can)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/projects', name: 'projects', component: ProjectsPage }],
  })
  await router.push('/projects')
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const HostWrapper = defineComponent({
    setup() {
      const ctx = provideTopbarActions()
      const filterCtx = provideFilterRail()
      return () => h('div', [
        filterCtx.config.value ? h(FilterRail, { config: filterCtx.config.value }) : null,
        ctx.actions.value.length ? h(TopbarActionsBar, { actions: ctx.actions.value }) : null,
        h(ProjectsPage),
      ])
    },
  })
  const app = createApp(HostWrapper)
  app.use(createPinia())
  app.use(router)
  app.mount(el)
  await tick()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

/** 焊在打桩: 按 URL 分发 (缺省 OK 空行) */
function respond(map: Record<string, { code?: string, message?: string, rows?: Record<string, unknown>[] }>): void {
  getMock.mockImplementation(async (url: unknown) => {
    const hit = map[String(url)]
    if (!hit) return { code: 'OK', message: 'ok', data: { rows: [] } }
    if (hit.code && hit.code !== 'OK') return { code: hit.code, message: hit.message ?? '', data: null }
    return { code: 'OK', message: 'ok', data: { rows: hit.rows ?? [] } }
  })
}

/** 本页 5 个数据视角按钮 (已迁入左侧 182px FilterRail) */
const tabLabels = (el: HTMLElement): string[] =>
  [...el.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-scope"]')].map((b) => b.textContent?.trim() ?? '')

const urls = (): string[] => getMock.mock.calls.map((c) => String(c[0]))

async function click(el: HTMLElement, label: string): Promise<void> {
  const b = [...el.querySelectorAll<HTMLButtonElement>('button')].find((x) => x.textContent?.trim() === label)
  if (!b) {
    throw new Error(`找不到按钮「${label}」; 实有: ${[...el.querySelectorAll('button')].map((x) => x.textContent?.trim()).join(' / ')}`)
  }
  b.click()
  await tick()
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } } as never)
  for (const t of PROJ_TABS) {
    PROJ_TAB_ROWS[t.key].splice(0)
    delete BOOT_ERRORS[`projects:${t.key}`]
  }
  delete BOOT_ERRORS.projects
  clearToasts()
})

afterEach(() => {
  for (const h of hosts.splice(0)) h.app.unmount()
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
})

const NEW_POINTS = [
  'project.tab.pm', 'project.tab.biz', 'project.tab.member', 'project.tab.assistant', 'project.tab.all',
  'settle.tab.record', 'settle.tab.bill', 'settle.tab.urge',
  'settle.record.all',
]

describe('permPoints: 9 个新权限点词面入表 (旧月报两签已下线)', () => {
  it('9 键齐全且键=值', () => {
    expect(NEW_POINTS).toHaveLength(9)
    for (const p of NEW_POINTS) expect(PT[p as keyof typeof PT], p).toBe(p)
  })

  it('项目 5 签点词面 = project.tab.<tab> 且全在 PT', () => {
    expect(PROJ_TABS.map((t) => projTabPoint(t.key))).toEqual([
      'project.tab.pm', 'project.tab.biz', 'project.tab.member', 'project.tab.assistant', 'project.tab.all',
    ])
    expect(PROJ_TABS.filter((t) => PT[projTabPoint(t.key) as keyof typeof PT] !== projTabPoint(t.key))).toEqual([])
  })
})

describe('visibleProjTabs / defaultProjTab: 固定顺序 5 签 + 默认第一个有权限签', () => {
  it('固定顺序与词面', () => {
    expect(PROJ_TABS.map((t) => t.label)).toEqual([
      '我负责的(项目负责人)', '我负责的(商务负责人)', '我参与的(项目成员)', '我参与的(项目助理)', '全部',
    ])
  })

  it('全授 → 5 签按固定顺序', () => {
    const all = granting(...PROJ_TABS.map((t) => projTabPoint(t.key)))
    expect(visibleProjTabs(all).map((t) => t.key)).toEqual(['pm', 'biz', 'member', 'assistant', 'all'])
  })

  it('无权限签不显示 (只持 assistant → 只剩我参与的(项目助理))', () => {
    expect(visibleProjTabs(granting('project.tab.assistant')).map((t) => t.label)).toEqual(['我参与的(项目助理)'])
  })

  it('默认签 = 第一个有权限签 (与点集顺序无关); 一个都没有 → null', () => {
    expect(defaultProjTab(granting('project.tab.assistant', 'project.tab.biz'))).toBe('biz')
    expect(defaultProjTab(granting('project.tab.all'))).toBe('all')
    expect(defaultProjTab(granting())).toBeNull()
  })
})

describe('项目列表页 · 5 签 (真挂页)', () => {
  it('只渲染有权限点的签 (固定顺序), 默认选第一个有权限签并拉它的 tab', async () => {
    respond({
      '/projectTabs?tab=pm': { rows: [projRow('P1', 'PM-甲项目')] },
      '/projectTabs?tab=biz': { rows: [projRow('P2', 'BIZ-乙项目')] },
    })
    const host = await mountProjects(['project.tab.biz', 'project.tab.pm'])
    expect(tabLabels(host.el)).toEqual(['我负责的(项目负责人)', '我负责的(商务负责人)'])
    expect(urls()).toContain('/projectTabs?tab=pm')
    expect(urls()).not.toContain('/projectTabs?tab=biz')
    expect(urls()).not.toContain('/projectTabs?tab=all')
    expect(host.el.textContent).toContain('PM-甲项目')
  })

  it('一个签点都没有 → 签行整块不渲染, 不发任何 projectTabs 请求', async () => {
    const host = await mountProjects([])
    expect(tabLabels(host.el)).toEqual([])
    expect(urls().filter((u) => u.startsWith('/projectTabs'))).toEqual([])
  })

  it('切签调对应 tab 且行直渲染 (服务端返回什么就显示什么, 不做前端按人过滤)', async () => {
    respond({
      '/projectTabs?tab=pm': { rows: [projRow('P1', 'PM-甲项目')] },
      '/projectTabs?tab=biz': {
        rows: [
          projRow('P2', 'BIZ-乙项目', { pm: '别人', pms: ['别人'], members: [], assistants: [] }),
          projRow('P3', 'BIZ-丙项目', { pm: '他人', pms: ['他人'] }),
        ],
      },
    })
    const host = await mountProjects(['project.tab.pm', 'project.tab.biz'])
    await click(host.el, '我负责的(商务负责人)')
    expect(urls()).toContain('/projectTabs?tab=biz')
    expect(host.el.textContent).toContain('BIZ-乙项目')
    expect(host.el.textContent).toContain('BIZ-丙项目')
    expect(host.el.textContent).not.toContain('PM-甲项目')
  })

  it('接口报错: 原句上屏 + err toast, 不回落别的签/旧接口', async () => {
    respond({
      '/projects': { rows: [projRow('G1', 'GLOBAL-丙项目')] },
      '/projectTabs?tab=pm': { rows: [projRow('P1', 'PM-甲项目')] },
      '/projectTabs?tab=biz': { code: 'PRJ-0067', message: '无权查看该页签' },
    })
    const host = await mountProjects(['project.tab.pm', 'project.tab.biz'])
    await click(host.el, '我负责的(商务负责人)')
    expect(host.el.textContent).toContain('无权查看该页签')
    expect(toasts.some((t) => t.kind === 'err' && t.msg === '无权查看该页签')).toBe(true)
    // 不回落: 别的签行、全局 /api/projects 行都不出现, 页面也不再发 /api/projects
    expect(host.el.textContent).not.toContain('PM-甲项目')
    expect(host.el.textContent).not.toContain('GLOBAL-丙项目')
    expect(urls()).not.toContain('/projects')
  })

  it('刷新钮重拉当前签 (不改拉别的签), 行随之更新', async () => {
    const pmNames = ['PM-一版', 'PM-二版', 'PM-三版']
    let pmHits = 0
    getMock.mockImplementation(async (url: unknown) => {
      const u = String(url)
      if (u === '/projectTabs?tab=pm') {
        pmHits++
        return { code: 'OK', message: 'ok', data: { rows: [projRow('P1', pmNames[pmHits - 1] ?? 'PM-多版')] } }
      }
      if (u === '/projectTabs?tab=biz') return { code: 'OK', message: 'ok', data: { rows: [projRow('P2', 'BIZ-乙项目')] } }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    const host = await mountProjects(['project.tab.pm', 'project.tab.biz'])
    expect(host.el.textContent).toContain('PM-一版')

    await click(host.el, '我负责的(商务负责人)')
    await click(host.el, '刷新')
    expect(urls().filter((u) => u === '/projectTabs?tab=biz').length).toBe(2) // 切签一次 + 刷新一次 (当前签 = biz)
    expect(urls().filter((u) => u === '/projectTabs?tab=pm').length).toBe(1) // 刷新不碰别的签
    expect(host.el.textContent).toContain('BIZ-乙项目')

    // 切回 pm (按签重拉) 再刷新: 重拉当前签并更新行
    await click(host.el, '我负责的(项目负责人)')
    expect(host.el.textContent).toContain('PM-二版')
    await click(host.el, '刷新')
    expect(urls().filter((u) => u === '/projectTabs?tab=pm').length).toBe(3) // 首屏 + 切回 + 刷新
    expect(host.el.textContent).toContain('PM-三版')
    expect(host.el.textContent).not.toContain('PM-二版')
  })

  it('字段 ACL: GET /api/projectTabs 返回 hiddenColumns.projects 时自动隐藏对应列（如 ar / customer）', async () => {
    getMock.mockImplementation(async (url: unknown) => {
      if (String(url) === '/projectTabs?tab=pm') {
        return {
          code: 'OK',
          message: 'ok',
          data: {
            rows: [projRow('P1', 'PM-隐列测试项目')],
            hiddenColumns: { projects: ['ar', 'customerShort'] },
          },
        }
      }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    const host = await mountProjects(['project.tab.pm'])
    expect(host.el.querySelector('[data-col-key="name"]')).toBeTruthy()
    expect(host.el.querySelector('[data-col-key="ar"]')).toBeNull()
    expect(host.el.querySelector('[data-col-key="customer"]')).toBeNull()
  })
})
