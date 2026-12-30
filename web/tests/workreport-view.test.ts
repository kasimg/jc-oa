// @vitest-environment jsdom
// 工作汇报独立页 /reports mount 测试 (2026-12-24 升个人中心一级菜单):
// 二级签到页 (我的/我收到的 + access 旗标控部门/全员) / 服务端分页视图 / 部门列与按部门筛选 /
// 页头管理入口 / 填报抽屉预填与收起。挂法照 workreport-view 老测: KeepAlive 宿主壳 +
// vue-router 桩 (页吃 useRoute/useRouter/useSelfQueryWatch)。
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({ get: vi.fn(), post: vi.fn() }))

const routeState = vi.hoisted(() => ({
  params: {} as Record<string, unknown>,
  name: 'workreport',
  fullPath: '/reports',
  path: '/reports',
  query: {} as Record<string, string | null | undefined>,
}))
const replaceMock = vi.hoisted(() => vi.fn())
vi.mock('vue-router', () => ({
  useRoute: () => routeState,
  useRouter: () => ({ replace: replaceMock, push: vi.fn() }),
  RouterLink: { template: '<a><slot /></a>' },
}))

import { createApp, h, KeepAlive, nextTick } from 'vue'
import type { App } from 'vue'
import { createPinia } from 'pinia'
import View from '@/views/workreport/index.vue'
import { get } from '@/api/http'
import {
  ALL_REPORTS, DEPT_REPORTS, MY_REPORTS, RECEIVED_REPORTS, REPORT_ACCESS, REPORT_CONTEXT,
  TODAY, WHITELIST_CANDIDATES, WHITELIST_ROWS,
  emptyReportRow, type WorkReportAccess, type WorkReportRow,
} from '@/data/report'
import { BOOT_ERRORS } from '@/data/helpers'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

const ORG_DEPTS = [
  {
    id: '10', parentId: null, name: '技术部', serialNo: 'TECH', status: 2,
    children: [
      { id: '11', parentId: '10', name: '研发组', serialNo: 'DEV', status: 2, children: [] },
      { id: '12', parentId: '10', name: '已停用组', serialNo: 'OLD', status: 1, children: [] },
    ],
  },
  {
    id: '20', parentId: null, name: '市场部', serialNo: 'MKT', status: 2,
    children: [{ id: '21', parentId: '20', name: '市场一组', serialNo: 'MKT1', status: 2, children: [] }],
  },
]

interface Host { el: HTMLDivElement, app: App }

function row(over: Partial<WorkReportRow> = {}): WorkReportRow {
  return {
    id: '9', periodDate: '2026-11-03', reporterName: '员工甲', today: '写日报功能',
    plan: '联调 app', others: '', receivers: [], attachments: [], updatedAt: '',
    departmentName: '技术部', ...over,
  }
}

function access(over: Partial<WorkReportAccess> = {}): WorkReportAccess {
  return {
    canViewAll: false, canViewDept: false, canManageWhitelist: false, deptAll: false, deptIds: [],
    ...over,
  }
}

async function mountPage(query: Record<string, string> = {}): Promise<Host> {
  routeState.query = query
  const app = createApp({ render: () => h(KeepAlive, null, { default: () => h(View as never) }) })
  app.use(createPinia())
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await tick()
  return { el, app }
}

function teardown(host: Host): void {
  host.app.unmount()
  host.el.remove()
  document.body.innerHTML = ''
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

const urls = (): string[] => getMock.mock.calls.map((c) => String(c[0]))

function tabButton(el: HTMLElement, label: string): HTMLButtonElement {
  const hit = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === label)
  if (!hit) throw new Error(`找不到按钮「${label}」`)
  return hit
}

function tabTexts(el: HTMLElement): string[] {
  const rowEl = el.querySelector('.inline-flex.bg-panel-2')
  return rowEl ? Array.from(rowEl.querySelectorAll('button')).map((b) => b.textContent?.trim() ?? '') : []
}

