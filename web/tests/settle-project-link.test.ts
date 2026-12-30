// @vitest-environment jsdom
// 结算管理跳转项目详情 (web 主站):
// - billDocRows 保留项目编号 projId (空回退行 projId='')，同名不同项目不合并
// - SettleProjectLink 统一权限/可见性/自跳/门户降级判据
// - SettleRecordPanel 列表项目列可跳转且阻止冒泡开抽屉; 行其余区域仍开抽屉
// - SettleDetailModal 仅「共用信息 → 项目」可跳转; 项目详情页内/门户降级为纯文本
// - SettleBillDetailModal「单据行」与「关联结算申请」两表项目列可跳转; 门户/空回退行降级为纯文本
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import { createPinia, setActivePinia } from 'pinia'
import { createApp, nextTick, type App } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { billDocRows } from '@/biz/settle'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import SettleProjectLink from '@/components/SettleProjectLink.vue'
import SettleRecordPanel from '@/components/SettleRecordPanel.vue'
import { PROJECTS, type Project } from '@/data/projects'
import { SETTLE_APPLIES, type SettleApply, type SettleBill, type SettleLine } from '@/data/settles'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

function mkLine(p: Partial<SettleLine> = {}): SettleLine {
  return { type: '图像标注', unit: '张', stage: '标注', qty: 100, price: 2, amount: 200, bonus: 0, note: '', ...p }
}

function mkApply(p: Partial<SettleApply> & { id: string }): SettleApply {
  return {
    at: '2026-12-01 10:00', pm: '沈枭雄', sup: 'S001', supplierName: '供应商甲', proj: 'PRJ-D101',
    month: '2026-11', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state: '待商务审批',
    ver: 1, note: '', steps: [], lines: [mkLine()],
    ...p,
  } as SettleApply
}

function mkBill(p: Partial<SettleBill> = {}): SettleBill {
  return {
    id: 'SB-LINK-001', sup: 'S001', supplierName: '供应商甲', payer: '镇江嘉创',
    month: '2026-11', payMonth: '2026-12', amount: 200, bonus: 0, state: '待付款',
    mid: 100, end: 100, bank: '工商银行', acct: '62220001', applies: ['SA-LINK-1'], released: [],
    genAt: '2026-12-01', genBy: '测试', batchNote: '', payNote: '', payNoteLogs: [],
    costAt: '', costNode: '', agreementNo: '', periods: ['2026-11'], supplement: false,
    ver: 1, rejectNote: '', stampFiles: [], invFiles: [], logs: [], rounds: [],
    ...p,
  } as SettleBill
}

const origProjects: Project[] = []
const origApplies: SettleApply[] = []

beforeEach(() => {
  origProjects.splice(0, origProjects.length, ...PROJECTS)
  origApplies.splice(0, origApplies.length, ...SETTLE_APPLIES)
})

afterEach(() => {
  PROJECTS.splice(0, PROJECTS.length, ...origProjects)
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...origApplies)
  localStorage.clear()
  document.body.innerHTML = ''
})

describe('Slice 1: billDocRows 保留项目编号 projId', () => {
  it('正常行带出 projId; 同名不同项目编号不合并; 空回退行 projId 为空串', () => {
    const bill = mkBill({ applies: ['SA-A', 'SA-B'] })
    const applies = [
      mkApply({ id: 'SA-A', proj: 'PRJ-X1' }),
      mkApply({ id: 'SA-B', proj: 'PRJ-X2' }),
    ]
    const rows = billDocRows(bill, applies, () => '同名项目')
    expect(rows.map((r) => ({ projId: r.projId, proj: r.proj }))).toEqual([
      { projId: 'PRJ-X1', proj: '同名项目' },
      { projId: 'PRJ-X2', proj: '同名项目' },
    ])

    const emptyRows = billDocRows(mkBill({ applies: [] }), [], (id) => id)
    expect(emptyRows).toHaveLength(1)
    expect(emptyRows[0]?.projId).toBe('')
    expect(emptyRows[0]?.proj).toBe('—')
  })
})

function mkRouter() {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/settle', name: 'settle', component: { template: '<div />' } },
      { path: '/project/:id', name: 'project-detail', component: { template: '<div />' } },
      { path: '/:pathMatch(.*)*', component: { template: '<div />' } },
    ],
  })
}

