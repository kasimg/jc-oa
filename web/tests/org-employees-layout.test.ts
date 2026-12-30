// @vitest-environment jsdom
// 工单 15 · 组织架构与员工管理（双竖栏迁移 + 左侧筛选栏 + 顶栏动作 + 员工档案详情壳）
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, KeepAlive, nextTick, type App } from 'vue'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

const mockFullDetail = vi.hoisted(() => ({
  employee: {
    id: 'E-1',
    empName: '张三',
    empNo: 'EMP001',
    mobile: '13800138000',
    email: 'zhangsan@example.com',
    birthday: '1995-05-01',
    sex: 1,
    sexText: '男',
    workStatus: 1,
    workStatusText: '正式',
    workType: 1,
    workTypeText: '全职',
    hireDate: '2024-01-10',
    formalDate: '2024-04-10',
    probationMonths: 3,
    departmentId: 'D-1',
    departmentName: '研发部',
    positionName: '工程师',
    remark: '',
  },
  account: 'zhangsan',
  boundUserId: '',
  boundUsername: '',
  seatNo: 'A-12',
  ages: { serviceAge: '2年', workAge: '5年' },
  entrySourceText: '社招',
  jobPositionName: '高级工程师',
  jobLevelName: 'P6',
  jobCategoryName: '技术类',
  workPlaceName: '镇江基地',
  leaderName: '李四',
  contractCompanyName: '嘉创科技',
  educations: [],
  workExps: [],
  emergencies: [],
  families: [],
  attachments: [],
  contracts: [
    {
      id: 'C-1',
      contractNo: 'HT-2026-001',
      contractTypeTitle: '劳动合同',
      contractCompanyName: '嘉创科技',
      startDate: '2024-01-10',
      endDate: '2027-01-09',
      status: 1,
      statusText: '生效中',
      expiring: false,
    },
  ],
  latestLeave: null,
  transferPending: false,
  pendingTransferId: null,
}))

vi.mock('@/data/personnelDetail', async () => {
  const actual = await vi.importActual<typeof import('@/data/personnelDetail')>('@/data/personnelDetail')
  return {
    ...actual,
    fetchEmployeeFullDetail: vi.fn().mockResolvedValue(mockFullDetail),
  }
})

import { resolveSubTabs } from '@/layouts/railLayout'
import FilterRail from '@/components/FilterRail.vue'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { provideDetailHeader, provideDetailRail } from '@/components/detailRailBridge'
import OrgLabelsPage from '@/views/orglabels/index.vue'
import PersonnelTransferPage from '@/views/personneltransfer/index.vue'
import PersonnelDynamicPage from '@/views/personneldynamic/index.vue'
import PersonnelDetailPage from '@/views/personneldetail/index.vue'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

const WEB_ROOT = process.cwd()
const SESSION_KEY = 'oa-copy.session'

interface Host { el: HTMLDivElement; app: App; router: Router }
const hosts: Host[] = []

async function settle(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function loginAll(): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'admin',
    name: '管理员',
    role: '管理员',
    menus: ['*'],
    can: ['*'],
  }))
}

async function mountWithShell(comp: unknown, path: string): Promise<Host> {
  loginAll()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/org/labels', name: 'orglabels', component: OrgLabelsPage },
      { path: '/personnel', name: 'personnel', component: { render: () => null } },
      { path: '/personnel/transfer', name: 'personneltransfer', component: PersonnelTransferPage },
      { path: '/personnel/dynamic', name: 'personneldynamic', component: PersonnelDynamicPage },
      { path: '/personnel/detail/:id', name: 'personneldetail', component: PersonnelDetailPage },
      { path: '/:pathMatch(.*)*', component: { render: () => null } },
    ],
  })
  await router.push(path)
  await router.isReady()

  const Shell = defineComponent({
    setup() {
      const filterRail = provideFilterRail()
      const topbar = provideTopbarActions()
      const detailHeader = provideDetailHeader()
      const detailRail = provideDetailRail()
      return () => h('div', { class: 'test-shell' }, [
        h('header', { 'data-testid': 'test-topbar' }, [
          detailHeader.meta.value
            ? h('div', { 'data-testid': 'test-detail-header', 'data-back': detailHeader.meta.value.backTo ?? '' }, [
              h('span', { 'data-testid': 'detail-title' }, detailHeader.meta.value.title),
              ...(detailHeader.meta.value.badges ?? []).map((b) => h('span', { class: 'badge' }, b.label)),
            ])
            : null,
          h(TopbarActionsBar, { actions: topbar.actions.value }),
        ]),
        h('div', { class: 'flex' }, [
          detailRail.config.value
            ? h('nav', { 'data-testid': 'test-detail-rail' }, detailRail.config.value.items.map((item) =>
              h('button', {
                type: 'button',
                'data-tab-key': item.name,
                'aria-current': item.active ? 'page' : undefined,
                onClick: () => detailRail.config.value?.onSelect(item.name),
              }, item.title),
            ))
            : null,
          filterRail.config.value
            ? h('div', { 'data-testid': 'test-filter-rail' }, [h(FilterRail, { config: filterRail.config.value })])
            : null,
          h('main', { 'data-testid': 'test-main' }, [h(KeepAlive, null, [h(comp as never)])]),
        ]),
      ])
    },
  })

  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(Shell)
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await settle()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

