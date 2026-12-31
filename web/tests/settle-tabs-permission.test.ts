// @vitest-environment jsdom
// 结算管理一级 3 签按权限点显隐 + 结算记录四签按签读口 (ticket 06 下线两旧月报签):
// ① 3 签各挂 act:settle.tab.<签>, 只渲染有权限签 (固定顺序), 默认第一个有权限签;
// ② 无权限深链 ?tab=bill 报错提示 (toast + 页内条) 不回落, 非法 tab 报错;
// ③ 结算记录四签 (我发起的/待我处理/我负责的(商务)/全部) 各调 GET /api/mySettleApplies?tab=, rows 直渲染不前端过滤;
//    商务签对所有能进记录的用户可见 (2026-12-23), 全部签按 act:settle.record.all 显隐。
// 商务签 W1/W2/W3/W5/W9/W10 断言也钉在这里 (API 轨)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn(),
}))
import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { createPinia } from 'pinia'
import SettlePage from '@/views/settle/index.vue'
import SettleRecordPanel from '@/components/SettleRecordPanel.vue'
import { get, post } from '@/api/http'
import { BOOT_ERRORS } from '@/data/helpers'
import { resetProjectsBoot, ensureProjectsBoot } from '@/data/projects'
import {
  MY_SETTLE_ALL_VISIBLE, MY_SETTLE_BIZ, MY_SETTLE_MINE, MY_SETTLE_PENDING, MY_SETTLE_TAB_ROWS,
  ensureSettlesBoot, refreshSettles, resetMySettlesBoot, resetSettlesBoot,
} from '@/data/settleStore'
import type { SettleApply } from '@/data/settles'
import { clearToasts, toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const SESSION_KEY = 'oa-copy.session'

function login(can: string[]): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '项目经理', can }))
}

function applyRow(id: string, extra: Partial<SettleApply> = {}): SettleApply {
  return {
    id, at: '2026-11-01 10:00', pm: '白慧娟', sup: 'S001', proj: 'P7', month: '2026-10',
    payMonth: '2026-11', payer: '镇江嘉创', way: '月末全付', state: '待商务审批', ver: 1,
    note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, coef: 100, bonus: 0, note: '' }],
    ...extra,
  } as SettleApply
}

interface Hit { code?: string, message?: string, data?: unknown }
/** 焊在打桩: 按 URL 分发 (缺省 OK 空行) */
function respond(map: Record<string, Hit>): void {
  getMock.mockImplementation(async (url: unknown) => {
    const hit = map[String(url)]
    if (!hit) return { code: 'OK', message: 'ok', data: { rows: [] } }
    if (hit.code && hit.code !== 'OK') return { code: hit.code, message: hit.message ?? '', data: null }
    return { code: 'OK', message: 'ok', data: hit.data ?? { rows: [] } }
  })
}

interface Host { el: HTMLDivElement, app: App, router: Router }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

async function mountSettle(can: string[], path = '/settle'): Promise<Host> {
  login(can)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/settle', name: 'settle', component: SettlePage }],
  })
  await router.push(path)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(SettlePage as never)
  app.use(createPinia())
  app.use(router)
  app.mount(el)
  await tick()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

async function mountPanel(can: string[]): Promise<{ el: HTMLDivElement, app: App }> {
  login(can)
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] })
  const app = createApp(SettleRecordPanel as never)
  app.use(createPinia())
  app.use(router)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await tick()
  hosts.push({ el, app, router })
  return { el, app }
}

/** 页签行按钮文案 (第 n 组分段签; 结算页顶签是第 0 组; 去掉角标计数) */
const tabLabels = (el: HTMLElement, nth = 0): string[] => {
  const group = [...el.querySelectorAll<HTMLElement>('.inline-flex.bg-panel-2')][nth]
  return group ? [...group.querySelectorAll('button')].map((b) => (b.textContent?.trim() ?? '').replace(/\s+\d+$/, '')) : []
}

const urls = (): string[] => getMock.mock.calls.map((c) => String(c[0]))

