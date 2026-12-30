// @vitest-environment jsdom
// 供应商门户申请明细「已改价（配置价）」只读申请落库快照; 缺失快照不以项目当前报价冒充 (ticket 03).
import { afterEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createApp, nextTick } from 'vue'
import SettleApplyBlock from '@/components/SettleApplyBlock.vue'
import type { SettleApply } from '@/data/settles'
import { flushPromises } from './helpers/flushPromises'

function mkApply(line: Record<string, unknown>): SettleApply {
  return {
    id: 'SA-2612-9101', at: '2026-12-22 10:00', pm: '发起人甲', sup: 'S001',
    supplierName: '成都云标数据服务有限公司', proj: 'PRJ-D101', month: '2026-12', payMonth: '2027-01',
    payer: '镇江嘉创', way: '月末全付', state: '已结算', ver: 1, note: '', steps: [],
    lines: [{
      type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.85, amount: 85,
      coef: 100, bonus: 0, note: '', priceEdited: true, amountEdited: false, ...line,
    }],
  } as unknown as SettleApply
}

async function mountPortal(apply: SettleApply): Promise<{ el: HTMLDivElement, unmount: () => void }> {
  const app = createApp(SettleApplyBlock as never, { apply, portal: true })
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { el, unmount: () => { app.unmount(); el.remove() } }
}

afterEach(() => {
  vi.unstubAllGlobals()
  document.body.innerHTML = ''
})

describe('门户申请明细配置价快照', () => {
  it('已改价配置价读申请快照: 之后项目调价仍显当时参考价', async () => {
    const m = await mountPortal(mkApply({ listPrice: 0.75 }))
    expect(m.el.textContent).toContain('已改价')
    expect(m.el.textContent).toContain('配置价 0.75')
    expect(m.el.textContent).not.toContain('配置价 0.9')
    m.unmount()
  })

  it('缺失历史参考价快照时只写「已改价」，不拿项目当前计价冒充配置价', async () => {
    const m = await mountPortal(mkApply({ listPrice: '' }))
    expect(m.el.textContent).toContain('已改价')
    expect(m.el.textContent).not.toContain('配置价')
    m.unmount()
  })
})
