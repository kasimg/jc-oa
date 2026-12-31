// @vitest-environment jsdom
// 预设 1 · 清透白卡弹窗底座与共享分组卡片原语行为测试 (工单 01 / ADR 0025):
// 1) Drawer.vue: 40px 浅灰顶栏 + 28x28 无框关闭钮 + 纯白主体 + min-h-[44px] 双行底栏(#footer-hint)
//    + 6 大模块语义色映射与显式 module 覆盖 + #nav/#crumb/#tools 槽透传
// 2) SettleWideModal.vue: 薄封装透传 Drawer size="xl"（不再维护第二套顶底栏）
// 3) useModalForm.ts: 6 色环状有序低饱和色盘 + 路由模块色解析 + focusFirstError 首错自动展开聚焦
// 4) OaModalCard.vue: section（有头可折叠 / 无头短表单白卡）、table、accent；静止态/焦点态/错项收起态；防 overflow-hidden 裁切
// 5) OaFormField.vue: 上方 12px 加粗标签 + 必填 * + 报错红字 data-error="true" + 跨列
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import type { App, Component, VNode } from 'vue'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import {
  MODAL_PALETTE_ORDER,
  getPaletteByOffset,
  provideModalPalette,
  provideModalValidation,
  resolveModalModuleKey,
  useModalValidation,
  useModalValidationContext,
} from '@/composables/useModalForm'

const WEB = process.cwd()

type Slots = Record<string, (arg?: unknown) => VNode | string>

function mountComp(comp: Component, props: Record<string, unknown> = {}, slots: Slots = {}): {
  app: App
  el: HTMLDivElement
} {
  const app = createApp(defineComponent(() => () => h(comp, props, slots)))
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  return { app, el }
}

afterEach(() => {
  document.body.innerHTML = ''
})