async function click(el: HTMLElement, label: string): Promise<void> {
  const b = [...el.querySelectorAll<HTMLButtonElement>('button')].find((x) => x.textContent?.trim().startsWith(label) || x.getAttribute('aria-label') === label)
  if (!b) {
    throw new Error(`找不到按钮「${label}」; 实有: ${[...el.querySelectorAll('button')].map((x) => x.textContent?.trim()).join(' / ')}`)
  }
  b.click()
  await tick()
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } } as never)
  for (const k of ['mine', 'pending', 'biz', 'all'] as const) MY_SETTLE_TAB_ROWS[k].splice(0)
  MY_SETTLE_MINE.clear()
  MY_SETTLE_PENDING.clear()
  MY_SETTLE_BIZ.clear()
  MY_SETTLE_ALL_VISIBLE.value = false
  resetMySettlesBoot()
  delete BOOT_ERRORS.mySettles
  clearToasts()
})

afterEach(() => {
  for (const h of hosts.splice(0)) h.app.unmount()
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
})

describe('结算管理页 · 一级 3 签权限点显隐与默认签', () => {
  it('一个页签点都没有: 出无权限空态 (事实陈述), 不出签行也不渲染任何面板', async () => {
    const host = await mountSettle([])
    expect(tabLabels(host.el)).toEqual([])
    expect(host.el.textContent).toContain('当前账号没有结算页面的访问权限')
    expect(host.el.textContent).not.toContain('没有符合条件的结算单')
  })

  it('只渲染有权限点的签 (固定顺序), 旧月报两签已彻底移除, 默认选第一个有权限签', async () => {
    const host = await mountSettle(['settle.tab.urge', 'settle.tab.bill'])
    expect(tabLabels(host.el)).toEqual(['结算单', '催促记录'])
    expect(host.el.textContent).not.toContain('项目结算月报')
    expect(host.el.textContent).not.toContain('结算打款月报')
    // 默认签 = 固定顺序里排最前有权限的「结算单」: 结算单空态文案在屏
    expect(host.el.textContent).toContain('没有符合条件的结算单')
    expect(host.el.textContent).not.toContain('当前账号没有结算页面的访问权限')
    expect(urls().some((u) => u.includes('settleMonths'))).toBe(false)
  })

  it('默认签按固定顺序取第一个有权限签 (非权限点数组顺序), 切签后保留 3 签', async () => {
    const host = await mountSettle(['settle.tab.urge', 'settle.tab.record'])
    expect(tabLabels(host.el)).toEqual(['结算记录', '催促记录'])
    await click(host.el, '催促记录')
    expect(tabLabels(host.el)).toEqual(['结算记录', '催促记录'])
  })

  it('旧月报深链 ?tab=projMonth|payMonth 按非法签报错, 不渲染旧面板', async () => {
    for (const old of ['projMonth', 'payMonth']) {
      const host = await mountSettle(['settle.tab.record'], `/settle?tab=${old}`)
      expect(host.el.textContent).toContain('结算页签不合法')
      expect(tabLabels(host.el)).toEqual(['结算记录'])
      expect(host.el.textContent).not.toContain('项目结算月报')
      expect(host.el.textContent).not.toContain('结算打款月报')
    }
  })

  it('无权限深链 ?tab=bill: 报错提示 (页内条 + err toast) 不回落别的签, query 照旧清掉', async () => {
    const host = await mountSettle(['settle.tab.record'], '/settle?tab=bill')
    expect(tabLabels(host.el)).toEqual(['结算记录'])
    expect(host.el.textContent).toContain('无权查看该页签')
    expect(toasts.some((t) => t.kind === 'err' && t.msg === '无权查看该页签')).toBe(true)
    // 不回落: 没有被激活的结算单签内容 (结算单空态文案不出现)
    expect(host.el.textContent).not.toContain('没有符合条件的结算单')
    expect(host.router.currentRoute.value.query.tab).toBeUndefined()
  })

  it('非法深链 ?tab=foo: 报错「结算页签不合法」并留在默认签', async () => {
    const host = await mountSettle(['settle.tab.record'], '/settle?tab=foo')
    expect(host.el.textContent).toContain('结算页签不合法')
    expect(toasts.some((t) => t.kind === 'err' && t.msg === '结算页签不合法')).toBe(true)
    expect(tabLabels(host.el)).toEqual(['结算记录'])
  })
})

