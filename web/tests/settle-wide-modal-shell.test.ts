// @vitest-environment jsdom
// 结算宽弹窗共享基础层契约 (工单 01):
// 1) SettleWideModal: 居中宽弹窗壳、顶栏三槽 + 内置关闭钮、固定底栏双行、dirty/busy/beforeClose/Esc 判脏与 zIndex 透传;
// 2) SettleModalCard: table / accent / plain 三种语义变体、可选折叠头 (click / Enter / Space) 与受控 expanded;
// 3) 全局 .sd-grid 样式类定义在位，且 OaTable 支持 thClass 透传。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, describe, expect, it, vi } from 'vitest'
import type { App, Component, VNode } from 'vue'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import SettleWideModal from '@/components/SettleWideModal.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import SettleDetailFlowBar from '@/components/SettleDetailFlowBar.vue'
import OaTable from '@/components/OaTable.vue'
import { vOaTip } from '@/components/oaTip'
import { useAuthStore } from '@/stores/auth'
import type { SettleApply } from '@/data/settles'

const WEB = process.cwd()

type Slots = Record<string, (arg?: unknown) => VNode | string>

function mountComp(comp: Component, props: Record<string, unknown>, slots: Slots = {}): {
  app: App
  el: HTMLDivElement
} {
  const app = createApp(defineComponent(() => () => h(comp, props, slots)))
  app.directive('oa-tip', vOaTip)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  return { app, el }
}

afterEach(() => {
  document.body.innerHTML = ''
})

describe('SettleWideModal 共享宽弹窗壳', () => {
  it('渲染居中宽弹窗形态、三段顶栏插槽、主体、固定底栏双行与内置关闭钮', async () => {
    const m = mountComp(SettleWideModal, {
      open: true,
      title: '测试宽弹窗',
    }, {
      nav: () => h('button', { type: 'button', class: 'nav-back' }, '返回'),
      crumb: () => h('span', { class: 'crumb-txt' }, '结算管理 / SA-001'),
      tools: () => h('button', { type: 'button', class: 'tool-print' }, '打印汇总'),
      default: () => h('div', { class: 'body-content' }, '主体内容'),
      footer: () => h('button', { type: 'button', class: 'btn primary' }, '保存'),
      'footer-hint': () => h('span', { class: 'hint-txt' }, '快捷键：Esc 关闭'),
    })
    await nextTick()

    expect(m.el.querySelector('[role="dialog"]')?.getAttribute('aria-modal')).toBe('true')
    expect(m.el.innerHTML).toContain('bg-ink/35')
    expect(m.el.innerHTML).toContain('width: min(1600px, 96vw)')
    expect(m.el.innerHTML).toContain('rounded-[10px]')
    expect(m.el.innerHTML).toContain('fixed inset-0 z-[var(--z-modal)]')
    expect(m.el.querySelector('.nav-back')?.textContent).toBe('返回')
    expect(m.el.querySelector('.crumb-txt')?.textContent).toBe('结算管理 / SA-001')
    expect(m.el.querySelector('.tool-print')?.textContent).toBe('打印汇总')
    expect(m.el.querySelector('.body-content')?.textContent).toBe('主体内容')
    expect(m.el.querySelector('.btn.primary')?.textContent).toBe('保存')
    expect(m.el.querySelector('.hint-txt')?.textContent).toBe('快捷键：Esc 关闭')
    expect(m.el.querySelector('button[aria-label="关闭"]')).toBeTruthy()
    m.app.unmount()
  })

  it('支持 zIndex 透传与无底栏形态', async () => {
    const m = mountComp(SettleWideModal, {
      open: true,
      title: '二层宽弹窗',
      zIndex: 'z-[60]',
    }, {
      default: () => h('div', '无底栏主体'),
    })
    await nextTick()

    expect(m.el.innerHTML).toContain('fixed inset-0 z-[60]')
    expect(m.el.innerHTML).not.toContain('z-[var(--z-modal)]')
    expect(m.el.querySelector('.border-t.border-line-2')).toBeNull()
    m.app.unmount()
  })

  it('dirty 时点击关闭按钮与按 Esc 触发放弃修改确认; busy 时锁定关闭按钮与遮罩', async () => {
    const onClose = vi.fn()
    const dirtyFlag = ref(true)
    const busyFlag = ref(false)
    const openFlag = ref(true)

    const m = mountComp(defineComponent(() => () => h(SettleWideModal, {
      open: openFlag.value,
      'onUpdate:open': (v: boolean | undefined) => { openFlag.value = Boolean(v) },
      title: '判脏宽弹窗',
      dirty: () => dirtyFlag.value,
      busy: busyFlag.value,
      onClose,
    }, {
      default: () => h('div', '表单'),
    })), {})
    await nextTick()

    const closeBtn = m.el.querySelector<HTMLButtonElement>('button[aria-label="关闭"]')!
    // busy 时拦截关闭
    busyFlag.value = true
    await nextTick()
    expect(closeBtn.disabled).toBe(true)
    closeBtn.click()
    await nextTick()
    expect(m.el.textContent).not.toContain('放弃未保存的修改？')
    expect(onClose).not.toHaveBeenCalled()

    // 非 busy 且 dirty 时按 Esc 弹确认框
    busyFlag.value = false
    await nextTick()
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    expect(m.el.textContent).toContain('放弃未保存的修改？')

    // 点「继续编辑」取消关闭
    const keepBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '继续编辑')!
    keepBtn.click()
    await nextTick()
    expect(m.el.textContent).not.toContain('放弃未保存的修改？')
    expect(openFlag.value).toBe(true)

    // 点内置关闭钮并确认「放弃并关闭」
    closeBtn.click()
    await nextTick()
    const discardBtn = [...m.el.querySelectorAll('button')].find((b) => b.textContent?.trim() === '放弃并关闭')!
    discardBtn.click()
    await nextTick()
    expect(openFlag.value).toBe(false)
    expect(onClose).toHaveBeenCalledTimes(1)
    m.app.unmount()
  })

  it('beforeClose 传入时优先交由调用方接管关闭判脏', async () => {
    const beforeClose = vi.fn()
    const onClose = vi.fn()
    const m = mountComp(SettleWideModal, {
      open: true,
      title: '接管判脏',
      dirty: true,
      beforeClose,
      onClose,
    }, {
      default: () => h('div', '内容'),
    })
    await nextTick()

    m.el.querySelector<HTMLButtonElement>('button[aria-label="关闭"]')!.click()
    await nextTick()
    expect(beforeClose).toHaveBeenCalledTimes(1)
    expect(onClose).not.toHaveBeenCalled()
    expect(m.el.textContent).not.toContain('放弃未保存的修改？')
    m.app.unmount()
  })
})

