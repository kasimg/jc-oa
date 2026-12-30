// @vitest-environment jsdom
// 工单 03 · 凭证栅格容器、差异化控件扩展与 BankManualModal 标杆行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import OaVoucherGrid from '@/components/OaVoucherGrid.vue'
import OaVoucherCell from '@/components/OaVoucherCell.vue'
import OaVoucherSection from '@/components/OaVoucherSection.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaNumberField from '@/components/OaNumberField.vue'
import OaSwitch from '@/components/OaSwitch.vue'
import BankManualModal from '@/components/BankManualModal.vue'
import { BANK_ACCOUNTS, BANK_FLOWS, FLOW_DIRS } from '@/data/banks'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

function mountComp(render: () => ReturnType<typeof h>): { host: HTMLElement, unmount: () => void } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(defineComponent(() => render))
  app.mount(host)
  return { host, unmount: () => app.unmount() }
}

function mountWithPinia(render: () => ReturnType<typeof h>): { host: HTMLElement, unmount: () => void } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const pinia = createPinia()
  setActivePinia(pinia)
  const app = createApp(defineComponent(() => render))
  app.use(pinia)
  app.mount(host)
  return { host, unmount: () => app.unmount() }
}

beforeEach(() => {
  setActivePinia(createPinia())
})

afterEach(() => {
  document.body.innerHTML = ''
})

describe('OaVoucherGrid / OaVoucherCell / OaVoucherSection', () => {
  it('支持 cols="2" 与 cols="3" 切换并渲染标签/必填/报错胶囊/子标题行', () => {
    const m = mountComp(() => h(OaVoucherGrid, { cols: '3' }, {
      default: () => [
        h(OaVoucherSection, { title: '立项与客户', desc: '基础信息' }),
        h(OaVoucherCell, { label: '金额', required: true, error: '必须大于 0' }, {
          default: () => h('input', { class: 'inp' }),
        }),
        h(OaVoucherCell, { label: '只读项', readonly: true }, {
          default: () => h('span', '只读值'),
        }),
        h(OaVoucherCell, { label: '禁用项', disabled: true, span: 2 }, {
          default: () => h('input', { class: 'inp', disabled: true }),
        }),
        h(OaVoucherCell, { label: '备注', multiline: true, span: 'full' }, {
          default: () => h('textarea', { class: 'inp' }),
        }),
      ],
    }))

    const grid = m.host.querySelector('.oa-vgrid')!
    expect(grid.classList.contains('oa-vgrid-3')).toBe(true)

    const sec = m.host.querySelector('.oa-vsec')!
    expect(sec.textContent).toContain('立项与客户')
    expect(sec.textContent).toContain('基础信息')

    const cells = m.host.querySelectorAll('.oa-vcell')
    expect(cells.length).toBe(4)

    expect(cells[0]!.classList.contains('is-error')).toBe(true)
    expect(cells[0]!.querySelector('.oa-vcell-req')?.textContent).toBe('*')
    expect(cells[0]!.querySelector('.oa-vcell-err')?.textContent).toBe('必须大于 0')

    expect(cells[1]!.classList.contains('is-readonly')).toBe(true)
    expect(cells[2]!.classList.contains('is-disabled')).toBe(true)
    expect(cells[2]!.classList.contains('oa-vcell-span-2')).toBe(true)
    expect(cells[3]!.classList.contains('is-multi')).toBe(true)
    expect(cells[3]!.classList.contains('oa-vcell-span-full')).toBe(true)

    m.unmount()
  })

  it('缺省 cols 为 2 列', () => {
    const m = mountComp(() => h(OaVoucherGrid, null, {
      default: () => h(OaVoucherCell, { label: '字段' }, { default: () => h('span', '值') }),
    }))
    expect(m.host.querySelector('.oa-vgrid')!.classList.contains('oa-vgrid-2')).toBe(true)
    m.unmount()
  })
})