describe('结算记录四签 · 各调对应 tab 且 rows 直渲染', () => {
  it('四签各调 /mySettleApplies?tab= 且服务端 rows 原样上屏 (不按人二次过滤)', async () => {
    const a = applyRow('SA-2612-901', { pm: '赵一凡', supplierName: '直渲染甲' })
    const b = applyRow('SA-2612-902', { pm: '白慧娟', supplierName: '待处理乙' })
    respond({
      '/mySettleApplies?tab=mine': { data: { rows: [a], mine: ['SA-2612-901'], pending: [], allVisible: true } },
      '/mySettleApplies?tab=pending': { data: { rows: [b], mine: ['SA-2612-901'], pending: ['SA-2612-902'], allVisible: true } },
      '/mySettleApplies?tab=all': { data: { rows: [a, b], mine: ['SA-2612-901'], pending: ['SA-2612-902'], allVisible: true } },
    })
    const m = await mountPanel(['settle.tab.record', 'settle.record.all'])
    expect(urls()).toContain('/mySettleApplies?tab=mine')
    expect(tabLabels(m.el)).toEqual(['我发起的', '待我处理', '我负责的(商务)', '全部'])
    // 「我发起的」行直用服务端 rows: pm 不是会话人 (赵一凡) 也照渲染, 证明前端不按人过滤
    expect(m.el.textContent).toContain('直渲染甲')
    expect(m.el.textContent).not.toContain('待处理乙')

    await click(m.el, '待我处理')
    expect(urls()).toContain('/mySettleApplies?tab=pending')
    expect(m.el.textContent).toContain('待处理乙')
    expect(m.el.textContent).not.toContain('直渲染甲')

    await click(m.el, '全部')
    expect(urls()).toContain('/mySettleApplies?tab=all')
    expect(m.el.textContent).toContain('直渲染甲')
    expect(m.el.textContent).toContain('待处理乙')
  })

  it('无 act:settle.record.all 点 → 「全部」签不渲染 (服务端 allVisible 不越权)', async () => {
    respond({
      '/mySettleApplies?tab=mine': {
        data: { rows: [applyRow('SA-2612-911', { supplierName: '我的单' })], mine: ['SA-2612-911'], pending: [], allVisible: true },
      },
    })
    const m = await mountPanel(['settle.tab.record'])
    expect(tabLabels(m.el)).toEqual(['我发起的', '待我处理', '我负责的(商务)'])
    expect([...m.el.querySelectorAll('button')].some((b) => b.textContent?.trim() === '全部')).toBe(false)
  })

  it('待我处理桶非空 → 默认开「待我处理」并拉 tab=pending', async () => {
    respond({
      '/mySettleApplies?tab=mine': {
        data: { rows: [applyRow('SA-2612-921', { supplierName: '本人草稿', state: '草稿' })], mine: ['SA-2612-921'], pending: ['SA-2612-922'], allVisible: false },
      },
      '/mySettleApplies?tab=pending': {
        data: { rows: [applyRow('SA-2612-922', { pm: '赵一凡', supplierName: '待我审批单' })], mine: ['SA-2612-921'], pending: ['SA-2612-922'], allVisible: false },
      },
    })
    const m = await mountPanel(['settle.tab.record'])
    expect(urls()).toContain('/mySettleApplies?tab=pending')
    expect(m.el.textContent).toContain('待我审批单')
    expect(m.el.textContent).not.toContain('本人草稿')
  })
})

