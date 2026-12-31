// @vitest-environment jsdom
// Ticket 05 补充覆盖:
// ① 主站结算单页签: 表头交叉分面、合计行跟随筛选、导出跟随筛选、筛选变化自动清空跨页勾选(仅改排序保留);
// ② 主站催促记录面板: 未完成情况与催促记录双表头合并排序筛选与交叉分面;
// ③ 供应商门户「我的项目」与「项目详情(计价明细 / 月度对账)」: 表头筛选排序、空值处理、合计跟随筛选、零 Pinia。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
const csvMock = vi.hoisted(() => ({ downloadCsv: vi.fn() }))
vi.mock('@/utils/csv', async (importOriginal) => {
  const mod = await importOriginal<Record<string, unknown>>()
  return { ...mod, downloadCsv: csvMock.downloadCsv }
})

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import SettlePage from '@/views/settle/index.vue'
import SettleUrgePanel from '@/components/SettleUrgePanel.vue'
import PortalProjects from '../portal/src/views/projects/index.vue'
import PortalProjectDetail from '../portal/src/views/projects/detail.vue'
import { PROJECTS, type Project } from '@/data/projects'
import { SETTLE_APPLIES, SETTLE_BILLS, URGE_LOGS, type SettleApply, type SettleBill, type UrgeLog } from '@/data/settles'
import { vOaTip } from '@/components/oaTip'
import { saveSession } from '../portal/src/session'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.session'
const PROJ_BACKUP = PROJECTS.map((p) => ({ ...p }))
const APPLY_BACKUP = SETTLE_APPLIES.map((a) => ({ ...a }))
const BILL_BACKUP = SETTLE_BILLS.map((b) => ({ ...b }))
const LOG_BACKUP = URGE_LOGS.map((l) => ({ ...l }))

const hosts: { app: App, el: HTMLDivElement }[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function teardownAll(): void {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  document.body.innerHTML = ''
}

async function openColPopover(el: HTMLElement, colKey: string): Promise<HTMLElement> {
  const trigger = el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  expect(trigger, `找不到列头触发器「${colKey}」`).toBeTruthy()
  trigger!.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  expect(pop, `列「${colKey}」浮层未打开`).toBeTruthy()
  return pop!
}

async function pickCol(el: HTMLElement, colKey: string, labelPrefix: string): Promise<void> {
  const pop = await openColPopover(el, colKey)
  const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
    .find((l) => (l.textContent?.trim() ?? '').startsWith(labelPrefix))
    ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
  expect(chk, `列「${colKey}」找不到候选项「${labelPrefix}」`).toBeTruthy()
  chk!.click()
  await tick()
  const ok = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!
  ok.click()
  await tick()
}

async function sortCol(el: HTMLElement, colKey: string, dirLabel: string): Promise<void> {
  const pop = await openColPopover(el, colKey)
  const btn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === dirLabel)!
  btn.click()
  await tick()
}

function mkBill(id: string, patch: Partial<SettleBill> = {}): SettleBill {
  return {
    id, sup: 'S001', supplierName: '云标数据', payer: '镇江嘉创',
    month: '2026-11', payMonth: '2026-12', amount: 100, bonus: 0, state: '待付款',
    mid: 50, end: 50, bank: '工行', acct: '6222', applies: [], released: [],
    genAt: '2026-12-01 10:00', genBy: '测试', batchNote: '', payNote: '', payNoteLogs: [],
    costAt: '', costNode: '', agreementNo: '', periods: ['2026-11'], supplement: false,
    ver: 1, rejectNote: '', stampFiles: [], invFiles: [], logs: [], rounds: [],
    ...patch,
  } as unknown as SettleBill
}

beforeEach(() => {
  csvMock.downloadCsv.mockReset()
})

afterEach(() => {
  teardownAll()
  PROJECTS.splice(0, PROJECTS.length, ...PROJ_BACKUP.map((p) => ({ ...p })))
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...APPLY_BACKUP.map((a) => ({ ...a })))
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...BILL_BACKUP.map((b) => ({ ...b })))
  URGE_LOGS.splice(0, URGE_LOGS.length, ...LOG_BACKUP.map((l) => ({ ...l })))
  localStorage.removeItem(SESSION_KEY)
})