async function mountWithEnv(
  comp: unknown,
  props: Record<string, unknown>,
  opts: { session?: Record<string, unknown>, path?: string, withRouter?: boolean, withPinia?: boolean } = {},
): Promise<{ app: App, el: HTMLDivElement, router?: ReturnType<typeof mkRouter> }> {
  const { withRouter = true, withPinia = true, path = '/settle', session } = opts
  const app = createApp(comp as never, props)
  app.directive('oa-tip', {})
  if (withPinia) {
    const pinia = createPinia()
    setActivePinia(pinia)
    app.use(pinia)
    if (session) {
      localStorage.setItem('oa-copy.session', JSON.stringify(session))
      useAuthStore().adopt(session as never)
    }
  }
  let router: ReturnType<typeof mkRouter> | undefined
  if (withRouter) {
    router = mkRouter()
    await router.push(path)
    await router.isReady()
    app.use(router)
  }
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { app, el, router }
}

function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

describe('Slice 2: SettleProjectLink 统一权限与降级判据', () => {
  it('有 page:project 权限且项目在 PROJECTS 中 → 渲染指向 /project/:id 的链接', async () => {
    const m = await mountWithEnv(SettleProjectLink, { projId: 'PRJ-D101', label: '演示项目' }, {
      session: { user: 'u1', name: '测试', role: '财务', menus: ['settle', 'project'] },
    })
    const a = m.el.querySelector('a')
    expect(a).toBeTruthy()
    expect(a?.getAttribute('href')).toBe('/project/PRJ-D101')
    expect(a?.textContent?.trim()).toBe('演示项目')
    teardown(m)
  })

  it('无 page:project 权限 → 降级为纯文本', async () => {
    const m = await mountWithEnv(SettleProjectLink, { projId: 'PRJ-D101', label: '演示项目' }, {
      session: { user: 'u1', name: '测试', role: '自定义角色', menus: ['settle'] },
    })
    expect(m.el.querySelector('a')).toBeNull()
    expect(m.el.textContent?.trim()).toBe('演示项目')
    teardown(m)
  })

  it('项目不在 PROJECTS 中（范围外或已删）→ 降级为纯文本', async () => {
    const m = await mountWithEnv(SettleProjectLink, { projId: 'PRJ-NOT-VISIBLE', label: '不可见项目' }, {
      session: { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] },
    })
    expect(m.el.querySelector('a')).toBeNull()
    expect(m.el.textContent?.trim()).toBe('不可见项目')
    teardown(m)
  })

  it('门户形态（无 Pinia/无主站路由）→ 降级为纯文本且不报错', async () => {
    const m = await mountWithEnv(SettleProjectLink, { projId: 'PRJ-D101', label: '演示项目', portal: true }, {
      withPinia: false,
      withRouter: false,
    })
    expect(m.el.querySelector('a')).toBeNull()
    expect(m.el.textContent?.trim()).toBe('演示项目')
    teardown(m)
  })

  it('已在目标项目详情页内 → 降级为纯文本避免自跳', async () => {
    const m = await mountWithEnv(SettleProjectLink, { projId: 'PRJ-D101', label: '演示项目' }, {
      path: '/project/PRJ-D101',
      session: { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] },
    })
    expect(m.el.querySelector('a')).toBeNull()
    expect(m.el.textContent?.trim()).toBe('演示项目')
    teardown(m)
  })

  it('projId 为空 → 降级为纯文本', async () => {
    const m = await mountWithEnv(SettleProjectLink, { projId: '', label: '—' }, {
      session: { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] },
    })
    expect(m.el.querySelector('a')).toBeNull()
    expect(m.el.textContent?.trim()).toBe('—')
    teardown(m)
  })
})

describe('Slice 3: SettleRecordPanel 列表项目列跳转与冒泡隔离', () => {
  it('点项目名跳 /project/:id 且不开申请明细抽屉; 点行其余区域仍开抽屉', async () => {
    const proj = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, mkApply({ id: 'SA-LINK-R1', proj: proj.id }))
    const session = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] }
    const m = await mountWithEnv(SettleRecordPanel, {}, { session, path: '/settle' })
    const row = m.el.querySelector('tbody tr')!
    const link = row.querySelector<HTMLAnchorElement>('a')!
    expect(link).toBeTruthy()
    expect(link.getAttribute('href')).toBe(`/project/${proj.id}`)
    expect(link.textContent?.trim()).toBe(proj.name)

    link.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }))
    await flushPromises()
    await nextTick()
    expect(m.router?.currentRoute.value.path).toBe(`/project/${proj.id}`)
    expect(m.el.querySelector('div.fixed.inset-0')).toBeNull()

    await m.router?.push('/settle')
    await nextTick()
    const supCell = row.querySelectorAll('td')[2]!
    supCell.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await flushPromises()
    await nextTick()
    expect(m.el.querySelector('div.fixed.inset-0')?.textContent).toContain('SA-LINK-R1')
    teardown(m)
  })

  it('无 page:project 权限时列表项目列降级为纯文本', async () => {
    const proj = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, mkApply({ id: 'SA-LINK-R2', proj: proj.id }))
    const session = { user: 'shenxiong', name: '沈枭雄', role: '自定义角色', menus: ['settle'] }
    const m = await mountWithEnv(SettleRecordPanel, {}, { session, path: '/settle' })
    const row = m.el.querySelector('tbody tr')!
    expect(row.querySelector('a')).toBeNull()
    expect(row.textContent).toContain(proj.name)
    teardown(m)
  })
})