describe('商务签 W1/W2/W3/W5/W9/W10 (API 轨)', () => {
  it('W1 签序: 无 record.all 点 → 商务签置末; 有该点 → 末位多「全部」; 文案半角括号', async () => {
    const m1 = await mountPanel(['settle.tab.record'])
    expect(tabLabels(m1.el)).toEqual(['我发起的', '待我处理', '我负责的(商务)'])
    const m2 = await mountPanel(['settle.tab.record', 'settle.record.all'])
    expect(tabLabels(m2.el)).toEqual(['我发起的', '待我处理', '我负责的(商务)', '全部'])
  })

  it('W2/W9 点商务签 → GET ?tab=biz 且 rows 直渲染; 明细吃 union 开整批抽屉, 写后重拉仍走 ?tab=biz', async () => {
    const row = applyRow('SA-2612-931', { proj: 'PRJ-D104', pm: '赵一凡', batch: 'BT-202612-001', supplierName: '商务直渲染单' })
    respond({
      '/mySettleApplies?tab=mine': { data: { rows: [], mine: [], pending: [], biz: ['SA-2612-931'], allVisible: false } },
      '/mySettleApplies?tab=biz': { data: { rows: [row], mine: [], pending: [], biz: ['SA-2612-931'], allVisible: false } },
    })
    postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { ...row, state: '待供应商确认' } } as never)
    const m = await mountPanel(['settle.tab.record', 'settle.bizApprove'])
    await click(m.el, '我负责的(商务)')
    expect(urls()).toContain('/mySettleApplies?tab=biz')
    // rows 直渲染: 发起人不是会话人也照出 (前端不二次过滤)
    expect(m.el.textContent).toContain('商务直渲染单')
    // union 含 biz 缓存行 → 点明细开整批抽屉
    await click(m.el, '明细')
    expect(m.el.textContent).toContain('BT-202612-001')
    const bizCalls = (): number => urls().filter((u) => u === '/mySettleApplies?tab=biz').length
    const mineCalls = (): number => urls().filter((u) => u === '/mySettleApplies?tab=mine').length
    const before = bizCalls()
    const beforeMine = mineCalls()
    await click(m.el, '商务通过')
    // 商务通过已改为内联直过（无额外确认框），直接触发 /settle/pass 并重拉 ?tab=biz
    // 写后重拉当前签 = biz; 已加载的别的签也一并重拉 (防 union 首见旧签盖住新状态)
    expect(bizCalls()).toBeGreaterThan(before)
    expect(mineCalls()).toBeGreaterThan(beforeMine)
  })

  it('详情优先当前签最新行: 旧 pending 缓存不盖住列表已结算', async () => {
    MY_SETTLE_TAB_ROWS.pending.push(applyRow('SA-2612-941', { state: '待财务审批' }))
    respond({
      '/mySettleApplies?tab=mine': { data: { rows: [], mine: [], pending: [], biz: [], allVisible: true } },
      '/mySettleApplies?tab=all': {
        data: { rows: [applyRow('SA-2612-941', { state: '已结算' })], mine: [], pending: [], biz: [], allVisible: true },
      },
    })
    const m = await mountPanel(['settle.tab.record', 'settle.record.all'])
    await click(m.el, '全部')
    await click(m.el, '明细')
    const dr = m.el.querySelector<HTMLElement>('div.fixed.inset-0')
    expect(dr?.textContent).toContain('已结算')
    expect(dr?.textContent).not.toContain('审批中')
  })

  it('W3 角标按批去重: biz 桶同批两行 → 商务签角标 1', async () => {
    respond({
      '/mySettleApplies?tab=mine': {
        data: {
          rows: [],
          mine: [],
          pending: [],
          biz: ['SA-2612-951', 'SA-2612-952'],
          allVisible: false,
        },
      },
      '/mySettleApplies?tab=biz': {
        data: {
          rows: [
            applyRow('SA-2612-951', { batch: 'BT-202612-009', supplierName: '同批甲' }),
            applyRow('SA-2612-952', { batch: 'BT-202612-009', supplierName: '同批乙' }),
          ],
          mine: [],
          pending: [],
          biz: ['SA-2612-951', 'SA-2612-952'],
          allVisible: false,
        },
      },
    })
    const m = await mountPanel(['settle.tab.record'])
    await click(m.el, '我负责的(商务)')
    const badge = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('我负责的(商务)'))
    expect(badge?.textContent?.trim()).toBe('我负责的(商务) 1')
  })

  it('W5 空态: 无行 → 「还没有你负责的商务结算申请」; 筛选无命中 → 「没有符合条件的结算申请」; 切签清筛选', async () => {
    respond({
      '/mySettleApplies?tab=mine': { data: { rows: [applyRow('SA-2612-961', { supplierName: '我的单' })], mine: ['SA-2612-961'], pending: [], biz: [], allVisible: false } },
      '/mySettleApplies?tab=biz': { data: { rows: [], mine: ['SA-2612-961'], pending: [], biz: [], allVisible: false } },
    })
    const m = await mountPanel(['settle.tab.record'])
    await click(m.el, '我负责的(商务)')
    expect(m.el.textContent).toContain('还没有你负责的商务结算申请')
    const box = m.el.querySelector<HTMLInputElement>('input[type="search"]')
    expect(box).toBeTruthy()
    box!.value = '查无此单'
    box!.dispatchEvent(new Event('input'))
    box!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }))
    await tick()
    expect(m.el.textContent).toContain('没有符合条件的结算申请')
    await click(m.el, '我发起的')
    expect(m.el.querySelector<HTMLInputElement>('input[type="search"]')?.value).toBe('')
  })

  it('W10 响应缺 biz 键: 不崩, mine 换水与角标照常', async () => {
    respond({
      '/mySettleApplies?tab=mine': { data: { rows: [applyRow('SA-2612-971', { supplierName: '旧后端行' })], mine: ['SA-2612-971'], pending: [], allVisible: false } },
    })
    const m = await mountPanel(['settle.tab.record'])
    expect(m.el.textContent).toContain('旧后端行')
    expect(m.el.textContent).not.toContain('读取我的结算申请')
    const badge = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('我发起的'))
    expect(badge?.textContent?.trim()).toBe('我发起的 1')
    expect([...MY_SETTLE_BIZ]).toEqual([])
  })
})