describe('Drawer.vue 预设 1 顶底栏与模块色', () => {
  it('渲染 40px bg-page/70 顶栏、28x28 无框关闭钮、bg-bg 主体与 min-h-[44px] 双行底栏', async () => {
    const m = mountComp(Drawer, {
      open: true,
      title: '新建项目',
      module: 'finance',
    }, {
      nav: () => h('button', { class: 'slot-nav' }, '返回'),
      crumb: () => h('span', { class: 'slot-crumb' }, '财务 / AR-001'),
      tools: () => h('button', { class: 'slot-tool' }, '导出'),
      default: () => h('div', { class: 'slot-body' }, '主体内容'),
      footer: () => h('button', { class: 'btn primary' }, '保存'),
      'footer-hint': () => h('span', { class: 'slot-hint' }, '首错：请填写项目名称'),
    })
    await nextTick()

    const html = m.el.innerHTML
    expect(html).toContain('bg-page/70')
    expect(html).toContain('h-[40px]')
    expect(html).toContain('min-h-[44px]')
    expect(html).toContain('bg-bg')
    expect(html).toContain('data-module-color="finance"')
    expect(m.el.querySelector('.slot-nav')?.textContent).toBe('返回')
    expect(m.el.querySelector('.slot-crumb')?.textContent).toBe('财务 / AR-001')
    expect(m.el.querySelector('.slot-tool')?.textContent).toBe('导出')
    expect(m.el.querySelector('.slot-body')?.textContent).toBe('主体内容')
    expect(m.el.querySelector('.slot-hint')?.textContent).toBe('首错：请填写项目名称')

    const closeBtn = m.el.querySelector<HTMLButtonElement>('button[aria-label="关闭"]')
    expect(closeBtn).toBeTruthy()
    expect(closeBtn?.className).toContain('h-[28px]')
    expect(closeBtn?.className).toContain('w-[28px]')
    expect(closeBtn?.className).not.toContain('icon-btn')

    m.app.unmount()
  })

  it('无路由无显式 module 时默认湖蓝 business；支持仅有 #footer-hint 渲染底栏', async () => {
    const m = mountComp(Drawer, {
      open: true,
      title: '默认模块色弹窗',
    }, {
      default: () => h('div', '内容'),
      'footer-hint': () => h('span', { class: 'only-hint' }, '校验提示行'),
    })
    await nextTick()

    expect(m.el.querySelector('[data-module-color="business"]')).toBeTruthy()
    expect(m.el.querySelector('.only-hint')?.textContent).toBe('校验提示行')
    m.app.unmount()
  })

  it('未传 #footer-hint 但校验上下文存在 firstErrorMessage 时，底栏自动兜底渲染红字首错摘要', async () => {
    const errMsg = ref('')
    const Body = defineComponent({
      setup() {
        const v = useModalValidationContext()
        return () => h('div', [
          h(OaFormField, { label: '客户名称', required: true, error: errMsg.value }, {
            default: () => h('input', { class: 'err-input' }),
          }),
          h('button', {
            class: 'trigger-err',
            onClick: () => {
              errMsg.value = '请选择客户名称'
              nextTick().then(() => v?.focusFirstError(document.body))
            },
          }, '触发校验'),
        ])
      },
    })
    const m = mountComp(Drawer, {
      open: true,
      title: '自动兜底提示测试',
    }, {
      default: () => h(Body),
    })
    await nextTick()

    expect(m.el.querySelector('.min-h-\\[44px\\] span.text-down')).toBeNull()

    m.el.querySelector<HTMLButtonElement>('.trigger-err')!.click()
    await nextTick()
    await nextTick()
    await nextTick()
    expect(m.el.querySelector('.min-h-\\[44px\\] span.text-down')?.textContent).toBe('请选择客户名称')
    m.app.unmount()
  })

  it('resolveModalModuleKey 按显式覆写 > 路由名/路径 > 默认湖蓝映射 6 大模块色', () => {
    expect(resolveModalModuleKey('hr', 'customers', '/customers')).toBe('hr')
    expect(resolveModalModuleKey(undefined, 'mine', '/mine')).toBe('personal')
    expect(resolveModalModuleKey(undefined, 'base-daily', '/base-daily')).toBe('personal')
    expect(resolveModalModuleKey(undefined, 'customers', '/customers')).toBe('business')
    expect(resolveModalModuleKey(undefined, 'bank', '/bank')).toBe('business')
    expect(resolveModalModuleKey(undefined, 'ar', '/ar')).toBe('finance')
    expect(resolveModalModuleKey(undefined, 'payroll', '/payroll')).toBe('finance')
    expect(resolveModalModuleKey(undefined, 'assets', '/assets')).toBe('admin')
    expect(resolveModalModuleKey(undefined, 'org', '/org')).toBe('hr')
    expect(resolveModalModuleKey(undefined, 'payroll-confidential', '/payroll-confidential')).toBe('hr')
    expect(resolveModalModuleKey(undefined, 'sysadmin', '/sysadmin')).toBe('system')
    expect(resolveModalModuleKey(undefined, 'unknown-route', '/portal/settle')).toBe('business')
    expect(resolveModalModuleKey(undefined, '', '')).toBe('business')
  })

  it('SettleWideModal 收缩为基于 Drawer size="xl" 的薄封装，不再自绘第二套顶底栏', () => {
    const src = readFileSync(join(WEB, 'src/components/SettleWideModal.vue'), 'utf8')
    expect(src).toContain('size="xl"')
    expect(src).not.toContain('hide-header')
    expect(src).not.toContain('h-[40px]')
    expect(src).not.toContain('min-h-[44px]')
  })
})

