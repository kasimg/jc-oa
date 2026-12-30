// @vitest-environment jsdom
// 结算申请详情重构行为钉 (2026-12-30):
// 内联意见透传 / 空白驳回内联拦截 / 非空意见判脏切单与关窗 / 缺商务负责人警告 / ⌘↵ 连审快捷键 / 翻单队列跳过无权单。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { createApp, nextTick, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import { useSettleDetailNav } from '@/composables/useSettleDetailNav'
import { PROJECTS, type Project } from '@/data/projects'
import type { SettleApply } from '@/data/settles'
import { groupApplyBatches } from '@/biz/settleBatch'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

const ADMIN = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] as string[] }

function mk(id: string, over: Partial<SettleApply> = {}): SettleApply {
  return {
    id, at: '2026-12-26 12:52', pm: '沈枭雄', sup: 'S001', supplierName: '成都云标数据服务有限公司',
    proj: 'PRJ-D101', month: '2026-12', payMonth: '2027-01', payer: '嘉创上海', way: '月末全付',
    state: '待商务审批', ver: 1, note: '', steps: [],
    lines: [{ type: '点云 3D 框', unit: '帧', stage: '3D框标注', qty: 1000, price: 2.5, amount: 2500, coef: 100, bonus: 0, note: '首批' }],
    ...over,
  } as SettleApply
}

beforeEach(() => { document.body.innerHTML = '' })
afterEach(() => { document.body.innerHTML = '' })

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

async function mount(props: Record<string, unknown>, account: Record<string, unknown> = ADMIN) {
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().adopt(account as never)
  const events: Array<{ name: string, args: unknown[] }> = []
  const app = createApp(SettleDetailModal as never, {
    ...props,
    onClose: () => events.push({ name: 'close', args: [] }),
    onPrev: () => events.push({ name: 'prev', args: [] }),
    onNext: () => events.push({ name: 'next', args: [] }),
    onPass: (note: string, goNext: boolean) => events.push({ name: 'pass', args: [note, goNext] }),
    onReject: (note: string) => events.push({ name: 'reject', args: [note] }),
    onForceReturn: (note: string) => events.push({ name: 'forceReturn', args: [note] }),
  })
  app.use(pinia)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await tick()
  return {
    el,
    events,
    unmount: () => { app.unmount(); el.remove() },
  }
}

async function setInput(el: HTMLInputElement, val: string): Promise<void> {
  el.value = val
  el.dispatchEvent(new Event('input', { bubbles: true }))
  await tick()
}