describe('SettleModalCard 三态语义卡片容器', () => {
  it('table / accent / plain 三种 tone 渲染各自圆角、边框与底色语义', async () => {
    const t = mountComp(SettleModalCard, { tone: 'table' }, { default: () => h('div', '主表') })
    const a = mountComp(SettleModalCard, { tone: 'accent' }, { default: () => h('div', '对照') })
    const p = mountComp(SettleModalCard, { tone: 'plain' }, { default: () => h('div', '附属') })
    await nextTick()

    const tRoot = t.el.firstElementChild as HTMLElement
    expect(tRoot.className).toContain('rounded-[12px]')
    expect(tRoot.className).toContain('border-line-2')
    expect(tRoot.className).toContain('bg-bg')

    const aRoot = a.el.firstElementChild as HTMLElement
    expect(aRoot.className).toContain('rounded-[10px]')
    expect(aRoot.className).toContain('border-accent/25')
    expect(aRoot.className).toContain('bg-gradient-to-r')

    const pRoot = p.el.firstElementChild as HTMLElement
    expect(pRoot.className).toContain('rounded-[10px]')
    expect(pRoot.className).toContain('border-line-2')
    expect(pRoot.className).toContain('bg-bg')

    t.app.unmount()
    a.app.unmount()
    p.app.unmount()
  })

  it('collapsible 模式支持受控 expanded、点击与键盘 Enter/Space 折叠展开', async () => {
    const expanded = ref(false)
    const m = mountComp(defineComponent(() => () => h(SettleModalCard, {
      tone: 'accent',
      collapsible: true,
      expanded: expanded.value,
      'onUpdate:expanded': (v: boolean) => { expanded.value = v },
      expandLabel: '展开明细',
      collapseLabel: '收起',
    }, {
      header: () => h('span', '汇总摘要'),
      default: () => h('div', { class: 'detail-body' }, '明细区'),
    })), {})
    await nextTick()

    expect(m.el.textContent).toContain('汇总摘要')
    expect(m.el.textContent).toContain('展开明细')
    expect(m.el.querySelector('.detail-body')).toBeNull()

    const headerBtn = m.el.querySelector<HTMLElement>('[role="button"]')!
    headerBtn.click()
    await nextTick()
    expect(expanded.value).toBe(true)
    expect(m.el.textContent).toContain('收起')
    expect(m.el.querySelector('.detail-body')?.textContent).toBe('明细区')

    headerBtn.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await nextTick()
    expect(expanded.value).toBe(false)
    expect(m.el.querySelector('.detail-body')).toBeNull()

    headerBtn.dispatchEvent(new KeyboardEvent('keydown', { key: ' ', bubbles: true }))
    await nextTick()
    expect(expanded.value).toBe(true)
    expect(m.el.querySelector('.detail-body')).not.toBeNull()
    m.app.unmount()
  })
})