describe('有序低饱和色盘与 OaModalCard 分组卡片原语', () => {
  it('MODAL_PALETTE_ORDER 固定 6 色环状序列，getPaletteByOffset 从起始模块色环状轮取', () => {
    expect(MODAL_PALETTE_ORDER).toEqual(['business', 'admin', 'personal', 'finance', 'hr', 'system'])
    expect(getPaletteByOffset('business', 0)).toBe('business')
    expect(getPaletteByOffset('business', 1)).toBe('admin')
    expect(getPaletteByOffset('business', 5)).toBe('system')
    expect(getPaletteByOffset('business', 6)).toBe('business')
    expect(getPaletteByOffset('finance', 0)).toBe('finance')
    expect(getPaletteByOffset('finance', 1)).toBe('hr')
    expect(getPaletteByOffset('finance', 2)).toBe('system')
    expect(getPaletteByOffset('finance', 3)).toBe('business')
  })

  it('无头短表单 section 卡渲染一层 rounded-[10px] 细灰框白卡，无冗余卡头且不含 overflow-hidden', async () => {
    const m = mountComp(OaModalCard, {}, {
      default: () => h('div', { class: 'short-body' }, '短表单字段'),
    })
    await nextTick()

    const root = m.el.firstElementChild as HTMLElement
    expect(root.className).toContain('rounded-[10px]')
    expect(root.className).toContain('border-line-2')
    expect(root.className).toContain('bg-bg')
    expect(root.className).not.toContain('overflow-hidden')
    expect(root.querySelector('[role="button"]')).toBeNull()
    expect(root.querySelector('.short-body')?.textContent).toBe('短表单字段')
    m.app.unmount()
  })

  it('table 与 accent 变体渲染各自圆角与底色语义', async () => {
    const t = mountComp(OaModalCard, { tone: 'table' }, { default: () => h('table', '表') })
    const a = mountComp(OaModalCard, { tone: 'accent' }, { default: () => h('div', '对照') })
    await nextTick()

    expect((t.el.firstElementChild as HTMLElement).className).toContain('rounded-[12px]')
    expect((t.el.firstElementChild as HTMLElement).className).toContain('border-line-2')
    expect((a.el.firstElementChild as HTMLElement).className).toContain('rounded-[10px]')
    expect((a.el.firstElementChild as HTMLElement).className).toContain('border-accent/25')
    expect((a.el.firstElementChild as HTMLElement).className).toContain('bg-gradient-to-r')
    t.app.unmount()
    a.app.unmount()
  })

  it('父容器自动轮转色盘；有头分组默认全展开，焦点移入触发焦点态，移出恢复静止态', async () => {
    const Host = defineComponent(() => {
      provideModalPalette('finance')
      return () => h('div', [
        h(OaModalCard, { title: '基础信息' }, {
          default: () => h('input', { class: 'inp-a', value: 'A' }),
        }),
        h(OaModalCard, { title: '收款明细' }, {
          default: () => h('input', { class: 'inp-b', value: 'B' }),
        }),
      ])
    })
    const m = mountComp(Host)
    await nextTick()

    const cards = [...m.el.querySelectorAll<HTMLElement>('[data-card-tone="section"]')]
    expect(cards.length).toBe(2)
    expect(cards[0]?.getAttribute('data-palette-key')).toBe('finance')
    expect(cards[1]?.getAttribute('data-palette-key')).toBe('hr')
    expect(cards[0]?.getAttribute('data-focused')).toBe('false')
    expect(cards[0]?.className).not.toContain('overflow-hidden')

    const inpA = cards[0]!.querySelector<HTMLInputElement>('.inp-a')!
    inpA.dispatchEvent(new FocusEvent('focusin', { bubbles: true }))
    await nextTick()
    expect(cards[0]?.getAttribute('data-focused')).toBe('true')

    inpA.dispatchEvent(new FocusEvent('focusout', { bubbles: true, relatedTarget: document.body }))
    await nextTick()
    expect(cards[0]?.getAttribute('data-focused')).toBe('false')
    m.app.unmount()
  })

  it('收起保值：点击/Enter/Space 切换展开状态，收起不销毁输入值且含错时显示红点与错项数', async () => {
    const val = ref('已填写项目名')
    const errCount = ref(0)
    const m = mountComp(defineComponent(() => () => h(OaModalCard, {
      title: '立项信息',
      errorCount: errCount.value,
    }, {
      default: () => h('input', {
        class: 'keep-input',
        value: val.value,
        onInput: (e: Event) => { val.value = (e.target as HTMLInputElement).value },
      }),
    })))
    await nextTick()

    const card = m.el.firstElementChild as HTMLElement
    const header = card.querySelector<HTMLElement>('[role="button"]')!
    const input = card.querySelector<HTMLInputElement>('.keep-input')!
    expect(input).toBeTruthy()
    expect(header.getAttribute('aria-expanded')).toBe('true')

    // 点击收起
    header.click()
    await nextTick()
    expect(header.getAttribute('aria-expanded')).toBe('false')
    // DOM 仍保留（v-show），值未丢
    const sameInput = card.querySelector<HTMLInputElement>('.keep-input')!
    expect(sameInput).toBe(input)
    expect(sameInput.value).toBe('已填写项目名')

    // 收起态有错时亮红点与错项数
    errCount.value = 2
    await nextTick()
    expect(card.getAttribute('data-has-error')).toBe('true')
    expect(card.textContent).toContain('2')

    // 键盘 Enter 展开
    header.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await nextTick()
    expect(header.getAttribute('aria-expanded')).toBe('true')

    // 键盘 Space 收起
    header.dispatchEvent(new KeyboardEvent('keydown', { key: ' ', bubbles: true }))
    await nextTick()
    expect(header.getAttribute('aria-expanded')).toBe('false')

    m.app.unmount()
  })

  it('focusFirstError 自动展开首个含错已收起分组并聚焦首个错误控件', async () => {
    const exp1 = ref(false)
    const exp2 = ref(false)
    const validation = useModalValidation()
    const Host = defineComponent(() => {
      provideModalPalette('business')
      provideModalValidation(validation)
      return () => h('div', [
        h(OaModalCard, {
          title: '分组一',
          expanded: exp1.value,
          'onUpdate:expanded': (v: boolean) => { exp1.value = v },
          errorCount: 0,
        }, {
          default: () => h(OaFormField, { label: '字段一' }, {
            default: () => h('input', { class: 'f1' }),
          }),
        }),
        h(OaModalCard, {
          title: '分组二',
          expanded: exp2.value,
          'onUpdate:expanded': (v: boolean) => { exp2.value = v },
          errorCount: 1,
        }, {
          default: () => h(OaFormField, { label: '项目名称', required: true, error: '请填写项目名称' }, {
            default: () => h('input', { class: 'f2' }),
          }),
        }),
      ])
    })
    const m = mountComp(Host)
    await nextTick()

    expect(exp1.value).toBe(false)
    expect(exp2.value).toBe(false)

    const found = await validation.focusFirstError(m.el)
    await nextTick()
    expect(found).toBe(true)
    expect(exp1.value).toBe(false)
    expect(exp2.value).toBe(true)
    expect(validation.firstErrorMessage.value).toBe('请填写项目名称')
    expect(document.activeElement).toBe(m.el.querySelector('.f2'))
    m.app.unmount()
  })
})

describe('OaFormField 上方标签与报错排版原语', () => {
  it('渲染上方 12px 加粗标签、必填 *、报错红字与跨列类名', async () => {
    const m = mountComp(OaFormField, {
      label: '项目名称',
      required: true,
      error: '不能为空',
      span: 'full',
    }, {
      default: () => h('input', { class: 'inp' }),
    })
    await nextTick()

    const root = m.el.firstElementChild as HTMLElement
    expect(root.className).toContain('col-span-full')
    expect(root.getAttribute('data-error')).toBe('true')
    const label = root.querySelector('label')!
    expect(label.className).toContain('text-[12px]')
    expect(label.className).toContain('font-semibold')
    expect(label.textContent).toContain('项目名称')
    expect(label.textContent).toContain('*')
    expect(root.querySelector('.oa-field-error')?.textContent).toContain('不能为空')
    m.app.unmount()
  })
})