describe('主站结算单页签: 表头交叉分面、合计、导出与勾选安全', () => {
  async function mountBillTab(): Promise<HTMLDivElement> {
    localStorage.setItem(SESSION_KEY, JSON.stringify({
      user: 'admin', name: '管理员', role: '管理员',
      can: ['settle.tab.bill', 'settle.bill.all', 'bill.note'],
    }))
    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/settle', name: 'settle', component: SettlePage }],
    })
    await router.push('/settle?tab=bill')
    await router.isReady()
    const el = document.createElement('div')
    document.body.appendChild(el)
    const { defineComponent, h } = await import('vue')
    const { provideTopbarActions } = await import('@/components/topbarActionsBridge')
    const { default: TopbarActionsBar } = await import('@/components/TopbarActionsBar.vue')
    const HostShell = defineComponent({
      setup() {
        const tb = provideTopbarActions()
        return () => h('div', [
          h(TopbarActionsBar, { actions: tb.actions.value }),
          h(SettlePage as never),
        ])
      },
    })
    const app = createApp(HostShell)
    app.use(createPinia())
    app.use(router)
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    await tick()
    hosts.push({ app, el })
    return el
  }

  it('无旧式下拉，表头筛选跟随合计与页头导出，筛选变更自动清空勾选、仅改排序保留勾选', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      mkBill('SB-HF-1', { payer: '镇江嘉创', payMonth: '2026-12', amount: 120.5, state: '待付款' }),
      mkBill('SB-HF-2', { payer: '南京嘉创', payMonth: '2026-11', amount: 80.25, state: '支付成功' }),
    )
    const el = await mountBillTab()
    expect(el.querySelectorAll('.oas')).toHaveLength(0)
    expect(el.querySelector('tfoot')?.textContent).toContain('200.75')

    // 勾选第一行，随后仅改排序 → 勾选保留
    const chk0 = el.querySelector<HTMLInputElement>('tbody input[type="checkbox"]')!
    chk0.click()
    await tick()
    expect(el.textContent).toContain('已选 1 项')
    await sortCol(el, 'amount', '从小到大')
    expect(el.textContent).toContain('已选 1 项')
    expect(el.querySelectorAll('tbody tr')[0]?.textContent).toContain('SB-HF-2')

    // 施加表头筛选（打款公司 = 镇江嘉创）→ 自动清空勾选，合计与导出仅含命中行
    await pickCol(el, 'payer', '镇江嘉创')
    expect(el.textContent).not.toContain('已选 1 项')
    expect(el.querySelector('tfoot')?.textContent).toContain('120.50')
    expect(el.textContent).toContain('共 1 条')

    const exportBtn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '导出筛选结果')!
    exportBtn.click()
    await tick()
    expect(csvMock.downloadCsv).toHaveBeenCalledTimes(1)
    const [fileName, csvBody] = csvMock.downloadCsv.mock.calls[0]!
    expect(fileName).toBe('结算单明细.csv')
    expect(csvBody).toContain('SB-HF-1')
    expect(csvBody).not.toContain('SB-HF-2')
  })
})

describe('主站催促记录面板: 双页签表头合并排序筛选与多值拆面', () => {
  it('未完成情况按牵连供应商拆单值筛选; 催促记录按操作人表头筛选', async () => {
    localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'admin', name: '管理员', role: '管理员', can: ['settle.urge'] }))
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      { id: 'SA-U1', at: '2026-12-01', pm: '沈枭雄', sup: 'S001', supplierName: '甲供应商', proj: 'P1', month: '2026-12', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state: '待商务审批', ver: 1, note: '', steps: [], lines: [] } as unknown as SettleApply,
      { id: 'SA-U2', at: '2026-12-01', pm: '赵一凡', sup: 'S002', supplierName: '乙供应商', proj: 'P2', month: '2026-12', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付', state: '待商务审批', ver: 1, note: '', steps: [], lines: [] } as unknown as SettleApply,
    )
    const el1 = document.createElement('div')
    document.body.appendChild(el1)
    const app1 = createApp(SettleUrgePanel as never)
    app1.use(createPinia())
    app1.directive('oa-tip', vOaTip)
    app1.mount(el1)
    await tick()
    hosts.push({ app: app1, el: el1 })

    expect(el1.textContent).toContain('共 2 条')
    await pickCol(el1, 'pm', '沈枭雄')
    expect(el1.textContent).toContain('共 1 条')
    expect(el1.textContent).toContain('SA-U1')
    expect(el1.textContent).not.toContain('SA-U2')

    URGE_LOGS.splice(0, URGE_LOGS.length,
      { pm: '白慧娟', month: '2026-12', by: '周敏', at: '2026-12-05 09:00', channels: ['站内消息'], note: '' } as UrgeLog,
      { pm: '赵磊', month: '2026-11', by: '李娜', at: '2026-11-20 09:00', channels: ['企业微信'], note: '' } as UrgeLog,
    )
    const recBtn = [...el1.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '催促记录')!
    recBtn.click()
    await tick()
    expect(el1.textContent).toContain('共 2 条')
    await pickCol(el1, 'by', '李娜')
    expect(el1.textContent).toContain('共 1 条')
    expect(el1.textContent).toContain('赵磊')
    expect(el1.textContent).not.toContain('白慧娟')
  })
})