describe('共享表格网格 .sd-grid 与 OaTable thClass 透传', () => {
  it('main.css 定义 .sd-grid 全列间竖线、浅灰表头、sub-col/sub-cell/sub-foot 与 tfoot 规则', () => {
    const css = readFileSync(join(WEB, 'src/assets/main.css'), 'utf8')
    expect(css).toContain('.sd-grid')
    expect(css).toContain('sub-col')
    expect(css).toContain('sub-cell')
    expect(css).toContain('sub-foot')
  })

  it('OaTable 列配置支持 thClass 透传到表头 th', async () => {
    const m = mountComp(OaTable, {
      cap: false,
      pager: false,
      page: 1,
      pageSize: 20,
      cols: [
        { key: 'name', title: '项目' },
        { key: 'sub', title: '小计', num: true, thClass: 'sub-col', tdClass: 'sub-cell' },
      ],
      rows: [{ name: 'A', sub: '100.00' }],
    })
    await nextTick()
    const ths = [...m.el.querySelectorAll('thead th')]
    expect(ths[1]?.classList.contains('sub-col')).toBe(true)
    const tds = [...m.el.querySelectorAll('tbody td')]
    expect(tds[1]?.classList.contains('sub-cell')).toBe(true)
    m.app.unmount()
  })
})

describe('结算申请详情切壳收编集成验证', () => {
  it('SettleDetailModal 通过 SettleWideModal 支持 Esc 关窗与 SettleDetailTable .sd-grid 高亮列', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    useAuthStore().adopt({ user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] } as never)
    const onClose = vi.fn()
    const apply = {
      id: 'SA-2612-888', at: '2026-12-26 12:00', pm: '沈枭雄', sup: 'S001',
      supplierName: '成都云标数据服务有限公司', proj: 'PRJ-D101', month: '2026-12',
      payMonth: '2027-01', payer: '嘉创上海', way: '月末全付', state: '待商务审批',
      ver: 1, note: '', steps: [],
      lines: [{ type: '点云 3D 框', unit: '帧', stage: '3D框标注', qty: 100, price: 2, amount: 200, coef: 100, bonus: 0, note: '' }],
    } as unknown as SettleApply

    const app = createApp(defineComponent(() => () => h(SettleDetailModal as never, {
      rows: [apply],
      onClose,
    })))
    app.use(pinia)
    app.directive('oa-tip', vOaTip)
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    await nextTick()

    expect(el.querySelector('table.sd-tbl.sd-grid')).toBeTruthy()
    expect(el.querySelector('th.sub-col')).toBeTruthy()
    expect(el.querySelector('td.sub-cell')).toBeTruthy()
    expect(el.querySelector('td.sub-foot')).toBeTruthy()

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    expect(onClose).toHaveBeenCalledTimes(1)
    app.unmount()
  })

  it('SettleDetailFlowBar 使用 SettleModalCard(tone="plain") 且不裁切悬浮浮卡', async () => {
    const m = mountComp(SettleDetailFlowBar as never, {
      flow: [
        { n: 'PM 提交', kind: '业务', role: '申请人', st: 'done', who: '沈枭雄', at: '2026-12-26 10:00', note: '' },
        { n: '商务审批', kind: '业务', role: '商务', st: 'cur', who: '', note: '' },
      ],
    })
    await nextTick()
    const card = m.el.firstElementChild as HTMLElement
    expect(card.className).toContain('rounded-[10px]')
    expect(card.className).toContain('border-line-2')
    expect(card.className).not.toContain('overflow-hidden')
    expect(m.el.querySelector('.sd-pop')).toBeTruthy()
    m.app.unmount()
  })

  it('清除未用预留参数/Props 且三处带符号差额与涨跌色辅助函数收敛至 biz/settleCustomer', async () => {
    const modalSrc = readFileSync(join(WEB, 'src/components/SettleWideModal.vue'), 'utf8')
    expect(modalSrc).not.toContain('panelClass')
    expect(modalSrc).not.toContain('bodyClass')

    const tableSrc = readFileSync(join(WEB, 'src/components/useSettleCustomerTable.ts'), 'utf8')
    expect(tableSrc).not.toContain('grossTotal')

    for (const file of ['SettleCustomerDrawer.vue', 'SettleCustomerExecCard.vue', 'SettleDetailBizBar.vue']) {
      const s = readFileSync(join(WEB, 'src/components', file), 'utf8')
      expect(s).not.toMatch(/function\s+(?:signed|signedMoney|diffClass)\s*\(/)
      expect(s).toContain('@/biz/settleCustomer')
    }

    const { diffClass, signedMoney } = await import('@/biz/settleCustomer')
    expect(signedMoney(1200)).toBe('+1,200.00')
    expect(signedMoney(0)).toBe('0.00')
    expect(signedMoney(-50.5)).toBe('-50.50')
    expect(signedMoney(null)).toBe('—')
    expect(signedMoney(undefined)).toBe('—')
    expect(diffClass(10)).toBe('text-up')
    expect(diffClass(-10)).toBe('text-down')
    expect(diffClass(0)).toBe('text-ink')
    expect(diffClass(null)).toBe('text-ink')
  })
})