/** 打开部门列头筛选浮层并返回候选文本 */
async function openDeptHeaderFacets(el: HTMLElement): Promise<string[]> {
  const trg = el.querySelector<HTMLElement>('[data-col-key="departmentName"]')
  if (!trg) throw new Error('找不到部门列头触发器')
  trg.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return [...pop.querySelectorAll<HTMLLabelElement>('label')].map((n) => n.textContent?.trim() ?? '')
}

function defaultGet() {
  return (url: string) => {
    if (String(url) === '/org/departments') return Promise.resolve(ok({ rows: ORG_DEPTS }))
    if (String(url).includes('tab=today')) {
      return Promise.resolve(ok({
        rows: [],
        context: { periodText: '2026-11-03', periodRange: '11-03 09:30 ~ 11-04 09:30', submitted: false, receiverCfg: [] },
        access: access(),
      }))
    }
    return Promise.resolve(ok({ rows: [], access: access() }))
  }
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockImplementation(defaultGet() as typeof get)
  replaceMock.mockReset()
  MY_REPORTS.splice(0)
  RECEIVED_REPORTS.splice(0)
  ALL_REPORTS.rows.splice(0)
  DEPT_REPORTS.rows.splice(0)
  WHITELIST_ROWS.splice(0)
  WHITELIST_CANDIDATES.splice(0)
  Object.assign(REPORT_ACCESS, access())
  TODAY.present = false
  TODAY.row = emptyReportRow()
  REPORT_CONTEXT.periodText = ''
  REPORT_CONTEXT.periodRange = ''
  REPORT_CONTEXT.submitted = false
  REPORT_CONTEXT.receiverCfg = []
  REPORT_CONTEXT.receiverCfgStale = false
  delete BOOT_ERRORS.workreport
})

describe('工作汇报独立页 · 签结构与默认视图', () => {
  it('默认落「我的汇报」: 进页拉 today + mine, 只出我的/我收到的两签; 填报钮开抽屉', async () => {
    const host = await mountPage()
    expect(urls()).toEqual(expect.arrayContaining(['/work-report?tab=today', '/work-report?tab=mine']))
    expect(tabTexts(host.el)).toEqual(['我的汇报', '我收到的汇报'])
    expect(host.el.textContent).toContain('汇报周期')
    expect(host.el.textContent).toContain('11-03 09:30 ~ 11-04 09:30')
    expect(host.el.querySelector('[data-test="report-whitelist-open"]')).toBeNull()
    host.el.querySelector<HTMLButtonElement>('[data-test="report-compose-open"]')!.click()
    await tick()
    expect(host.el.textContent).toContain('填报工作汇报')
    teardown(host)
  })

  it('access 旗标控签显隐与管理入口: 全员/部门签 + 白名单钮', async () => {
    getMock.mockImplementation(((url: string) => {
      const full = access({ canViewAll: true, canViewDept: true, canManageWhitelist: true })
      if (String(url).includes('tab=today')) {
        return Promise.resolve(ok({
          rows: [],
          context: { periodText: '2026-11-03', periodRange: '', submitted: false, receiverCfg: [] },
          access: full,
        }))
      }
      return Promise.resolve(ok({ rows: [], access: full }))
    }) as typeof get)
    const host = await mountPage()
    expect(tabTexts(host.el)).toEqual(['我的汇报', '我收到的汇报', '部门汇报', '全员汇报'])
    expect(host.el.querySelector('[data-test="report-whitelist-open"]')).not.toBeNull()
    teardown(host)
  })

  it('点「我收到的汇报」: 换签并拉 received, 写回 sub 地址', async () => {
    const host = await mountPage()
    tabButton(host.el, '我收到的汇报').click()
    await tick()
    expect(urls()).toContain('/work-report?tab=received')
    expect(replaceMock).toHaveBeenCalledWith(expect.objectContaining({
      query: expect.objectContaining({ sub: 'received' }),
    }))
    teardown(host)
  })
})

