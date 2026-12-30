// @vitest-environment jsdom
// 主站批次时间轴「供应商确认」节点: 已回退且有供应商驳回时展示驳回人 (账号匹配供应商),
// 无供应商驳回 / 非已回退不显示。
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, nextTick } from 'vue'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import { batchApplyFlow } from '@/biz/settleBatch'
import type { SettleApply, SettleStep } from '@/data/settles'

const A = '成都云标数据服务有限公司'
const B = '西安数联标注科技有限公司'

function mk(id: string, over: Partial<SettleApply> = {}): SettleApply {
  return {
    id, at: '2026-12-08 10:00', pm: '沈枭雄', sup: 'S001', supplierName: A,
    proj: 'PRJ-D101', month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付',
    state: '已回退', ver: 2, note: '数量不符', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.9, amount: 90, coef: 100, bonus: 0, note: '' }],
    ...over,
  } as SettleApply
}
function st(node: string, ok: boolean, who: string, acct: string, at: string, note = ''): SettleStep {
  return { node, ok, who, acct, at, role: '供应商', note }
}
function batchWith(over: Partial<SettleApply> = {}): SettleApply[] {
  return [
    mk('SA-2612-101', { batch: 'BT-202612-001', sup: 'S001', supplierName: A, ...over }),
    mk('SA-2612-102', { batch: 'BT-202612-001', sup: 'S002', supplierName: B, ...over }),
  ]
}
async function mountFlow(flow: ReturnType<typeof batchApplyFlow>): Promise<{ el: HTMLDivElement, unmount: () => void }> {
  const app = createApp(ApprovalFlow as never, { flow: flow as never })
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await nextTick()
  return { el, unmount: () => { app.unmount(); el.remove() } }
}
const norm = (s: string | null | undefined): string => (s ?? '').replace(/\s+/g, ' ').trim()

afterEach(() => { document.body.innerHTML = '' })

describe('主站供应商确认节点 · 已回退驳回人', () => {
  it('供应商驳回: 按操作账号匹配供应商并挂 supReject (姓名/账号/时间)', () => {
    const steps = [
      st('商务审批', true, '白慧娟', 'bai', '2026-12-08 11:00'),
      st('供应商确认', false, '驳回丙', 's0002', '2026-12-09 10:00', '数量不符'),
    ]
    const node = batchApplyFlow(batchWith({ steps }), []).find((x) => x.n === '供应商确认')
    expect(node?.supReject).toEqual({
      supplier: B, who: '驳回丙', acct: 's0002', at: '2026-12-09 10:00',
    })
  })

  it('非供应商账号驳回: 匹配不到供应商只显示操作人(账号)', () => {
    const steps = [st('供应商确认', false, '管理员', 'admin', '2026-12-09 10:00', '数量不符')]
    const node = batchApplyFlow(batchWith({ steps }), []).find((x) => x.n === '供应商确认')
    expect(node?.supReject).toEqual({
      supplier: '', who: '管理员', acct: 'admin', at: '2026-12-09 10:00',
    })
  })

  it('非供应商驳回 (财务审批驳回) 已回退: 不挂 supReject', () => {
    const steps = [
      st('供应商确认', true, '张云', 's0001', '2026-12-08 12:00'),
      st('财务审批', false, '财务甲', 'fin', '2026-12-09 10:00', '发票不符'),
    ]
    const node = batchApplyFlow(batchWith({ steps }), []).find((x) => x.n === '供应商确认')
    expect(node?.supReject).toBeUndefined()
  })

  it('重提后非已回退: 即使旧步有供应商驳回留痕也不挂 supReject', () => {
    const steps = [
      st('供应商确认', false, '驳回丙', 's0002', '2026-12-09 10:00', '数量不符'),
      st('PM 提交', true, '沈枭雄', 'shen', '2026-12-09 11:00'),
    ]
    const node = batchApplyFlow(batchWith({ state: '待商务审批', steps }), []).find((x) => x.n === '供应商确认')
    expect(node?.supReject).toBeUndefined()
  })

  it('渲染: 供应商名+操作人(账号)+时间落在 .afl-sup-reject, 逐家标记照旧', async () => {
    const steps = [st('供应商确认', false, '驳回丙', 's0002', '2026-12-09 10:00', '数量不符')]
    const flow = batchApplyFlow(batchWith({ steps }), [])
    const m = await mountFlow(flow)
    expect([...m.el.querySelectorAll('.afl-sup')].map((x) => norm(x.textContent))).toEqual([A, B])
    expect(norm(m.el.querySelector('.afl-sup-reject')?.textContent))
      .toBe(`驳回：${B} · 驳回丙（s0002） · 2026-12-09 10:00`)
    m.unmount()
  })

  it('渲染: 无供应商驳回时不渲染 .afl-sup-reject', async () => {
    const flow = batchApplyFlow(batchWith({ steps: [st('财务审批', false, '财务甲', 'fin', '2026-12-09 10:00', '发票不符')] }), [])
    const m = await mountFlow(flow)
    expect(m.el.querySelector('.afl-sup-reject')).toBeNull()
    m.unmount()
  })
})
