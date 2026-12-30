// @vitest-environment jsdom
// 门户申请详情共享组件 portal 形态 (计划档 B1/B2 · U1/U2 · A1–A4):
// 副标题/kv/单节点判据走 settlePortal、隐商务负责人、回退横幅供应商词面、不拉审批候选; 主站缺省形态原样。
import { afterEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import SettleApplyBlock from '@/components/SettleApplyBlock.vue'
import { applyPortalBillLine, PORTAL_APPLY_STATES } from '@/biz/settlePortal'
import { SETTLE_BILLS } from '@/data/settles'
import type { SettleApply, SettleStep } from '@/data/settles'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

const ADMIN = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] as string[] }

function mkApply(over: Partial<SettleApply> = {}): SettleApply {
  return {
    id: 'SA-2612-9901', at: '2026-12-22 10:00', pm: '发起人甲', sup: 'S001',
    supplierName: '成都云标数据服务有限公司', proj: 'PRJ-D101', month: '2026-12', payMonth: '2027-01',
    payer: '镇江嘉创', way: '月末全付', state: '待供应商确认', ver: 1, note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.9, amount: 90, coef: 100, bonus: 0, note: '' }],
    ...over,
  } as SettleApply
}

const step = (node: string, ok: boolean, who: string, acct: string, at: string, note = ''): SettleStep =>
  ({ node, ok, who, acct, role: '供应商', at, note })

async function stack(props: Record<string, unknown>): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(SettleDetailModal as never, props)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { app, el }
}

async function mountPortal(apply: SettleApply, extra: Record<string, unknown> = {}): Promise<{ app: App, el: HTMLDivElement }> {
  return stack({ apply, portal: true, ...extra })
}

async function mountMain(apply: SettleApply): Promise<{ app: App, el: HTMLDivElement }> {
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().adopt(ADMIN as never)
  const app = createApp(SettleDetailModal as never, { apply })
  app.use(pinia)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { app, el }
}

function kvOf(host: HTMLElement): Record<string, string> {
  const out: Record<string, string> = {}
  for (const item of host.querySelectorAll<HTMLElement>('.kv-item')) {
    const k = (item.querySelector('.kv-k')?.textContent ?? '').trim()
    const v = (item.querySelector('.kv-v')?.textContent ?? '').trim()
    out[k] = v
  }
  return out
}
function flowItems(el: HTMLElement): HTMLElement[] {
  return [...el.querySelectorAll<HTMLElement>('.afl-item')]
}
const btnTexts = (el: HTMLElement): string[] => [...el.querySelectorAll('button')]
  .filter((b) => !['pager-nav', 'pager-num', 'pager-size'].some((c) => b.classList.contains(c)))
  .map((b) => (b.textContent ?? '').trim())
  .filter(Boolean)

const okFetch = async (): Promise<{ ok: boolean, status: number, json: () => Promise<unknown> }> =>
  ({ ok: true, status: 200, json: async () => ({ code: 'OK', message: 'ok', data: { rows: [], hiddenColumns: {} } }) })