describe('工作汇报独立页 · 部门/全员服务端分页视图', () => {
  it('点「全员汇报」: 拉分页壳并按行渲染 (提交人+部门列); 部门列头懒加载分面候选', async () => {
    getMock.mockImplementation(((url: string) => {
      const u = String(url)
      if (u.includes('tab=today')) {
        return Promise.resolve(ok({
          rows: [],
          context: { periodText: '2026-11-03', periodRange: '', submitted: false, receiverCfg: [] },
          access: access({ canViewAll: true }),
        }))
      }
      if (u.startsWith('/work-report/facets?') && u.includes('tab=all')) {
        return Promise.resolve(ok({
          rows: {
            items: [
              { value: '技术部', label: '技术部', count: 2 },
              { value: '研发组', label: '研发组', count: 1 },
              { value: '市场部', label: '市场部', count: 1 },
            ],
            totalDistinct: 3,
            truncated: false,
          },
        }))
      }
      if (u.includes('tab=all')) {
        return Promise.resolve(ok({
          rows: {
            total: 1, page: 1, size: 20,
            rows: [row({ id: '9', reporterName: '全员甲', today: '全员日报', departmentName: '研发组' })],
          },
          access: access({ canViewAll: true }),
        }))
      }
      return Promise.resolve(ok({ rows: [] }))
    }) as typeof get)
    const host = await mountPage()
    tabButton(host.el, '全员汇报').click()
    await tick()
    expect(urls().some((u) => u.startsWith('/work-report?tab=all&page=1&size=20'))).toBe(true)
    expect(host.el.textContent).toContain('全员日报')
    expect(host.el.textContent).toContain('全员甲')
    expect(host.el.textContent).toContain('研发组')
    const opts = await openDeptHeaderFacets(host.el)
    expect(opts.some((t) => t.includes('技术部'))).toBe(true)
    expect(opts.some((t) => t.includes('研发组'))).toBe(true)
    expect(opts.some((t) => t.includes('市场部'))).toBe(true)
    teardown(host)
  })

  it('手打 ?sub=dept 且有授权: 首屏直接落「部门汇报」; 部门列头筛选带 colFilters 重查', async () => {
    getMock.mockImplementation(((url: string) => {
      const u = String(url)
      if (u.includes('tab=today')) {
        return Promise.resolve(ok({
          rows: [],
          context: { periodText: '2026-11-03', periodRange: '', submitted: false, receiverCfg: [] },
          access: access({ canViewDept: true, deptIds: ['10'] }),
        }))
      }
      if (u.startsWith('/work-report/facets?') && u.includes('tab=dept')) {
        return Promise.resolve(ok({
          rows: {
            items: [
              { value: '技术部', label: '技术部', count: 1 },
              { value: '研发组', label: '研发组', count: 1 },
            ],
            totalDistinct: 2,
            truncated: false,
          },
        }))
      }
      if (u.includes('tab=dept')) {
        return Promise.resolve(ok({
          rows: { total: 1, page: 1, size: 20, rows: [row({ reporterName: '部门甲', today: '部门日报' })] },
          access: access({ canViewDept: true, deptIds: ['10'] }),
        }))
      }
      return Promise.resolve(ok({ rows: [] }))
    }) as typeof get)
    const host = await mountPage({ sub: 'dept' })
    expect(urls().some((u) => u.startsWith('/work-report?tab=dept&page=1&size=20'))).toBe(true)
    expect(host.el.textContent).toContain('部门日报')
    const opts = await openDeptHeaderFacets(host.el)
    expect(opts.some((t) => t.includes('技术部'))).toBe(true)
    expect(opts.some((t) => t.includes('研发组'))).toBe(true)
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')!
    const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
      .find((n) => n.textContent?.includes('研发组'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    chk!.click()
    await tick()
    ;[...pop.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()
    expect(urls().some((u) => u.startsWith('/work-report?tab=dept')
      && u.includes('colFilters='))).toBe(true)
    teardown(host)
  })
})

describe('填报抽屉预填与失效提示', () => {
  it('进页已拉 today: 已交内容打开即预填 (覆盖模式, 不再发请求)', async () => {
    getMock.mockImplementation(((url: string) => {
      if (String(url).includes('tab=today')) {
        return Promise.resolve(ok({
          rows: [{
            id: '9', periodDate: '2026-11-03', reporterName: '员工甲', today: '写日报功能',
            plan: '联调 app', others: '', receivers: [], attachments: [], updatedAt: '',
            departmentName: '技术部',
          }],
          context: { periodText: '2026-11-03', periodRange: '', submitted: true, receiverCfg: [] },
          access: access(),
        }))
      }
      return Promise.resolve(ok({ rows: [] }))
    }) as typeof get)
    const host = await mountPage()
    getMock.mockClear()
    host.el.querySelector<HTMLButtonElement>('[data-test="report-compose-open"]')!.click()
    await tick()
    const box = host.el.querySelector<HTMLTextAreaElement>('textarea[placeholder*="今天做了什么"]')!
    expect(box.value).toBe('写日报功能')
    expect(urls().filter((u) => u.startsWith('/work-report'))).toEqual([])
    teardown(host)
  })

  it('B1 失效默认: today 带 receiverCfgStale 时抽屉内提示重新选择', async () => {
    getMock.mockImplementation(((url: string) => {
      if (String(url).includes('tab=today')) {
        return Promise.resolve(ok({
          rows: [],
          context: { periodText: '2026-12-19', periodRange: '', submitted: false, receiverCfg: [], receiverCfgStale: true },
          access: access(),
        }))
      }
      return Promise.resolve(ok({ rows: [] }))
    }) as typeof get)
    const host = await mountPage()
    host.el.querySelector<HTMLButtonElement>('[data-test="report-compose-open"]')!.click()
    await tick()
    expect(host.el.textContent).toContain('默认汇报对象已失效')
    expect(host.el.textContent).toContain('请重新选择')
    teardown(host)
  })
})

describe('管理入口抽屉 (白名单)', () => {
  it('点开「白名单管理」: 打开只拉成员列表不列全量候选; 输入搜索后才出候选并可勾选', async () => {
    const full = access({ canManageWhitelist: true })
    getMock.mockImplementation(((url: string) => {
      const u = String(url)
      if (u.includes('tab=today')) {
        return Promise.resolve(ok({
          rows: [],
          context: { periodText: '2026-11-03', periodRange: '', submitted: false, receiverCfg: [] },
          access: full,
        }))
      }
      if (u === '/work-report/whitelist') {
        return Promise.resolve(ok({ rows: [{ employeeId: '7', employeeName: '白甲', reason: '高管', operatorName: '总监', createdAt: '2026-12-24 10:00:00' }] }))
      }
      if (u.startsWith('/work-report/whitelist-candidates')) {
        return Promise.resolve(ok({ rows: [{ employeeId: '8', empNo: 'E8', empName: '候乙', deptName: '技术部' }] }))
      }
      return Promise.resolve(ok({ rows: [], access: full }))
    }) as typeof get)
    const host = await mountPage()
    host.el.querySelector<HTMLButtonElement>('[data-test="report-whitelist-open"]')!.click()
    await tick()
    expect(urls()).toContain('/work-report/whitelist')
    expect(urls().some((u) => u.startsWith('/work-report/whitelist-candidates'))).toBe(false)
    expect(host.el.textContent).toContain('工作汇报白名单管理')
    expect(host.el.textContent).toContain('白名单成员（1）')
    expect(host.el.textContent).toContain('白甲')
    expect(host.el.textContent).toContain('输入关键字搜索在职员工')
    expect(host.el.textContent).not.toContain('候乙')

    const search = host.el.querySelector<HTMLInputElement>(
      'input[placeholder="输入姓名 / 工号 / 手机搜索在职员工"]')!
    search.value = '候'
    search.dispatchEvent(new Event('input'))
    search.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await tick()
    expect(urls()).toContain('/work-report/whitelist-candidates?keyword=%E5%80%99')
    expect(host.el.textContent).toContain('候乙')

    host.el.querySelector<HTMLButtonElement>('[data-test="report-whitelist-candidate"]')!.click()
    await tick()
    expect(host.el.textContent).toContain('加入白名单（1）')
    teardown(host)
  })
})