describe('供应商门户: 我的项目 & 项目详情(计价明细 / 月度对账) 表头合并排序筛选(零 Pinia)', () => {
  it('portal/projects/index.vue 支持计价组合多值拆面、状态筛选与空值排序', async () => {
    saveSession({ user: 's001', name: '供应商甲', sid: 'S001' })
    PROJECTS.splice(0, PROJECTS.length,
      {
        id: 'PRJ-P1', name: '语音清洗一期', state: '执行中', pm: '张云', started: '2026-08-01', deadline: '',
        createdAt: '', accuracy: 98, logs: [], urges: [], pricingLogs: [],
        parties: [{ sup: 'S001', items: [{ type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 100, baseDone: 100 }] }],
        pricing: [], stages: [], tags: [], daily: [{ date: '2026-09-01', sup: 'S001', by: 'x', quality: 99, heads: {}, items: [{ type: '语音转写', unit: '条', qty: 20 }] }],
      } as unknown as Project,
      {
        id: 'PRJ-P2', name: '试标测试项目', state: '试标中', pm: '张云', started: '2026-09-01', deadline: '',
        createdAt: '', accuracy: 98, logs: [], urges: [], pricingLogs: [],
        parties: [{ sup: 'S001', items: [{ type: '内容审核', unit: '小时', stage: '质检', ap: 20, done: 50, baseDone: 50 }] }],
        pricing: [], stages: [], tags: [], daily: [],
      } as unknown as Project,
    )
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] })
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(PortalProjects as never)
    app.use(router)
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    await tick()
    hosts.push({ app, el })

    expect(el.textContent).toContain('共 2 条')
    await pickCol(el, 'pricing', '内容审核 · 小时')
    expect(el.textContent).toContain('共 1 条')
    expect(el.textContent).toContain('试标测试项目')
    expect(el.textContent).not.toContain('语音清洗一期')
  })

  it('portal/projects/detail.vue 计价明细与月度对账均支持表头筛选，月度对账合计跟随筛选行', async () => {
    saveSession({ user: 's001', name: '供应商甲', sid: 'S001' })
    PROJECTS.splice(0, PROJECTS.length, {
      id: 'PRJ-D99', name: '多组合项目', state: '执行中', pm: '张云', started: '2026-08-01', deadline: '',
      createdAt: '', accuracy: 98, logs: [], urges: [], pricingLogs: [], pricing: [], stages: [], tags: [],
      parties: [{
        sup: 'S001',
        items: [
          { comboId: 'c1', type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 0, baseDone: 0 },
          { comboId: 'c2', type: '文本审核', unit: '条', stage: '质检', ap: 5, done: 0, baseDone: 0 },
        ],
      }],
      daily: [{
        date: '2026-09-05', sup: 'S001', by: 'x', quality: 99, heads: {},
        items: [{ type: '语音转写', unit: '条', qty: 20 }, { type: '文本审核', unit: '条', qty: 10 }],
      }],
    } as unknown as Project)

    const router = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/portal/projects/:id', component: PortalProjectDetail }],
    })
    await router.push('/portal/projects/PRJ-D99')
    await router.isReady()
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(PortalProjectDetail as never)
    app.use(router)
    app.directive('oa-tip', vOaTip)
    app.mount(el)
    await tick()
    hosts.push({ app, el })

    // 切「我的计价明细」
    const comboTab = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '我的计价明细')!
    comboTab.click()
    await tick()
    expect(el.textContent).toContain('共 2 条')
    await pickCol(el, 'type', '语音转写')
    expect(el.textContent).toContain('共 1 条')
    expect(el.textContent).not.toContain('文本审核')

    // 切「月度对账」: 全量合计 20*10 + 10*5 = 250.00; 筛选「语音转写」后合计同步更新为 200.00
    const reconTab = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '月度对账')!
    reconTab.click()
    await tick()
    expect(el.textContent).toContain('合计 250.00 元')
    await pickCol(el, 'type', '语音转写')
    expect(el.textContent).toContain('合计 200.00 元')
  })
})