describe('SettleDetailModal 新交互行为', () => {
  it('内联意见框: 空白驳回内联拦截; 填意见点驳回/同意/同意并审核下一条透传参数', async () => {
    const m = await mount({
      rows: [mk('SA-2612-001')],
      nav: { index: 1, total: 3, hasPrev: false, hasNext: true },
      hasNextApprovable: true,
    })
    const inp = m.el.querySelector<HTMLInputElement>('input[type="text"]')!
    const rejectBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '驳回')!
    rejectBtn.click()
    await tick()
    expect(m.el.textContent).toContain('请填写驳回原因（必填）')
    expect(m.events.filter((e) => e.name === 'reject')).toHaveLength(0)

    await setInput(inp, '核对金额无误')
    const passNextBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.includes('同意并审核下一条'))!
    passNextBtn.click()
    await tick()
    expect(m.events).toContainEqual({ name: 'pass', args: ['核对金额无误', true] })

    const passBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '商务通过')!
    passBtn.click()
    await tick()
    expect(m.events).toContainEqual({ name: 'pass', args: ['核对金额无误', false] })

    await setInput(inp, '单价偏差')
    rejectBtn.click()
    await tick()
    expect(m.events).toContainEqual({ name: 'reject', args: ['单价偏差'] })
    m.unmount()
  })

  it('非空意见判脏: 关窗与切下一条均弹确认防误丢, 为空时直接通过', async () => {
    const m = await mount({
      rows: [mk('SA-2612-001')],
      nav: { index: 1, total: 2, hasPrev: false, hasNext: true },
    })
    const nextBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.includes('下一条'))!
    nextBtn.click()
    await tick()
    expect(m.events).toContainEqual({ name: 'next', args: [] })

    const inp = m.el.querySelector<HTMLInputElement>('input[type="text"]')!
    await setInput(inp, '写了一半')
    nextBtn.click()
    await tick()
    expect(m.el.textContent).toContain('放弃未提交的审批意见？')
    const okSwitch = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '放弃并切换')!
    okSwitch.click()
    await tick()
    expect(m.events.filter((e) => e.name === 'next')).toHaveLength(2)

    await setInput(inp, '未提交')
    m.el.querySelector<HTMLButtonElement>('button[aria-label="关闭"]')!.click()
    await tick()
    expect(m.el.textContent).toContain('放弃未保存的修改？')
    m.unmount()
  })

  it('⌘↵ 快捷键触发同意并审核下一条', async () => {
    const m = await mount({
      rows: [mk('SA-2612-001')],
      nav: { index: 1, total: 2, hasPrev: false, hasNext: true },
      hasNextApprovable: true,
    })
    const inp = m.el.querySelector<HTMLInputElement>('input[type="text"]')!
    await setInput(inp, '快捷通过')
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', metaKey: true, bubbles: true }))
    await tick()
    expect(m.events).toContainEqual({ name: 'pass', args: ['快捷通过', true] })
    m.unmount()
  })

  it('缺商务负责人项目: 仅在审批条节点 2 标「未指定」(正文不重复出横幅)', async () => {
    const tmp: Project = { ...(PROJECTS[0] as Project), id: 'PRJ-NO-BIZ', name: '无商务测试项目', bizOwners: [] }
    PROJECTS.push(tmp)
    try {
      const m = await mount({ rows: [mk('SA-2612-001', { proj: 'PRJ-NO-BIZ', state: '待商务审批' })] })
      expect(m.el.textContent).not.toContain('该项目未指定商务负责人')
      expect(m.el.textContent).toContain('2. 商务审批（未指定）')
      m.unmount()
    } finally {
      const i = PROJECTS.findIndex((p) => p.id === tmp.id)
      if (i >= 0) PROJECTS.splice(i, 1)
    }
  })

  it('上层存在 alertdialog 确认框时, ⌘↵ 快捷键不穿透触发底层弹窗', async () => {
    const m = await mount({ rows: [mk('SA-2612-001')], hasNextApprovable: true })
    const dlg = document.createElement('div')
    dlg.setAttribute('role', 'alertdialog')
    document.body.appendChild(dlg)
    try {
      window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', metaKey: true, bubbles: true }))
      await tick()
      expect(m.events.filter((e) => e.name === 'pass')).toHaveLength(0)
    } finally {
      dlg.remove()
      m.unmount()
    }
  })

  it('空明细行仍渲染供应商色块分组占位, 避免漏块', async () => {
    const m = await mount({ rows: [mk('SA-2612-EMPTY', { lines: [] })] })
    expect(m.el.textContent).toContain('成都云标数据服务有限公司')
    expect(m.el.textContent).toContain('暂无明细行')
    m.unmount()
  })

  it('明细行精简: 不再显性展示计算依据规则文案', async () => {
    const m = await mount({
      rows: [mk('SA-2612-COMPACT', {
        lines: [{
          type: '关键帧抽取', unit: '帧', stage: '标注', queue: 'A组主队列', pricingRemark: '含遮挡帧',
          qty: 12950, price: 2.4, amount: 26500, coef: 100, bonus: 0, note: '手动覆盖',
          amountEdited: true, priceEdited: false,
          calc: {
            ruleVersion: 'MONEY_RULE_V1', qty: '12950', price: '2.4', amountOverride: '26500',
            coef: 100, rawProduct: '26500', scaledPreRound: '26500', roundedAmount: '26500.00',
            manualOverride: true, manualAdjustment: '0.00', finalAmount: '26500.00',
          },
        } as never],
      })],
    })
    expect(m.el.textContent).not.toContain('计算依据')
    expect(m.el.textContent).not.toContain('MONEY_RULE_V1')
    expect(m.el.textContent).toContain('覆盖')
    expect(m.el.textContent).toContain('A组主队列')
    m.unmount()
  })

  it('useSettleDetailNav: 上下翻单走可见顺序, 连审自动跳过非待审/无权批次', () => {
    const batches = ref(groupApplyBatches([
      mk('SA-1', { state: '待商务审批' }),
      mk('SA-2', { state: '已结算' }),
      mk('SA-3', { state: '草稿' }),
      mk('SA-4', { state: '待财务审批' }),
    ]))
    const detailKey = ref('SA-1')
    const nav = useSettleDetailNav({
      detailKey,
      filtered: batches,
      hasPoint: (pt) => pt === 'settle.bizApprove' || pt === 'settle.finApprove',
      meName: () => '审批员',
      isAdmin: () => false,
    })
    expect(nav.detailNav.value).toEqual({ index: 1, total: 4, hasPrev: false, hasNext: true })
    expect(nav.nextApprovableKey.value).toBe('SA-4')
    nav.stepDetail(1)
    expect(detailKey.value).toBe('SA-2')
    expect(nav.advanceAfterPass('SA-4')).toBe(true)
    expect(detailKey.value).toBe('SA-4')
    expect(nav.nextApprovableKey.value).toBe('')
    // 模拟 SA-1 审批通过刷新后的状态
    batches.value = groupApplyBatches([
      mk('SA-1', { state: '待供应商确认' }),
      mk('SA-2', { state: '已结算' }),
      mk('SA-3', { state: '草稿' }),
      mk('SA-4', { state: '已结算' }),
    ])
    expect(nav.advanceAfterPass('')).toBe(false)
    expect(detailKey.value).toBe('')
  })
})