describe('Slice 4: SettleDetailModal 仅共用信息→项目可跳转', () => {
  it('主站形态仅在「共用信息 → 项目」渲染 1 个跳往 /project/:id 的链接', async () => {
    const proj = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    const apply = mkApply({ id: 'SA-LINK-D1', proj: proj.id })
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, apply)
    const session = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] }
    const m = await mountWithEnv(SettleDetailModal, { apply, rows: [apply] }, { session, path: '/settle' })
    const links = [...m.el.querySelectorAll('a')].filter((a) => a.getAttribute('href') === `/project/${proj.id}`)
    expect(links).toHaveLength(1)
    expect(links[0]?.textContent?.trim()).toBe(proj.name)
    teardown(m)
  })

  it('在对应项目详情页内打开时不渲染项目链接', async () => {
    const proj = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    const apply = mkApply({ id: 'SA-LINK-D2', proj: proj.id })
    const session = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] }
    const m = await mountWithEnv(SettleDetailModal, { apply, rows: [apply] }, { session, path: `/project/${proj.id}` })
    expect(m.el.querySelector('a[href^="/project/"]')).toBeNull()
    teardown(m)
  })

  it('门户形态不渲染项目链接', async () => {
    const apply = mkApply({ id: 'SA-LINK-D3', proj: 'PRJ-D101' })
    const m = await mountWithEnv(SettleDetailModal, { apply, portal: true }, { withPinia: false, withRouter: false })
    expect(m.el.querySelector('a[href^="/project/"]')).toBeNull()
    teardown(m)
  })
})

describe('Slice 5: SettleBillDetailModal 单据行与关联结算申请两表项目跳转', () => {
  it('主站形态下两张子表项目列均渲染指向 /project/:id 的链接', async () => {
    const projA = PROJECTS.find((p) => p.id === 'PRJ-D101')!
    const projB = PROJECTS.find((p) => p.id === 'PRJ-D104')!
    const a1 = mkApply({ id: 'SA-BILL-1', proj: projA.id, lines: [mkLine({ amount: 200 })] })
    const a2 = mkApply({ id: 'SA-BILL-2', proj: projB.id, lines: [mkLine({ amount: 200 })] })
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, a1, a2)
    const bill = mkBill({ id: 'SB-LINK-10', applies: [a1.id, a2.id], amount: 400 })
    const session = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] }
    const m = await mountWithEnv(SettleBillDetailModal, { bill }, { session, path: '/settle' })
    const linksA = [...m.el.querySelectorAll(`a[href="/project/${projA.id}"]`)]
    const linksB = [...m.el.querySelectorAll(`a[href="/project/${projB.id}"]`)]
    expect(linksA).toHaveLength(2)
    expect(linksB).toHaveLength(2)
    expect(linksA[0]?.textContent?.trim()).toBe(projA.name)
    expect(linksB[0]?.textContent?.trim()).toBe(projB.name)
    teardown(m)
  })

  it('无关联申请的空回退单据行不渲染项目链接', async () => {
    const bill = mkBill({ id: 'SB-LINK-EMPTY', applies: [], released: [] })
    const session = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'] }
    const m = await mountWithEnv(SettleBillDetailModal, { bill }, { session, path: '/settle' })
    expect(m.el.querySelector('a[href^="/project/"]')).toBeNull()
    teardown(m)
  })

  it('门户形态下两张子表均不渲染项目链接', async () => {
    const a1 = mkApply({ id: 'SA-BILL-P1', proj: 'PRJ-D101' })
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, a1)
    const bill = mkBill({ id: 'SB-LINK-P1', applies: [a1.id], amount: 200 })
    const m = await mountWithEnv(SettleBillDetailModal, { bill, portal: true }, { withPinia: false, withRouter: false })
    expect(m.el.querySelector('a[href^="/project/"]')).toBeNull()
    teardown(m)
  })
})
