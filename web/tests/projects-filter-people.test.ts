// @vitest-environment jsdom
// 项目管理列表标杆页表头合并排序筛选与联动测试 (Ticket 01 / ADR 0018):
// ① 撤除旧顶栏全部列级下拉（状态/项目负责人/商务负责人/客户），仅保留极简顶栏全局搜索 + 合并胶囊 + 清空全部；
// ② 严格「所见即可筛」：非操作展示列全部可表头排序筛选，pm/biz 多值单元格拆单值入候选且列内 OR；
// ③ 全局搜索、表头多列交叉分面与 5 权限页签联动；开始时间空值恒压末尾；空白客户/时间归入（空白）。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn(),
}))

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { createPinia, type Pinia } from 'pinia'
import ProjectsPage from '@/views/projects/index.vue'
import { get } from '@/api/http'
import { BOOT_ERRORS } from '@/data/helpers'
import { PROJ_TABS, PROJ_TAB_ROWS } from '@/data/projectTabs'
import { clearToasts } from '@/stores/toast'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'

function projRow(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id, name, pm: '白慧娟', state: '执行中', customer: 'C101', customerShort: '甲客户',
    started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
    parties: [], pricing: [], stages: [], tags: [], logs: [], ...extra,
  }
}

function login(can: string[]): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '项目经理', can }))
}

interface Host { el: HTMLDivElement, app: App, router: Router, pinia: Pinia }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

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
  const pinia = createPinia()
  const { defineComponent, h } = await import('vue')
  const { provideFilterRail } = await import('@/components/filterRailBridge')
  const { default: FilterRail } = await import('@/components/FilterRail.vue')
  const HostShell = defineComponent({
    setup() {
      const fr = provideFilterRail()
      return () => h('div', [
        fr.config.value ? h(FilterRail, { config: fr.config.value }) : null,
        h(ProjectsPage),
      ])
    },
  })
  const app = createApp(HostShell)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await tick()
  const host = { el, app, router, pinia }
  hosts.push(host)
  return host
}

function respond(map: Record<string, Record<string, unknown>[]>): void {
  getMock.mockImplementation(async (url: unknown) => {
    const hit = map[String(url)]
    return { code: 'OK', message: 'ok', data: { rows: hit ?? [] } }
  })
}

function triggerOf(el: HTMLElement, colKey: string): HTMLElement {
  const trg = el.querySelector<HTMLElement>(`table [data-col-key="${colKey}"]`)
  if (!trg) throw new Error(`找不到列头触发器「${colKey}」`)
  return trg
}

function popover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return pop
}

async function checkOptionAndConfirm(colEl: HTMLElement, optionText: string): Promise<void> {
  colEl.click()
  await tick()
  const pop = popover()
  const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
    .find((l) => l.textContent?.includes(optionText))
    ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
  if (!chk) throw new Error(`浮层中找不到选项「${optionText}」; 实有: ${pop.textContent}`)
  chk.click()
  await tick()
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
  if (!okBtn) throw new Error('浮层中找不到「确定」按钮')
  okBtn.click()
  await tick()
}

