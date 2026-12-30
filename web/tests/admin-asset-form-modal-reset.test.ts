// @vitest-environment jsdom
// 行政资产登记/编辑弹窗「打开即重置」行为测试 (2026-11-13 薪酬修毛病刀复核):
// 旧实现 = `watch(() => props.editId)` 管换行 + `watch(open)` 只管新增态 (if (v && !editId))。
// 漏的一格: 编辑同一行 → 改一半 → 取消 → 再点编辑同一行 (editId 没变、open 又因 !editId 被挡),
// 上次的半截改动原样残留。现改为 useResetOnOpen(open, factory): 每次打开先抹初值再按 editId 回填。
// 仓内无 @vue/test-utils: createApp 挂宿主壳 (payroll-item-modal-reset.test.ts 同款)。
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@/api/http')>()
  return {
    ...actual,
    get: vi.fn(async () => ({ code: 'OK', message: 'ok', data: { rows: { rows: [], total: 0, page: 1, size: 20 } } })),
    post: vi.fn(async () => ({ code: 'OK', message: 'ok', data: {} })),
  }
})

import { createApp, defineComponent, h, nextTick, ref } from 'vue'
import type { Component, Ref } from 'vue'
import AdminAssetFormModal from '@/components/AdminAssetFormModal.vue'
import { ADM_ROWS } from '@/data/adminasset'
import { flushPromises } from './helpers/flushPromises'

interface Host {
  host: HTMLElement
  open: Ref<boolean>
  editId: Ref<string>
  unmount: () => void
}

function mountModal(): Host {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const open = ref(false)
  const editId = ref('')
  const Shell = defineComponent(() => () => h(AdminAssetFormModal as Component, {
    open: open.value,
    'onUpdate:open': (v: boolean) => { open.value = v },
    editId: editId.value,
  }))
  const app = createApp(Shell)
  app.mount(host)
  return { host, open, editId, unmount: () => { app.unmount(); host.remove() } }
}

const assetNoInput = (host: HTMLElement): HTMLInputElement =>
  host.querySelector<HTMLInputElement>('input[placeholder="如 ZC-2026-0001"]')!
const remarkInput = (host: HTMLElement): HTMLTextAreaElement =>
  host.querySelector<HTMLTextAreaElement>('textarea')!

async function typeInto(el: HTMLInputElement | HTMLTextAreaElement, value: string): Promise<void> {
  el.value = value
  el.dispatchEvent(new Event('input'))
  await nextTick()
}

async function cancel(host: HTMLElement): Promise<void> {
  const btn = [...host.querySelectorAll('button')].find((b) => b.textContent?.trim() === '取消')
  expect(btn, '未找到「取消」按钮').toBeTruthy()
  btn!.click()
  await flushPromises()
}

afterEach(() => {
  document.body.innerHTML = ''
  ADM_ROWS.rows = []
})

describe('AdminAssetFormModal 打开即重置', () => {
  it('新增 → 填一半 → 取消 → 再点新增 = 空白', async () => {
    const m = mountModal()
    m.open.value = true
    await flushPromises()
    await typeInto(assetNoInput(m.host), 'ZC-001')
    await typeInto(remarkInput(m.host), '半截备注')

    await cancel(m.host)
    m.open.value = true
    await flushPromises()
    expect(assetNoInput(m.host).value).toBe('')
    expect(remarkInput(m.host).value).toBe('')
    m.unmount()
  })

  it('编辑同一行 改一半 → 取消 → 再打开 = 回到该行原值 (旧实现残留半截改动)', async () => {
    ADM_ROWS.rows = [{
      id: '7', assetNo: 'ZC-0007', assetName: '联想笔记本', category: 1, categoryText: '办公设备',
      status: 2, statusText: '闲置', holderEmployeeId: '', holderName: '',
      remark: '原始备注',
    }]
    const m = mountModal()
    m.editId.value = '7'
    m.open.value = true
    await flushPromises()
    expect(assetNoInput(m.host).value).toBe('ZC-0007')
    await typeInto(remarkInput(m.host), '改了一半就取消')

    await cancel(m.host)
    m.open.value = true // 父层再点编辑同一行: editId 没变
    await flushPromises()
    expect(remarkInput(m.host).value).toBe('原始备注')
    expect(assetNoInput(m.host).value).toBe('ZC-0007')
    m.unmount()
  })

  it('编辑 A → 关 → 编辑 B = 显示 B (换行路径)', async () => {
    ADM_ROWS.rows = [
      {
        id: '1', assetNo: 'ZC-0001', assetName: '甲资产', category: 1, categoryText: '办公设备',
        status: 2, statusText: '闲置', holderEmployeeId: '', holderName: '',
        remark: 'A 备注',
      },
      {
        id: '2', assetNo: 'ZC-0002', assetName: '乙资产', category: 1, categoryText: '办公设备',
        status: 2, statusText: '闲置', holderEmployeeId: '', holderName: '',
        remark: 'B 备注',
      },
    ]
    const m = mountModal()
    m.editId.value = '1'
    m.open.value = true
    await flushPromises()
    expect(assetNoInput(m.host).value).toBe('ZC-0001')

    await cancel(m.host)
    m.editId.value = '2'
    m.open.value = true
    await flushPromises()
    expect(assetNoInput(m.host).value).toBe('ZC-0002')
    expect(remarkInput(m.host).value).toBe('B 备注')
    m.unmount()
  })
})