describe('OaChoiceField segmented 分段器', () => {
  it('支持切换选中项并应用语义色; 禁用时不响应点击', async () => {
    const val = ref('支出')
    const m = mountComp(() => h(OaChoiceField, {
      modelValue: val.value,
      'onUpdate:modelValue': (v: string | string[]) => { val.value = v as string },
      layout: 'segmented',
      options: [
        { v: '支出', t: '支出', tone: 'down' },
        { v: '收入', t: '收入', tone: 'up' },
      ],
    }))

    const btns = m.host.querySelectorAll<HTMLButtonElement>('button.oa-seg-btn')
    expect(btns.length).toBe(2)
    expect(btns[0]!.getAttribute('aria-checked')).toBe('true')
    expect(btns[0]!.classList.contains('is-down')).toBe(true)
    expect(btns[1]!.getAttribute('aria-checked')).toBe('false')

    btns[1]!.click()
    await nextTick()
    expect(val.value).toBe('收入')
    expect(btns[1]!.getAttribute('aria-checked')).toBe('true')
    expect(btns[1]!.classList.contains('is-up')).toBe(true)
    m.unmount()

    const disVal = ref('支出')
    const d = mountComp(() => h(OaChoiceField, {
      modelValue: disVal.value,
      'onUpdate:modelValue': (v: string | string[]) => { disVal.value = v as string },
      layout: 'segmented',
      disabled: true,
      options: ['支出', '收入'],
    }))
    d.host.querySelectorAll<HTMLButtonElement>('button.oa-seg-btn')[1]!.click()
    await nextTick()
    expect(disVal.value).toBe('支出')
    d.unmount()
  })
})

describe('OaSelect 尾部语义图标与非凭证栅格零退化', () => {
  it('默认 chevron; 展开时仅 chevron 翻转, search/tree/user 不翻转', async () => {
    const icons = ['chevron', 'search', 'tree', 'user'] as const
    for (const ic of icons) {
      const m = mountComp(() => h(OaSelect, {
        options: ['甲', '乙'],
        icon: ic,
      }))
      const shell = m.host.querySelector('.oas')!
      expect(shell.closest('.oa-vgrid')).toBeNull()
      expect(shell.classList.contains('oas-w')).toBe(true)
      const inp = m.host.querySelector<HTMLInputElement>('.oas-inp')!
      inp.dispatchEvent(new FocusEvent('focus'))
      await nextTick()
      const svg = m.host.querySelector('.oas-chev')!
      expect(svg).not.toBeNull()
      expect(svg.classList.contains('flip')).toBe(ic === 'chevron')
      m.unmount()
    }
  })
})

describe('OaNumberField 金额/数值与步进', () => {
  it('渲染前后缀、右对齐等宽字体与步进加减且尊重 min/max', async () => {
    const num = ref(10)
    const m = mountComp(() => h(OaNumberField, {
      modelValue: num.value,
      'onUpdate:modelValue': (v: number | null) => { num.value = v ?? 0 },
      prefix: '¥',
      suffix: '元',
      min: 0,
      max: 12,
      step: 2,
      stepper: true,
    }))

    expect(m.host.querySelector('.oanf-pre')?.textContent).toBe('¥')
    expect(m.host.querySelector('.oanf-suf')?.textContent).toBe('元')
    const inp = m.host.querySelector<HTMLInputElement>('input')!
    expect(inp.classList.contains('tabular-nums')).toBe(true)
    expect(inp.classList.contains('text-right')).toBe(true)

    const [dec, inc] = [...m.host.querySelectorAll<HTMLButtonElement>('.oanf-step')]
    inc!.click()
    await nextTick()
    expect(num.value).toBe(12)
    inc!.click()
    await nextTick()
    expect(num.value).toBe(12) // clamped to max

    dec!.click()
    await nextTick()
    expect(num.value).toBe(10)
    m.unmount()
  })
})

describe('OaSwitch 行内开关', () => {
  it('切换布尔值并更新文本; 禁用时不响应点击', async () => {
    const on = ref(false)
    const m = mountComp(() => h(OaSwitch, {
      modelValue: on.value,
      'onUpdate:modelValue': (v: boolean) => { on.value = v },
      onText: '启用',
      offText: '停用',
    }))

    const sw = m.host.querySelector<HTMLButtonElement>('button[role="switch"]')!
    expect(sw.getAttribute('type')).toBe('button')
    expect(sw.getAttribute('aria-checked')).toBe('false')
    expect(m.host.textContent).toContain('停用')

    sw.click()
    await nextTick()
    expect(on.value).toBe(true)
    expect(sw.getAttribute('aria-checked')).toBe('true')
    expect(m.host.textContent).toContain('启用')
    m.unmount()

    const dis = ref(false)
    const dm = mountComp(() => h(OaSwitch, {
      modelValue: dis.value,
      'onUpdate:modelValue': (v: boolean) => { dis.value = v },
      disabled: true,
    }))
    const disSw = dm.host.querySelector<HTMLButtonElement>('button[role="switch"]')!
    expect(disSw.disabled).toBe(true)
    disSw.click()
    await nextTick()
    expect(dis.value).toBe(false)
    dm.unmount()
  })
})

