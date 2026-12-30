// @vitest-environment jsdom
// Z2f 档案杂项族收编钉: 四件自绘壳换通用 Drawer.vue — 走通用壳(遮罩/面板特征) + 副标题在场 + 原宽度
// (2026-11-02 提示文案精简: CustomerDrawer 说明句副标题已删, ProjDailyTab 副标题只留数据句, 不再钉说明句)
// 缺省(未设 VITE_API_DOMAINS)=全实 API → 真轨初始空; 显式降 mock 轨让种子档可见 (z2c/d/e 同款)
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import CustomerDrawer from '@/components/CustomerDrawer.vue'
import ApPayDetailDrawer from '@/components/ApPayDetailDrawer.vue'
import ProjDailyTab from '@/components/ProjDailyTab.vue'
import SupplierResendModal from '@/components/SupplierResendModal.vue'
import { CUSTOMERS, type Customer } from '@/data/customers'
import { PROJECTS } from '@/data/projects'
import { SUPPLIERS } from '@/data/suppliers'
import { payTodoRows } from '@/data/settles'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'

async function mount(comp: unknown, props: Record<string, unknown>, opts: { pinia?: boolean, router?: boolean } = {}): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(comp as never, props)
  if (opts.pinia) app.use(createPinia())
  if (opts.router) app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] }))
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { app, el }
}

function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

describe('Z2f · 四件档案杂项抽屉走通用 Drawer 壳', () => {
  it('CustomerDrawer: 通用壳(遮罩) + 宽 880 + 标题/按钮在场', async () => {
    const m = await mount(CustomerDrawer, { open: true, customer: CUSTOMERS[0]! }, { pinia: true }) // T2 起 DictQuickAdd 挂 auth 权限闸, 挂载链需 pinia (ApPayDetailDrawer 同款)
    expect(m.el.innerHTML).toContain('bg-ink/35') // 自绘遮罩已删, 只剩通用壳有
    expect(m.el.innerHTML).toContain('width: 880px')
    expect(m.el.textContent).toContain('编辑客户')
    expect(m.el.textContent).toContain('取消')
    expect(m.el.textContent).toContain('保存')
    teardown(m)
  })

  it('ApPayDetailDrawer: 通用壳(遮罩) + 宽 880 + 内容区单层 max-h-full 内滚保真 + 副标题(收款方/金额/状态)在场', async () => {
    const row = payTodoRows()[0]!
    const m = await mount(ApPayDetailDrawer, { row }, { pinia: true, router: true }) // footer RouterLink 需 router; 刀5-F3 起标记钮点闸 auth.hasAnyPoint 需 pinia
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: 880px')
    expect(m.el.innerHTML).toContain('max-h-full space-y-4 overflow-y-auto') // 原 flex-1 滚动区保真, header·footer 定住
    expect(m.el.textContent).toContain(`${row.kind} ${row.id}`)
    expect(m.el.textContent).toContain(`${row.payee} · `) // 副标题 = 收款方 · 金额 · 状态
    expect(m.el.textContent).toContain('关闭')
    teardown(m)
  })

  it('SupplierResendModal: 通用壳(遮罩) + 宽 560 + 副标题(一次性链接句)在场', async () => {
    const sup = SUPPLIERS.find((s) => s.status === '待供应商完善') ?? SUPPLIERS[0]!
    const m = await mount(SupplierResendModal, { sup })
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: 560px')
    expect(m.el.textContent).toContain('重发门户口令')
    expect(m.el.textContent).toContain('生成新的一次性登录链接，上一条立即失效')
    expect(m.el.textContent).toContain('生成新链接')
    teardown(m)
  })

  it('ProjDailyTab 壳: 通用壳(遮罩) + 宽 880 + 副标题(项目名数据句)在场, 页签本体不动', async () => {
    const project = PROJECTS.find((p) => p.parties.length)!
    // 种子项目 daily 全空(日报运行时填), 测试档直接塞一条当日记录让明细抽屉可开
    project.daily = [{ date: '2026-10-10', sup: project.parties[0]!.sup, by: '测试', quality: 98, items: [{ type: project.parties[0]!.items[0]!.type, unit: project.parties[0]!.items[0]!.unit, qty: 120 }], heads: { 验收: 6 } }]
    const m = await mount(ProjDailyTab, { project }, { pinia: true }) // auth.hasPoint 需 pinia (P2 按钮闸)
    await nextTick()
    const dateBtn = m.el.querySelector('tbody button') as HTMLButtonElement
    expect(dateBtn).toBeTruthy()
    dateBtn.click()
    await nextTick()
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: 880px')
    expect(m.el.querySelector('[role="dialog"]')?.getAttribute('aria-modal')).toBe('true')
    expect(m.el.innerHTML).toContain('mt-1 text-[12.5px] text-ink-3')
    expect(m.el.textContent).toContain(`日报明细 · ${dateBtn.textContent!.trim()}`)
    expect(m.el.textContent).toContain(`${project.name}`)
    expect(m.el.textContent).toContain('关闭')
    teardown(m)
  })
})