afterEach(() => {
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

describe('A1 门户投影行: 头部唯一状态 + 单节点四态 + 无内部词 + 不拉候选', () => {
  const cases: Array<[string, string, string]> = [
    ['未开始', 'border-line-2', '未开始'],
    ['待确认', 'bg-accent', '待确认'],
    ['已确认', 'bg-up-soft', '已确认'],
    ['已结算', 'bg-up-soft', '已确认'],
    ['已回退', 'bg-down-soft', '已回退'],
  ]
  it('投影词五态逐项一致', async () => {
    for (const [state, cls, act] of cases) {
      const apply = mkApply({ state, supplierConfirmed: state === '待确认' ? false : state === '已确认' })
      const m = await mountPortal(apply)
      expect(m.el.textContent, state).toContain(state)
      expect(m.el.textContent, state).not.toContain('商务负责人')
      expect(m.el.textContent, state).not.toContain('打印汇总')
      expect(m.el.textContent, state).toContain(act)
      expect(m.el.innerHTML, state).toContain(cls)
      if (state === '已结算') {
        expect(m.el.textContent, state).toContain(applyPortalBillLine({ id: apply.id }, SETTLE_BILLS))
        expect(m.el.textContent, state).toContain('待你发起结算单')
      }
      if (state === '已回退') {
        expect(m.el.textContent, state).toContain('已退回我方发起人。意见：—')
      } else {
        expect(m.el.textContent, state).not.toContain('已退回我方发起人')
      }
      m.app.unmount(); m.el.remove()
    }
  })

  it('mock 内部态行经 settlePortal 映射后同词面', async () => {
    const cases: Array<[Partial<SettleApply>, string, string]> = [
      [{ state: '待商务审批' }, '未开始', 'border-line-2'],
      [{ state: '待供应商确认', supplierConfirmed: false }, '待确认', 'bg-accent'],
      [{ state: '待供应商确认', supplierConfirmed: true }, '已确认', 'bg-up-soft'],
      [{ state: '待总经办审批' }, '已确认', 'bg-up-soft'],
      [{ state: '已结算' }, '已结算', 'bg-up-soft'],
      [{ state: '已回退', note: '数量不符' }, '已回退', 'bg-down-soft'],
    ]
    for (const [over, want, cls] of cases) {
      const apply = mkApply(over)
      const m = await mountPortal(apply)
      expect(m.el.textContent, String(over.state)).toContain(want)
      expect(m.el.innerHTML, String(over.state)).toContain(cls)
      if (want === '已回退') expect(m.el.textContent).toContain('已退回我方发起人。意见：数量不符')
      if (want === '已结算') expect(m.el.textContent).toContain('待你发起结算单')
      m.app.unmount(); m.el.remove()
    }
  })

  it('不请求 approval 候选', async () => {
    const calls: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (url: string) => { calls.push(String(url)); return okFetch() }))
    const m = await mountPortal(mkApply({ state: '待确认' }))
    expect(calls.filter((u) => u.includes('/approval/candidates'))).toEqual([])
    expect(calls).toEqual([])
    m.app.unmount(); m.el.remove()
  })
})

describe('A2 主站回归: 宽居中弹窗五节点横向审批条 + 展开完整轨迹 + 拉取审批候选', () => {
  it('SettleDetailModal 缺省: 五节点横向条 + 展开完整轨迹出 ApprovalFlow', async () => {
    const calls: string[] = []
    vi.stubGlobal('fetch', vi.fn(async (url: string) => { calls.push(String(url)); return okFetch() }))
    const apply = mkApply({ state: '待商务审批', pm: '沈枭雄' })
    const m = await mountMain(apply)
    await flushPromises()
    expect(calls.some((u) => u.includes('/approval/candidates'))).toBe(true)
    expect(m.el.textContent).toContain('1. PM 提交')
    expect(m.el.textContent).toContain('2. 商务审批')
    expect(m.el.textContent).toContain('3. 供应商确认')
    expect(m.el.textContent).toContain('4. 总经办审批')
    expect(m.el.textContent).toContain('5. 财务审批')
    expect(flowItems(m.el)).toHaveLength(0)
    const toggle = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.includes('展开完整轨迹'))
    expect(toggle).toBeTruthy()
    toggle!.click()
    await nextTick()
    expect(flowItems(m.el).map((x) => x.querySelector('.afl-name')?.textContent?.trim())).toEqual([
      'PM 提交', '商务审批', '供应商确认', '总经办审批', '财务审批',
    ])
    m.app.unmount(); m.el.remove()
  })

  it('SettleApplyBlock 缺省: 块内五节点时间轴 + 当前节点/商务负责人原样', async () => {
    const apply = mkApply({ state: '待商务审批', pm: '沈枭雄' })
    const app = createApp(SettleApplyBlock as never, { apply })
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await flushPromises()
    await nextTick()
    const items = flowItems(el)
    expect(items).toHaveLength(5)
    expect(items.map((x) => x.querySelector('.afl-name')?.textContent?.trim())).toEqual([
      'PM 提交', '商务审批', '供应商确认', '总经办审批', '财务审批',
    ])
    const kvs = kvOf(el)
    expect(kvs['当前节点']).toBe('待商务审批（后续：供应商确认 → 总经办审批 → 财务审批）')
    expect(kvs['商务负责人']).toBeDefined()
    expect(el.textContent).toContain('审批节点')
    app.unmount(); el.remove()
  })
})