describe('BankManualModal 凭证栅格标杆闭环', () => {
  it('渲染凭证栅格 + 分段器 + 金额前后缀; 空提交显红框报错胶囊; 合法提交关窗; 二次打开重置', async () => {
    const open = ref(true)
    const initLen = BANK_FLOWS.length
    const firstAcc = BANK_ACCOUNTS[0]!.name
    const m = mountWithPinia(() => h(BankManualModal, {
      open: open.value,
      'onUpdate:open': (v: boolean) => { open.value = v },
    }))

    await nextTick()
    // 凭证栅格与差异化控件到位
    expect(m.host.querySelector('.oa-vgrid')).not.toBeNull()
    expect(m.host.querySelector('.oa-seg')).not.toBeNull()
    expect(m.host.querySelector('.oanf-pre')?.textContent).toBe('¥')
    expect(m.host.querySelector('.oanf-suf')?.textContent).toBe('元')

    // 空提交触发格内报错胶囊，不关窗、不落库
    const submitBtn = [...m.host.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => b.textContent?.includes('录入这笔'))!
    submitBtn.click()
    await nextTick()
    expect(open.value).toBe(true)
    expect(BANK_FLOWS.length).toBe(initLen)
    expect(m.host.querySelectorAll('.oa-vcell.is-error').length).toBeGreaterThanOrEqual(3)

    // 切换收支方向分段器到「收入」
    const segBtns = m.host.querySelectorAll<HTMLButtonElement>('button.oa-seg-btn')
    segBtns[1]!.click()
    await nextTick()
    expect(segBtns[1]!.getAttribute('aria-checked')).toBe('true')

    // 填写金额
    const amtInp = m.host.querySelector<HTMLInputElement>('.oanf-inp')!
    amtInp.value = '1234.56'
    amtInp.dispatchEvent(new Event('input'))
    await nextTick()

    // 选择对公账户
    const accInp = m.host.querySelector<HTMLInputElement>('.oas-inp')!
    accInp.dispatchEvent(new FocusEvent('focus'))
    await nextTick()
    const accOpt = [...m.host.querySelectorAll<HTMLElement>('.oa-opt')]
      .find((o) => o.textContent?.trim() === firstAcc)!
    accOpt.dispatchEvent(new MouseEvent('mousedown'))
    await nextTick()

    // 填写对方户名与摘要
    const textInps = [...m.host.querySelectorAll<HTMLInputElement>('.oa-vcell .inp')]
    const payerInp = textInps.find((i) => i.placeholder.includes('对方户名'))!
    const summaryInp = textInps.find((i) => i.placeholder.includes('摘要'))!
    payerInp.value = '测试客户甲'
    payerInp.dispatchEvent(new Event('input'))
    summaryInp.value = '工单03回款测试'
    summaryInp.dispatchEvent(new Event('input'))
    await nextTick()

    // 提交成功 → 落库 + 关窗 (等待 Drawer 完全卸载, 避免同 tick false→true 被 watcher 合并)
    submitBtn.click()
    await nextTick()
    await nextTick()
    await nextTick()
    expect(open.value).toBe(false)
    expect(m.host.querySelector('.oa-vgrid')).toBeNull()
    expect(BANK_FLOWS.length).toBe(initLen + 1)
    expect(BANK_FLOWS[0]!.dir).toBe(FLOW_DIRS.income)
    expect(BANK_FLOWS[0]!.amount).toBe(1234.56)
    expect(BANK_FLOWS[0]!.payer).toBe('测试客户甲')
    expect(BANK_FLOWS[0]!.summary).toBe('工单03回款测试')
    expect(BANK_FLOWS[0]!.account).toBe(firstAcc)

    // 二次打开 → 重置初值、清报错胶囊
    open.value = true
    await nextTick()
    await nextTick()
    expect(m.host.querySelectorAll('.oa-vcell.is-error').length).toBe(0)
    expect(m.host.querySelector<HTMLInputElement>('.oanf-inp')!.value).toBe('0')
    expect(m.host.querySelectorAll<HTMLButtonElement>('button.oa-seg-btn')[0]!.getAttribute('aria-checked')).toBe('true')

    // dirty 判脏闭环: 改动对方户名后按 Esc 触发放弃修改确认框
    const payerAfterReset = [...m.host.querySelectorAll<HTMLInputElement>('.oa-vcell .inp')]
      .find((i) => i.placeholder.includes('对方户名'))!
    payerAfterReset.value = '未保存内容'
    payerAfterReset.dispatchEvent(new Event('input'))
    await nextTick()
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await nextTick()
    expect(document.querySelector('[role="alertdialog"]')).not.toBeNull()
    expect(open.value).toBe(true)

    // 恢复测试污染的台账
    BANK_FLOWS.shift()
    m.unmount()
  })
})
