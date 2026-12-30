// @vitest-environment jsdom
// Ticket 07 表头合并排序筛选与交叉分面联动行为测试:
// ① 基地支出面板 (BaseExpensePanel): 表头筛选后，需付款审批合计 / 累计净实付 / 仅备案金额合计同步重算（且剔除已作废）；
// ② 经营台账面板 (BaseOperatingLedgerPanel): 顶栏范围与「仅看存在差额」开关与表头交叉联动，分列汇总卡跟随过滤结果重算；
// ③ 固定资产 (views/assets/index.vue): 多值持有人拆分入候选（「张三、李四」→ 拆出「张三」「李四」），空持有人归「在库」，#foot 合计跟随筛选；
// ④ 字典管理 (SysDictTab): 枚举值数列统一标准单列三态排序（从小到大 → 从大到小 → 恢复默认序）；
// ⑤ 统计明细 (AnnualDetailPanel) 与 我的资产 (MyAssetPanel): 表头筛选与合计联动、全局搜索联动。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: {} }),
}))
vi.mock('vue-router', () => ({
  useRoute: () => ({ params: {}, query: {}, name: 'test', fullPath: '/test' }),
  useRouter: () => ({ push: vi.fn(), replace: vi.fn() }),
}))

import { createApp, nextTick, type App } from 'vue'
import { createPinia } from 'pinia'
import BaseExpensePanel from '@/components/BaseExpensePanel.vue'
import BaseOperatingLedgerPanel from '@/components/BaseOperatingLedgerPanel.vue'
import SysDictTab from '@/components/SysDictTab.vue'
import MyAssetPanel from '@/components/MyAssetPanel.vue'
import AnnualDetailPanel from '@/views/statannual/AnnualDetailPanel.vue'
import AssetsView from '@/views/assets/index.vue'
import { vOaTip } from '@/components/oaTip'
import { OPERATING_EXPENSES } from '@/data/baseOperatingExpense'
import { LEDGER_RECORDS } from '@/data/baseOperatingLedger'
import { ASSET_ITEMS, ASSET_LOGS, SELF_ASSETS } from '@/data/assets'
import { injectSystemBaseline } from './fixtures/system-baseline'
import { flushPromises } from './helpers/flushPromises'

interface Host { el: HTMLDivElement; app: App }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountComp(comp: unknown, props: Record<string, unknown> = {}): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(comp as never, props)
  app.use(createPinia())
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  const host = { el, app }
  hosts.push(host)
  return host
}

function triggerOf(el: HTMLElement, colKey: string): HTMLElement {
  const trg = el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  if (!trg) throw new Error(`找不到列头触发器「${colKey}」`)
  return trg
}

function popover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return pop
}

async function checkOptionAndConfirm(el: HTMLElement, colKey: string, optionText: string): Promise<void> {
  triggerOf(el, colKey).click()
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

async function clickSortBtn(el: HTMLElement, colKey: string, btnLabel: string): Promise<void> {
  triggerOf(el, colKey).click()
  await tick()
  const pop = popover()
  const btn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes(btnLabel))
  if (!btn) throw new Error(`浮层中找不到排序按钮「${btnLabel}」`)
  btn.click()
  await tick()
}

const PRISTINE_ASSETS = JSON.parse(JSON.stringify(ASSET_ITEMS)) as typeof ASSET_ITEMS
const PRISTINE_ASSET_LOGS = JSON.parse(JSON.stringify(ASSET_LOGS)) as typeof ASSET_LOGS
let restoreBaseline = (): void => undefined

beforeEach(() => {
  restoreBaseline = injectSystemBaseline()
  OPERATING_EXPENSES.splice(0)
  LEDGER_RECORDS.splice(0)
  SELF_ASSETS.splice(0)
  ASSET_ITEMS.splice(0, ASSET_ITEMS.length, ...JSON.parse(JSON.stringify(PRISTINE_ASSETS)))
  ASSET_LOGS.splice(0, ASSET_LOGS.length, ...JSON.parse(JSON.stringify(PRISTINE_ASSET_LOGS)))
  localStorage.setItem('oa-copy.session', JSON.stringify({ user: 'admin', name: '管理员', role: '管理员' }))
})