beforeEach(() => {
  localStorage.clear()
})

afterEach(() => {
  for (const hst of hosts.splice(0)) {
    hst.app.unmount()
    hst.el.remove()
  }
  localStorage.clear()
})

describe('工单 15 · railLayout 中心迁移与去除重复 CenterTabs', () => {
  it('org 与 personnel 中心已登记 MIGRATED_CENTERS 并解析全部子页签', () => {
    const orgTabs = resolveSubTabs('org')
    expect(orgTabs.map((t) => t.name)).toEqual([
      'org', 'orgchart', 'orgworkplace', 'orglabels', 'orgpositions', 'orgsettings',
    ])
    expect(resolveSubTabs('orgpositions').length).toBe(6)

    const pTabs = resolveSubTabs('personnel')
    expect(pTabs.map((t) => t.name)).toEqual([
      'personnel',
      'personnelintent',
      'personnelcontract',
      'personnelprobation',
      'personneldeparture',
      'personneltransfer',
      'personneldynamic',
      'personnelcare',
    ])
    expect(resolveSubTabs('personnelcare').length).toBe(8)
  })

  it('org 与 personnel 全部子页已移除正文重复 <CenterTabs>', () => {
    const dirs = [
      'org', 'orgchart', 'orgworkplace', 'orglabels', 'orgpositions', 'orgsettings',
      'personnel', 'personnelintent', 'personnelcontract', 'personnelprobation',
      'personneldeparture', 'personneltransfer', 'personneldynamic', 'personnelcare',
    ]
    for (const d of dirs) {
      const content = readFileSync(join(WEB_ROOT, `src/views/${d}/index.vue`), 'utf8')
      expect(content, `views/${d}/index.vue 仍残留 <CenterTabs`).not.toContain('<CenterTabs')
    }
  })
})

describe('工单 15 · 列表页筛选栏/顶栏与员工档案详情壳', () => {
  it('员工标签 orglabels: 动作进顶栏、筛选进左侧栏并隐藏旧顶部筛选行', async () => {
    const { el } = await mountWithShell(OrgLabelsPage, '/org/labels')
    expect(el.querySelector('[data-testid="test-topbar"]')?.textContent).toContain('新增标签')
    expect(el.querySelector('[data-testid="test-filter-rail"]')).toBeTruthy()
    expect(el.querySelector('[data-testid="test-main"] input[placeholder*="搜索标签名称"]')).toBeNull()
  })

  it('异动记录 personneltransfer 与人事动态 personneldynamic: 接入筛选栏并隐藏旧顶部筛选行', async () => {
    const tr = await mountWithShell(PersonnelTransferPage, '/personnel/transfer')
    expect(tr.el.querySelector('[data-testid="test-filter-rail"]')).toBeTruthy()
    expect(tr.el.querySelector('[data-testid="test-main"] input[placeholder*="搜索"]')).toBeNull()

    const dy = await mountWithShell(PersonnelDynamicPage, '/personnel/dynamic')
    expect(dy.el.querySelector('[data-testid="test-filter-rail"]')).toBeTruthy()
    expect(dy.el.querySelector('[data-testid="test-main"] input[placeholder*="搜索"]')).toBeNull()
  })

  it('员工档案详情 personneldetail: 接入单行详情顶栏、第二竖栏分栏与顶栏动作', async () => {
    const { el } = await mountWithShell(PersonnelDetailPage, '/personnel/detail/E-1')
    const header = el.querySelector('[data-testid="test-detail-header"]')
    expect(header).toBeTruthy()
    expect(header?.getAttribute('data-back')).toBe('/personnel')
    expect(header?.textContent).toContain('张三')
    expect(header?.textContent).toContain('正式')
    expect(header?.textContent).toContain('全职')

    const topbar = el.querySelector('[data-testid="test-topbar"]')!
    expect(topbar.textContent).toContain('编辑主档')

    const rail = el.querySelector('[data-testid="test-detail-rail"]')
    expect(rail).toBeTruthy()
    const contractTab = rail?.querySelector<HTMLButtonElement>('button[data-tab-key="contracts"]')
    expect(contractTab).toBeTruthy()
    contractTab!.click()
    await settle()
    expect(el.querySelector('[data-testid="test-main"]')?.textContent).toContain('HT-2026-001')
  })
})