/** 深拷贝快照还原 (mock 轨直接 mutate 共享数组, 别把脏数据留给别处) */
function restore(before: Customer[]): void {
  CUSTOMERS.splice(0, CUSTOMERS.length, ...before)
}

// 商务负责人恒必填 (2026-10-28 口径收紧, 后端 CUS-0011 同闸双侧): 红星与拦截挂创建/编辑两态,
// 缺商务负责人=业务错误, 商务离职交接=「换成接手人」而非清空 (原 Q13=B 编辑可清空定案作废)。
describe('CustomerDrawer 商务负责人必填', () => {
  /** 按 placeholder 定位表单输入框并模拟打字 (v-model 听 input 事件) */
  async function type(m: { el: HTMLDivElement }, placeholder: string, value: string): Promise<void> {
    const inp = m.el.querySelector(`input[placeholder="${placeholder}"]`) as HTMLInputElement
    inp.value = value
    inp.dispatchEvent(new Event('input'))
    await nextTick()
  }

  function saveButton(m: { el: HTMLDivElement }): HTMLButtonElement {
    return Array.from(m.el.querySelectorAll('button')).find((b) => b.textContent?.includes('保存'))!
  }

  function redReqs(m: { el: HTMLDivElement }): number {
    return Array.from(m.el.querySelectorAll('p')).filter((p) => p.textContent?.trim() === '必填').length
  }

  it('新增态: 红星在场; 名称代号齐但名单空 → 保存被拦 (数据层零调用, 红字挂 MultiSelect 下)', async () => {
    const before = JSON.parse(JSON.stringify(CUSTOMERS)) as Customer[]
    const m = await mount(CustomerDrawer, { open: true, customer: null })
    expect(m.el.textContent).toContain('商务负责人 *')
    await type(m, '工商全称，系统内唯一', 'B1 单测客户')
    await type(m, '如 K1、星辰', 'B1-UT')
    saveButton(m).click()
    await nextTick()
    expect(redReqs(m)).toBe(1) // 唯一红字在商务负责人下, 名称/代号两处不再报
    expect(CUSTOMERS).toHaveLength(before.length) // 没落到数据层
    teardown(m)
    restore(before)
  })

  it('编辑态: 红星同在场; 名单空保存同被拦 (编辑也不许清空, 交接=换人)', async () => {
    const before = JSON.parse(JSON.stringify(CUSTOMERS)) as Customer[]
    let saved = false
    const target = { ...CUSTOMERS[0]!, bizOwners: [] }
    const m = await mount(CustomerDrawer, { open: true, customer: target, onSaved: () => { saved = true } })
    expect(m.el.textContent).toContain('商务负责人 *')
    await type(m, '工商全称，系统内唯一', target.name)
    await type(m, '如 K1、星辰', target.code)
    saveButton(m).click()
    await nextTick()
    await Promise.resolve()
    expect(redReqs(m)).toBe(1)
    expect(saved).toBe(false)
    teardown(m)
    restore(before)
  })
})