afterEach(() => {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  document.body.innerHTML = ''
  localStorage.removeItem('oa-copy.session')
  restoreBaseline()
})

describe('Ticket 07 · 基地支出与经营台账表头筛选及汇总联动', () => {
  it('BaseExpensePanel: 表头筛选后，需付款/实付/备案合计跟随过滤结果重算，清空恢复全量合计', async () => {
    const host = mountComp(BaseExpensePanel, { baseId: '10', baseName: '常州基地' })
    await tick()

    OPERATING_EXPENSES.push(
      {
        id: 'e1', code: 'BEX-01', baseId: '10', baseName: '常州基地', categoryId: 'c1', categoryName: '房租',
        needPayment: true, modeText: '需付款', amount: '1000.00', occurredOn: '2026-11-01', attributionMonth: '2026-11',
        reason: '房租', attachments: [], approvalFormId: '1', payerEntity: '甲', payeeName: '物业',
        payeeBank: '', payeeAccount: '', expectedPayDate: '', applicantName: '张三', approvedAt: '',
        operatorName: '', recordedAt: '', voided: false, voidReason: '', voidedByName: '', voidedAt: '',
        followUpStopped: false, followUpNote: '', followUpAt: '', netPaid: '800.00', diffAmount: '-200.00',
        paymentCount: 1, paymentStatus: '少付', inTodo: true,
      },
      {
        id: 'e2', code: 'BEX-02', baseId: '10', baseName: '常州基地', categoryId: 'c2', categoryName: '水电费',
        needPayment: false, modeText: '仅备案', amount: '300.00', occurredOn: '2026-11-02', attributionMonth: '2026-11',
        reason: '水费', attachments: [], approvalFormId: '', payerEntity: '', payeeName: '',
        payeeBank: '', payeeAccount: '', expectedPayDate: '', applicantName: '', approvedAt: '',
        operatorName: '李四', recordedAt: '', voided: false, voidReason: '', voidedByName: '', voidedAt: '',
        followUpStopped: false, followUpNote: '', followUpAt: '', netPaid: '0.00', diffAmount: '0.00',
        paymentCount: 0, paymentStatus: '', inTodo: false,
      },
      {
        id: 'e3', code: 'BEX-03', baseId: '10', baseName: '常州基地', categoryId: 'c2', categoryName: '水电费',
        needPayment: false, modeText: '仅备案', amount: '999.00', occurredOn: '2026-11-03', attributionMonth: '2026-11',
        reason: '作废单', attachments: [], approvalFormId: '', payerEntity: '', payeeName: '',
        payeeBank: '', payeeAccount: '', expectedPayDate: '', applicantName: '', approvedAt: '',
        operatorName: '李四', recordedAt: '', voided: true, voidReason: '作废', voidedByName: '', voidedAt: '',
        followUpStopped: false, followUpNote: '', followUpAt: '', netPaid: '0.00', diffAmount: '0.00',
        paymentCount: 0, paymentStatus: '', inTodo: false,
      },
    )
    await tick()

    expect(host.el.textContent).toContain('1,000.00 元')
    expect(host.el.textContent).toContain('800.00 元')
    expect(host.el.textContent).toContain('300.00 元')

    await checkOptionAndConfirm(host.el, 'categoryName', '房租')
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.textContent).toContain('1,000.00 元')
    expect(host.el.textContent).toContain('0.00 元')

    const clearAll = [...host.el.querySelectorAll('button')].find((b) => b.textContent?.includes('清空全部'))
    expect(clearAll).toBeTruthy()
    clearAll!.click()
    await tick()
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(3)
    expect(host.el.textContent).toContain('300.00 元')
  })

  it('BaseOperatingLedgerPanel: 「仅看存在差额」开关与表头交叉筛选，同步更新台账汇总卡', async () => {
    const host = mountComp(BaseOperatingLedgerPanel, { baseId: '10' })
    await tick()

    LEDGER_RECORDS.push(
      {
        recordKey: 'IS-1', recordType: 'INTERNAL_SETTLE', recordTypeText: '内部结算', sourceId: '1',
        baseId: '10', baseName: '常州基地', attributionMonth: '2026-11', categoryId: '', categoryName: '',
        code: 'P-1', title: '语音项目', amount: '5000.00', netPaid: '', diffAmount: '',
        status: 'SETTLED', statusText: '已结算', headcount: null, grossTotal: '', taxTotal: '',
        sealVersion: null, payDate: '', projectCode: 'P-1', needPayment: null, voided: false,
        followUpStopped: null, operatorName: '', occurredAt: '', remark: '',
      },
      {
        recordKey: 'EXP-1', recordType: 'EXPENSE_PAYABLE', recordTypeText: '需付款支出', sourceId: '2',
        baseId: '10', baseName: '常州基地', attributionMonth: '2026-11', categoryId: '1', categoryName: '社保',
        code: 'BEX-1', title: '11月社保', amount: '2000.00', netPaid: '1500.00', diffAmount: '-500.00',
        status: '少付', statusText: '少付', headcount: null, grossTotal: '', taxTotal: '',
        sealVersion: null, payDate: '', projectCode: '', needPayment: true, voided: false,
        followUpStopped: false, operatorName: '张三', occurredAt: '', remark: '',
      },
    )
    await tick()

    expect(host.el.textContent).toContain('5,000.00 元')
    expect(host.el.textContent).toContain('2,000.00 元')

    const diffBtn = [...host.el.querySelectorAll('button')].find((b) => b.textContent?.includes('仅看存在差额'))
    expect(diffBtn).toBeTruthy()
    diffBtn!.click()
    await tick()

    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.textContent).toContain('BEX-1')
    expect(host.el.textContent).not.toContain('P-1')
  })
})