async function globalSearch(el: HTMLElement, text: string): Promise<void> {
  const inp = el.querySelector<HTMLInputElement>('[data-test="filter-rail"] input[type="search"], .card input[type="search"]')
  if (!inp) throw new Error('找不到全局搜索框')
  inp.value = text
  inp.dispatchEvent(new Event('input', { bubbles: true }))
  inp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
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

describe('项目管理列表标杆页 · 极简顶栏与表头单入口', () => {
  it('撤除全部旧顶栏列级下拉，仅保留全局搜索框；所有数据列（含 pm/biz）均有表头触发器，ops 列无触发器', async () => {
    respond({
      '/projectTabs?tab=pm': [
        projRow('P1', '甲项目', { pm: '白慧娟', pms: ['白慧娟', '沈枭雄'], bizOwners: ['李强'], customerShort: '甲客户', state: '执行中' }),
        projRow('P2', '乙项目', { pm: '沈枭雄', pms: ['沈枭雄'], bizOwners: ['高明'], customerShort: '乙客户', state: '已验收' }),
      ],
    })
    const host = await mountProjects(['project.tab.pm'])
    expect(host.el.querySelectorAll('.oas')).toHaveLength(0)
    const inputs = [...host.el.querySelectorAll<HTMLInputElement>('input[type="search"]')]
    expect(inputs.length).toBeGreaterThanOrEqual(1)

    for (const k of ['name', 'customer', 'pm', 'biz', 'createdBy', 'state', 'vol', 'done', 'ar', 'started', 'deadline']) {
      expect(triggerOf(host.el, k).dataset.filterState).toBe('idle')
    }
    expect(host.el.querySelector('[data-col-key="ops"]')).toBeNull()
  })

  it('pm/biz 多值单元格拆单值入候选，且与全局搜索、多签及交叉分面联动', async () => {
    respond({
      '/projectTabs?tab=all': [
        projRow('P1', 'Alpha项目', { pm: '沈枭雄', pms: ['沈枭雄', '白慧娟'], bizOwners: ['李强', '高明'], customerShort: '甲客户', state: '执行中' }),
        projRow('P2', 'Beta项目', { pm: '白慧娟', pms: ['白慧娟'], bizOwners: ['高明'], customerShort: '乙客户', state: '已验收' }),
        projRow('P3', 'Gamma项目', { pm: '王五', pms: ['王五'], bizOwners: [], customer: '', customerShort: '', state: '执行中' }),
      ],
      '/projectTabs?tab=pm': [
        projRow('P4', 'PM专属项目', { pm: '白慧娟', pms: ['白慧娟'], bizOwners: ['李强'], customerShort: '丙客户', state: '执行中' }),
      ],
    })
    const host = await mountProjects(['project.tab.pm', 'project.tab.all'])
    // 默认选第一个有权限签 pm
    expect(host.el.textContent).toContain('PM专属项目')

    // 切到「全部」签
    const allBtn = [...host.el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '全部')!
    allBtn.click()
    await tick()
    expect(host.el.textContent).toContain('Alpha项目')
    expect(host.el.textContent).toContain('Beta项目')
    expect(host.el.textContent).toContain('Gamma项目')

    // 点开项目负责人浮层: 拆出单人「沈枭雄」「白慧娟」「王五」
    await checkOptionAndConfirm(triggerOf(host.el, 'pm'), '白慧娟')
    expect(host.el.textContent).toContain('Alpha项目')
    expect(host.el.textContent).toContain('Beta项目')
    expect(host.el.textContent).not.toContain('Gamma项目')
    expect(host.el.textContent).toContain('项目负责人: 白慧娟')

    // 再点开客户列: 交叉分面收窄为仅「甲客户」「乙客户」（不含「（空白）」）
    triggerOf(host.el, 'customer').click()
    await tick()
    const custPop = popover()
    expect(custPop.textContent).toContain('甲客户')
    expect(custPop.textContent).toContain('乙客户')
    expect(custPop.textContent).not.toContain('（空白）')
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await tick()

    // 叠加商务负责人「李强」筛选
    await checkOptionAndConfirm(triggerOf(host.el, 'biz'), '李强')
    expect(host.el.textContent).toContain('Alpha项目')
    expect(host.el.textContent).not.toContain('Beta项目')

    // 清空全部恢复 3 行，再测全局搜索联动状态分面
    const clearAllBtn = [...host.el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('清空'))!
    clearAllBtn.click()
    await tick()
    expect(host.el.textContent).toContain('Gamma项目')

    await globalSearch(host.el, 'Beta')
    expect(host.el.textContent).toContain('Beta项目')
    expect(host.el.textContent).not.toContain('Alpha项目')
    triggerOf(host.el, 'state').click()
    await tick()
    expect(popover().textContent).toContain('已验收')
    expect(popover().textContent).not.toContain('执行中')
  })

  it('开始时间排序空值恒压末尾，客户缺省归入（空白）可独立筛出', async () => {
    respond({
      '/projectTabs?tab=pm': [
        projRow('P1', '晚开始', { started: '2026-03-01', customer: 'C1', customerShort: '甲客户' }),
        projRow('P2', '未开始', { started: '', customer: '', customerShort: '' }),
        projRow('P3', '早开始', { started: '2025-12-01', customer: 'C2', customerShort: '乙客户' }),
      ],
    })
    const host = await mountProjects(['project.tab.pm'])

    // 开始时间升序 & 降序均将空值「未开始」压在最后
    triggerOf(host.el, 'started').click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '从早到晚')!.click()
    await tick()
    let rows = [...host.el.querySelectorAll('tbody tr')].map((tr) => tr.textContent ?? '')
    expect(rows[0]).toContain('早开始')
    expect(rows[1]).toContain('晚开始')
    expect(rows[2]).toContain('未开始')

    triggerOf(host.el, 'started').click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '从晚到早')!.click()
    await tick()
    rows = [...host.el.querySelectorAll('tbody tr')].map((tr) => tr.textContent ?? '')
    expect(rows[0]).toContain('晚开始')
    expect(rows[1]).toContain('早开始')
    expect(rows[2]).toContain('未开始')

    // 客户列勾「（空白）」只留「未开始」
    await checkOptionAndConfirm(triggerOf(host.el, 'customer'), '（空白）')
    rows = [...host.el.querySelectorAll('tbody tr')].map((tr) => tr.textContent ?? '')
    expect(rows).toHaveLength(1)
    expect(rows[0]).toContain('未开始')
  })
})