describe('A3 禁内部链: portal DOM 无内部时间轴/内部词/内部人名账号/商务负责人', () => {
  const INTERNAL = [
    '草稿', '待商务审批', '待总经办审批', '待财务审批', '待供应商确认', '待财务确认',
    'PM 提交', '商务审批', '总经办审批', '财务审批', '财务确认', '财务驳回', '成本计入', '生产成本', '外协采购',
  ]
  it('内部种子行勾出内部步骤与审批人时, 门户 DOM 只显供应商词面', async () => {
    const apply = mkApply({
      state: '待商务审批',
      pm: '发起人甲',
      steps: [
        step('PM 提交', true, '沈枭雄', 'shen', '2026-12-22 09:00', '已提交'),
        step('商务审批', false, '白慧娟', 'bai', '2026-12-22 09:30', '待商务审批'),
        step('财务审批', true, '周敏', 'zhoumin', '2026-12-22 09:40', '财务确认；成本计入「生产成本 / 外协采购」'),
      ],
    })
    const m = await mountPortal(apply)
    const text = m.el.textContent ?? ''
    expect(flowItems(m.el)).toHaveLength(0)
    for (const bad of INTERNAL) expect(text, bad).not.toContain(bad)
    for (const person of ['沈枭雄', 'shen', '白慧娟', 'bai', '周敏', 'zhoumin']) {
      expect(text, person).not.toContain(person)
    }
    expect(text).not.toContain('商务负责人')
    expect(text).not.toContain('后续')
    expect(text).not.toContain('展开完整轨迹')
    expect(text).toContain('未开始')
    expect(text).toContain('供应商确认')
    m.app.unmount(); m.el.remove()
  })
})

describe('A4 多家批已确认: 本家已确认行显已确认且不出确认钮', () => {
  it('待供应商确认 + supplierConfirmed=true (mock 行): 显已确认, 不出确认/驳回钮', async () => {
    const apply = mkApply({
      batch: 'BT-202612-001', state: '待供应商确认', supplierConfirmed: true,
      steps: [step('商务审批', true, '白慧娟', 'bai', '2026-12-22 09:30'), step('供应商确认', true, '张云', 'yunbiao', '2026-12-22 10:00')],
    })
    const m = await mountPortal(apply, { canPass: true, canReject: true })
    expect(m.el.textContent).toContain('已确认')
    const btns = btnTexts(m.el)
    expect(btns).not.toContain('确认无误')
    expect(btns).not.toContain('驳回')
    expect(btns).toEqual(['关闭'])
    m.app.unmount(); m.el.remove()
  })

  it('投影已确认行同样不出确认/驳回钮; 本家未确认行仍出确认/驳回钮', async () => {
    const confirmed = await mountPortal(mkApply({ batch: 'BT-202612-001', state: '已确认' }), { canPass: true, canReject: true })
    expect(btnTexts(confirmed.el)).toEqual(['关闭'])
    confirmed.app.unmount(); confirmed.el.remove()

    const pending = await mountPortal(mkApply({ batch: 'BT-202612-001', state: '待确认', supplierConfirmed: false }), { canPass: true, canReject: true })
    expect(btnTexts(pending.el)).toContain('确认无误')
    expect(btnTexts(pending.el)).toContain('驳回')
    pending.app.unmount(); pending.el.remove()
  })
})

// 保障测试夹具词表与 settlePortal 导出定义同源 (新增态漏进映射会在此炸)
it('PORTAL_APPLY_STATES 五态齐全', () => {
  expect([...PORTAL_APPLY_STATES]).toEqual(['未开始', '待确认', '已确认', '已结算', '已回退'])
})
