// @vitest-environment jsdom
// ADR 0029 第二轮 Slice B: 清零 8 个组件 15 处原生日期输入 (ctrl.no-native-date-input)
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, nextTick, ref } from 'vue'
import SupplierAgreementFields from '@/components/SupplierAgreementFields.vue'
import type { SupplierAgreement } from '@/data/suppliers'

const TARGET_FILES = [
  'src/views/base-operating/BasePayrollPayBatchPanel.vue',
  'src/components/ArInvoiceCorrectModal.vue',
  'src/components/ArInvoiceModal.vue',
  'src/components/BaseInternalSettlePanel.vue',
  'src/components/BaseOperatingTaskDetailDrawer.vue',
  'src/components/FinExpensePanel.vue',
  'src/components/ReimDetailDrawer.vue',
  'src/components/SupplierAgreementFields.vue',
]

afterEach(() => {
  document.body.innerHTML = ''
})

describe('Round2 Slice B: 8 个组件清零原生日期输入', () => {
  it('全部 8 个文件不含原生 type="date|month|datetime-local|time" 并已改用 OaDateField', () => {
    const nativeRe = /<input\b[^>]*type=["'](?:date|month|datetime-local|time)["']/i
    for (const rel of TARGET_FILES) {
      const src = readFileSync(resolve(process.cwd(), rel), 'utf8')
      expect(src, `${rel} 仍存在原生日期输入`).not.toMatch(nativeRe)
      expect(src, `${rel} 未引入 OaDateField`).toContain('<OaDateField')
    }
  })

  it('SupplierAgreementFields 签署日期改用 OaDateField 并保留锁定禁用态', async () => {
    const row: SupplierAgreement = {
      id: 'ag-1',
      agreementNo: 'FW-01',
      signedOn: '2026-12-01',
      def: false,
      remark: '',
      boundBills: ['JS-01'],
    }
    const list = ref<SupplierAgreement[]>([{ ...row }])
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp(SupplierAgreementFields, {
      modelValue: list.value,
      'onUpdate:modelValue': (v: SupplierAgreement[]) => { list.value = v },
      original: [row],
    })
    app.mount(host)
    await nextTick()

    const combo = host.querySelector<HTMLElement>('[role="combobox"]')
    expect(combo, '未渲染 OaDateField combobox').toBeTruthy()
    expect(combo!.textContent).toContain('2026-12-01')
    expect(combo!.getAttribute('aria-disabled')).toBe('true')
    // 禁用态点击不打开弹层
    combo!.click()
    await nextTick()
    expect(document.body.querySelector('[data-testid="oa-date-popover"]')).toBeNull()
    app.unmount()
  })
})