describe('结算单搜索范围', () => {
  afterEach(async () => {
    respond({})
    resetProjectsBoot()
    resetSettlesBoot()
    await Promise.all([ensureProjectsBoot(), ensureSettlesBoot()])
  })

  it('结算单搜索只匹配可见且仍关联的申请', async () => {
    resetSettlesBoot()
    resetProjectsBoot()
    respond({
      '/projects': { data: { rows: [{ id: 'P7', name: 'Alpha 测试项目' }] } },
      '/settleApplies': { data: { rows: [applyRow('SA-A', { pm: '甲方发起人' })] } },
      '/mySettleApplies?tab=mine': { data: { rows: [applyRow('SA-B', { pm: '乙方发起人' })] } },
      '/settleBills': { data: { rows: [
        { id: 'SB-TEST-1', payMonth: '2026-11', sup: 'S001', applies: ['SA-A', 'SA-B'], payer: '镇江嘉创', supplierName: '测试供应商' },
        { id: 'SB-TEST-2', payMonth: '2026-11', sup: 'S001', applies: [], released: ['SA-A'], payer: '镇江嘉创', state: '已退回' },
      ] } },
      '/settleBillTabs?tab=all': { data: { rows: [
        { id: 'SB-TEST-1', payMonth: '2026-11', sup: 'S001', applies: ['SA-A', 'SA-B'], payer: '镇江嘉创', supplierName: '测试供应商' },
        { id: 'SB-TEST-2', payMonth: '2026-11', sup: 'S001', applies: [], released: ['SA-A'], payer: '镇江嘉创', state: '已退回' },
      ] } },
    })
    await ensureProjectsBoot()
    const { el } = await mountSettle(['settle.tab.bill', 'settle.bill.all', 'settle.tab.record'])
    await click(el, '结算单')
    const input = el.querySelector<HTMLInputElement>('input[type="search"]')!
    const search = async (kw: string): Promise<void> => {
      input.value = kw
      input.dispatchEvent(new Event('input'))
      input.dispatchEvent(new Event('blur'))
      await tick()
    }
    expect(el.textContent).toContain('SB-TEST-1')
    await search('　alpha ')
    expect(el.textContent).toContain('SB-TEST-1')
    expect(el.textContent).not.toContain('SB-TEST-2')

    type ReadResult = Awaited<ReturnType<typeof get>>
    let resolveRead!: (response: ReadResult) => void
    const pending = new Promise<ReadResult>((resolve) => { resolveRead = resolve })
    const read = getMock.getMockImplementation()!
    getMock.mockReturnValueOnce(pending)
    const refreshing = refreshSettles()
    await tick()
    const whileRefreshing = el.textContent
    resolveRead(await read('/settleApplies'))
    await refreshing
    expect(whileRefreshing).toContain('SB-TEST-1')

    await search('甲方发起人')
    expect(el.textContent).toContain('SB-TEST-1')
    await search('乙方发起人')
    expect(el.textContent).not.toContain('SB-TEST-1')
    await search('alpha 测试')
    expect(el.textContent).toContain('SB-TEST-1')
    await search('测试供应商')
    expect(el.textContent).toContain('SB-TEST-1')
    await search('alpha 甲方')
    expect(el.textContent).not.toContain('SB-TEST-1')
    await search('sb-test-2')
    expect(el.textContent).toContain('SB-TEST-2')
  })
})