describe('Ticket 07 · 固定资产多值持有人拆选与合计联动', () => {
  it('多值持有人「张三、李四」拆为单值候选，选中「张三」仅留命中行且 #foot 合计同步收窄', async () => {
    ASSET_ITEMS.splice(0, ASSET_ITEMS.length,
      {
        id: 'AS-MULTI', name: '共享测试机', cat: '电脑', org: '总公司', sn: '', model: '',
        buyOn: '2026-01-01', price: 3000, place: '', dept: '测试部', project: '', projectName: '',
        note: '', at: '2026-05-02', lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', by: '',
      },
      {
        id: 'AS-IDLE', name: '闲置显示器', cat: '显示器', org: '总公司', sn: '', model: '',
        buyOn: '2026-01-01', price: 1000, place: '', dept: '行政部', project: '', projectName: '',
        note: '', at: '2026-05-01', lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', by: '',
      },
    )
    ASSET_LOGS.splice(0, ASSET_LOGS.length,
      { id: 'L1', assetId: 'AS-MULTI', kind: '领用', at: '2026-05-02', who: '张三、李四', by: '管理员', note: '' },
    )

    const host = mountComp(AssetsView)
    await tick()

    expect(host.el.textContent).toContain('合计 2 件')
    expect(host.el.textContent).toContain('4,000')

    triggerOf(host.el, 'holder').click()
    await tick()
    const pop = popover()
    const labels = [...pop.querySelectorAll('label')].map((l) => l.textContent ?? '')
    expect(labels.some((t) => t.includes('张三') && t.includes('(1)'))).toBe(true)
    expect(labels.some((t) => t.includes('李四') && t.includes('(1)'))).toBe(true)
    expect(labels.some((t) => t.includes('在库') && t.includes('(1)'))).toBe(true)

    const zhangChk = [...pop.querySelectorAll('label')].find((l) => l.textContent?.includes('张三'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    zhangChk!.click()
    await tick()
    const okBtn = [...pop.querySelectorAll('button')].find((b) => b.textContent?.trim() === '确定')!
    okBtn.click()
    await tick()

    const rows = host.el.querySelectorAll('tbody tr')
    expect(rows).toHaveLength(1)
    expect(host.el.textContent).toContain('AS-MULTI')
    expect(host.el.textContent).toContain('合计 1 件')
    expect(host.el.textContent).toContain('3,000')
  })
})

describe('Ticket 07 · 系统管理标准单列三态排序', () => {
  it('SysDictTab 枚举值数列支持 从小到大 → 从大到小 → 恢复默认序', async () => {
    const host = mountComp(SysDictTab)
    await tick()

    const firstRowName = (): string =>
      host.el.querySelector('tbody tr td')?.textContent?.trim() ?? ''

    const initialFirst = firstRowName()
    await clickSortBtn(host.el, 'values', '从小到大')
    const ascFirst = firstRowName()
    await clickSortBtn(host.el, 'values', '从大到小')
    const descFirst = firstRowName()
    expect(ascFirst).not.toBe(descFirst)

    // 再次点击当前已激活的「从大到小」恢复默认序
    await clickSortBtn(host.el, 'values', '从大到小')
    expect(firstRowName()).toBe(initialFirst)
  })
})

describe('Ticket 07 · 统计明细与员工中心全量面板表头筛选', () => {
  it('AnnualDetailPanel: 表头按月勾选筛选后，#foot 年度合计仅汇总命中月份', async () => {
    const rows = [
      { month: '2026-01', hireCount: 5, leaveCount: 1, inWindow: true },
      { month: '2026-02', hireCount: 3, leaveCount: 2, inWindow: true },
    ]
    const host = mountComp(AnnualDetailPanel, { year: 2026, rows, totals: { hire: 8, leave: 3 } })
    await tick()

    expect(host.el.querySelector('tfoot')?.textContent).toContain('8')
    expect(host.el.querySelector('tfoot')?.textContent).toContain('3')

    triggerOf(host.el, 'month').click()
    await tick()
    const pop = popover()
    const monthTab = [...pop.querySelectorAll('button')].find((b) => b.textContent?.includes('按月勾选'))
    expect(monthTab).toBeTruthy()
    monthTab!.click()
    await tick()

    const chk = [...pop.querySelectorAll('label')].find((l) => l.textContent?.includes('2026-01'))
      ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
    expect(chk).toBeTruthy()
    chk!.click()
    await tick()
    const okBtn = [...pop.querySelectorAll('button')].find((b) => b.textContent?.trim() === '确定')!
    okBtn.click()
    await tick()

    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.querySelector('tfoot')?.textContent).toContain('5')
    expect(host.el.querySelector('tfoot')?.textContent).toContain('+4')
  })

  it('MyAssetPanel: 全局搜索与状态表头筛选联动过滤自有资产', async () => {
    SELF_ASSETS.push(
      {
        id: 'MA-1', name: '笔记本', cat: '电脑', org: '总公司', sn: '', model: '',
        buyOn: '', price: 5000, place: '', dept: '', project: 'P1', projectName: '项目甲',
        note: '', at: '2026-05-01', lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', by: '',
      },
      {
        id: 'MA-2', name: '台式机', cat: '电脑', org: '总公司', sn: '', model: '',
        buyOn: '', price: 4000, place: '', dept: '', project: 'P2', projectName: '项目乙',
        note: '', at: '2026-05-02', lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', by: '',
      },
    )
    const host = mountComp(MyAssetPanel)
    await tick()
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(2)

    await checkOptionAndConfirm(host.el, 'project', '项目甲')
    expect(host.el.querySelectorAll('tbody tr')).toHaveLength(1)
    expect(host.el.textContent).toContain('MA-1')
    expect(host.el.textContent).not.toContain('MA-2')

    const searchInp = host.el.querySelector<HTMLInputElement>('input[type="search"]')!
    searchInp.value = '不存在的资产'
    searchInp.dispatchEvent(new Event('input', { bubbles: true }))
    searchInp.dispatchEvent(new Event('blur'))
    await tick()
    expect(host.el.textContent).not.toContain('MA-1')
    expect(host.el.textContent).toContain('你名下暂无在册资产')
  })
})
