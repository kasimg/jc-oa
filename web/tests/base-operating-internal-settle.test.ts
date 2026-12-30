// @vitest-environment jsdom
// 基地经营 Ticket 05 前端单元测试与接线验证：
// ① data/baseOperatingInternalSettle.ts 月单列表/可选项/详情/留痕/保存/软删除契约
// ② @/biz/money settleLine 与后端 OaMoneyUtils 精度边界对齐
// ③ BaseInternalSettlePanel / Drawer / LineDrawer / LogsDrawer 与双入口（基地经营页 & 项目详情页）接线与红线检查
import { createApp, nextTick, ref } from 'vue'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating'))

import { settleLine } from '@/biz/money'
import BaseInternalSettleDrawer from '@/components/BaseInternalSettleDrawer.vue'
import BaseInternalSettleLineDrawer from '@/components/BaseInternalSettleLineDrawer.vue'
import {
  INTERNAL_SETTLE_HEADERS,
  deleteInternalSettleLine,
  fetchInternalSettleDetail,
  fetchInternalSettleLogs,
  fetchInternalSettleOptions,
  internalSettleStatusBadge,
  loadInternalSettlements,
  saveInternalSettleLine,
  type InternalSettleDetail,
  type InternalSettleLine,
  type InternalSettleMountedDetail,
} from '@/data/baseOperatingInternalSettle'
import { clearToasts, toasts } from '@/stores/toast'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('基地内部结算 Ticket 05 · data/baseOperatingInternalSettle 契约', () => {
  it('月单列表、可选项、详情、留痕、保存（自动建单）与软删除（末行转未结算）全链路', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      if (url.includes('/internal-settlement/list')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                id: null,
                projectId: '1',
                projectCode: 'PRJ-01',
                projectName: '语音标注项目',
                baseId: '10',
                baseName: '常州基地',
                attributionMonth: '2026-12',
                activeLineCount: 0,
                amountTotal: '0.00',
                status: 'UNSETTLED',
                statusText: '未结算',
                mountedCount: 1,
                canEdit: true,
              },
              {
                id: '88',
                projectId: '2',
                projectCode: 'PRJ-02',
                projectName: '文本项目',
                baseId: '10',
                baseName: '常州基地',
                attributionMonth: '2026-12',
                activeLineCount: 1,
                amountTotal: '0.00',
                status: 'SETTLED_ZERO',
                statusText: '已结算 0 元',
                mountedCount: 1,
                canEdit: true,
              },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/internal-settlement/options')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                projects: [{ id: '1', code: 'PRJ-01', name: '语音标注项目' }],
                bases: [{ id: '10', baseName: '常州基地', code: 'BS-A' }],
                mountedDetails: [
                  {
                    detailId: '801',
                    projectId: '1',
                    projectCode: 'PRJ-01',
                    projectName: '语音标注项目',
                    baseId: '10',
                    baseName: '常州基地',
                    stage: '标注',
                    dataType: '语音转写',
                    unit: '条',
                    queue: '',
                    comboText: '语音转写/条/标注',
                    baseApPrice: '0.0055',
                    refDailyQty: '0',
                    taskCount: 0,
                    activeLineCount: 0,
                  },
                ],
              },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/internal-settlement/detail')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                header: {
                  id: '99',
                  projectId: '1',
                  projectCode: 'PRJ-01',
                  projectName: '语音标注项目',
                  baseId: '10',
                  baseName: '常州基地',
                  attributionMonth: '2026-12',
                  activeLineCount: 1,
                  amountTotal: '5.50',
                  status: 'SETTLED',
                  statusText: '已结算',
                  mountedCount: 1,
                  canEdit: true,
                },
                mountedDetails: [],
                lines: [],
                logs: [],
                canEdit: true,
              },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/internal-settlement/logs')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                id: '1',
                settlementId: '99',
                lineId: '501',
                action: 'CREATE_LINE',
                actionText: '新增明细',
                reason: '录入内部结算明细',
                beforeSnapshot: null,
                afterSnapshot: '{"lineAmount":"5.50"}',
                headerTotalBefore: '0.00',
                headerTotalAfter: '5.50',
                operatorId: '1',
                operatorName: '基地负责人',
                createdAt: '2026-12-20 10:00',
              },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/internal-settlement/line/save')) {
        expect(init?.method).toBe('POST')
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            header: {
              id: '99',
              projectId: '1',
              projectCode: 'PRJ-01',
              projectName: '语音标注项目',
              baseId: '10',
              baseName: '常州基地',
              attributionMonth: '2026-12',
              activeLineCount: 1,
              amountTotal: '5.50',
              status: 'SETTLED',
              statusText: '已结算',
              mountedCount: 1,
              canEdit: true,
            },
            mountedDetails: [],
            lines: [],
            logs: [],
            canEdit: true,
          },
        }))
      }
      if (url.includes('/internal-settlement/line/delete')) {
        expect(init?.method).toBe('POST')
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            header: {
              id: '99',
              projectId: '1',
              projectCode: 'PRJ-01',
              projectName: '语音标注项目',
              baseId: '10',
              baseName: '常州基地',
              attributionMonth: '2026-12',
              activeLineCount: 0,
              amountTotal: '0.00',
              status: 'UNSETTLED',
              statusText: '未结算',
              mountedCount: 1,
              canEdit: true,
            },
            mountedDetails: [],
            lines: [],
            logs: [],
            canEdit: true,
          },
        }))
      }
      throw new Error(`unexpected url ${url}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    expect(fetchMock.mock.calls.some(([u]) => String(u).includes('/api/api/'))).toBe(false)
    const list = await loadInternalSettlements({ baseId: '10', ym: '2026-12' })
    expect(list).toHaveLength(2)
    expect(INTERNAL_SETTLE_HEADERS[0]?.statusText).toBe('未结算')
    expect(INTERNAL_SETTLE_HEADERS[1]?.statusText).toBe('已结算 0 元')
    expect(internalSettleStatusBadge('UNSETTLED')).toBe('mute')
    expect(internalSettleStatusBadge('SETTLED_ZERO')).toBe('warn')
    expect(internalSettleStatusBadge('SETTLED')).toBe('up')

    const opts = await fetchInternalSettleOptions({ baseId: '10', projectCode: 'PRJ-01', ym: '2026-12' })
    expect(opts.mountedDetails[0]?.refDailyQty).toBe('0')

    const detail = await fetchInternalSettleDetail({ projectCode: 'PRJ-01', baseId: '10', ym: '2026-12' })
    expect(detail.header.amountTotal).toBe('5.50')

    const logs = await fetchInternalSettleLogs({ settlementId: '99' })
    expect(logs[0]?.actionText).toBe('新增明细')

    const saved = await saveInternalSettleLine({
      projectCode: 'PRJ-01',
      baseId: '10',
      attributionMonth: '2026-12',
      pricingDetailId: '801',
      approvedQty: '1000',
      unitPrice: '0.0055',
      coef: 100,
      bonus: '0',
    })
    expect(saved.header.status).toBe('SETTLED')

    const deleted = await deleteInternalSettleLine({ lineId: '501', reason: '录错月份删除' })
    expect(deleted.header.status).toBe('UNSETTLED')
    expect(deleted.header.statusText).toBe('未结算')

    for (const [u] of fetchMock.mock.calls) {
      expect(String(u)).toMatch(/^\/api\/base-operating\/internal-settlement\//)
    }
    vi.unstubAllGlobals()
  })

  it('前端金额试算与 ADR-0005 / 后端 OaMoneyUtils 零容差一致', () => {
    expect(settleLine({ qty: '1000', price: '0.0055', coef: 100, bonus: '0' }).finalAmount).toBe('5.50')
    expect(settleLine({ qty: '1', price: '1.0050', coef: 50, bonus: '0' }).finalAmount).toBe('0.50')
    expect(settleLine({ qty: '1', price: '1.0050', coef: 100, bonus: '0' }).finalAmount).toBe('1.01')
    expect(settleLine({ qty: '0', price: '0', coef: 100, bonus: '0.005' }).finalAmount).toBe('0.01')
  })
})

describe('基地内部结算 Ticket 05 · 双入口接线与前端红线守卫', () => {
  it('基地经营页与项目详情页均已接入内部结算页签，且严守 useFormDirty / useResetOnOpen / settleLine 单源', () => {
    const baseOperatingPage = src('views/base-operating/index.vue')
    expect(baseOperatingPage).toContain('BaseInternalSettlePanel')
    expect(baseOperatingPage).toContain("key: 'internalSettle'")

    const projectPage = src('views/project/index.vue')
    expect(projectPage).toContain('BaseInternalSettlePanel')
    const projectDetailTabs = src('views/project/projectDetailTabs.ts')
    expect(projectDetailTabs).toContain("name: 'baseInternalSettle'")

    const panel = src('components/BaseInternalSettlePanel.vue')
    expect(panel).toContain("PT['baseoperating.task']")
    expect(panel).toContain("PT['project.price']")
    expect(panel).toContain('BaseInternalSettleDrawer')

    const drawer = src('components/BaseInternalSettleDrawer.vue')
    expect(drawer).toContain('useFormDirty')
    expect(drawer).toContain('useResetOnOpen')
    expect(drawer).toContain('BaseInternalSettleLogsDrawer')
    expect(drawer).toContain('SETTLED_ZERO')

    const lineDrawer = src('components/BaseInternalSettleLineDrawer.vue')
    expect(lineDrawer).toContain('useFormDirty')
    expect(lineDrawer).toContain('useResetOnOpen')
    expect(lineDrawer).toContain('settleLine')
    expect(lineDrawer).toContain('更正内部结算明细须填写原因')
  })
})

const SAMPLE_MOUNTED: InternalSettleMountedDetail[] = [
  {
    detailId: '801',
    projectId: '1',
    projectCode: 'PRJ-01',
    projectName: '语音标注项目',
    baseId: '10',
    baseName: '常州基地',
    stage: '标注',
    dataType: '语音转写',
    unit: '条',
    queue: '',
    comboText: '语音转写/条/标注',
    baseApPrice: '0.0055',
    refDailyQty: '100',
    taskCount: 1,
    activeLineCount: 1,
  },
]

const SAMPLE_LINE: InternalSettleLine = {
  id: '501',
  settlementId: '99',
  pricingDetailId: '801',
  stage: '标注',
  dataType: '语音转写',
  unit: '条',
  queue: '',
  comboText: '语音转写/条/标注',
  refDailyQty: '100',
  snapshotRefDailyQty: '100',
  approvedQty: '100',
  unitPrice: '0.0055',
  coef: 100,
  bonus: '0.00',
  rawAmount: '0.55',
  lineAmount: '0.55',
  ruleVersion: 'MONEY_RULE_V1',
  remark: '原备注',
  updatedAt: '2026-12-20 10:00',
}

function makeDetail(line: InternalSettleLine): InternalSettleDetail {
  return {
    header: {
      id: '99',
      projectId: '1',
      projectCode: 'PRJ-01',
      projectName: '语音标注项目',
      baseId: '10',
      baseName: '常州基地',
      attributionMonth: '2026-12',
      activeLineCount: 1,
      amountTotal: line.lineAmount,
      status: 'SETTLED',
      statusText: '已结算',
      mountedCount: 1,
      canEdit: true,
    },
    mountedDetails: SAMPLE_MOUNTED,
    lines: [line],
    logs: [],
    canEdit: true,
  }
}

function setFieldValue(el: HTMLInputElement | HTMLTextAreaElement, value: string): void {
  el.value = value
  el.dispatchEvent(new Event('input', { bubbles: true }))
}

function findNumberInputs(root: HTMLElement): HTMLInputElement[] {
  return Array.from(root.querySelectorAll<HTMLInputElement>('input[data-field="approvedQty"], input[data-field="unitPrice"], input[data-field="coef"], input[data-field="bonus"], input[type="number"]'))
}

describe('基地内部结算明细抽屉交互回归（修改明细保存不静默失败）', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    clearToasts()
    document.body.innerHTML = ''
  })

  it('从月单抽屉点「更正」修改数量/单价/系数/奖惩并填原因后保存，正常发请求并弹成功提示', async () => {
    const savedBodies: Record<string, unknown>[] = []
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      if (url.includes('/internal-settlement/detail')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: { rows: [makeDetail(SAMPLE_LINE)], hiddenColumns: {} },
        }))
      }
      if (url.includes('/internal-settlement/line/save')) {
        const body = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>
        savedBodies.push(body)
        return new Response(JSON.stringify({
          code: 'OK',
          data: makeDetail({
            ...SAMPLE_LINE,
            approvedQty: String(body.approvedQty),
            unitPrice: String(body.unitPrice),
            coef: Number(body.coef),
            bonus: String(body.bonus),
            lineAmount: '1.66',
          }),
        }))
      }
      throw new Error(`unexpected url ${url}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    const errors: unknown[] = []
    const open = ref(true)
    const changed = vi.fn()
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({
      components: { BaseInternalSettleDrawer },
      setup: () => ({ open, changed }),
      template: `
        <BaseInternalSettleDrawer
          v-model:open="open"
          settlement-id="99"
          project-code="PRJ-01"
          base-id="10"
          ym="2026-12"
          @changed="changed"
        />
      `,
    })
    app.directive('oa-tip', {})
    app.config.errorHandler = (err) => { errors.push(err) }
    app.mount(host)

    await new Promise((r) => setTimeout(r, 20))
    await nextTick()

    const editBtn = Array.from(host.querySelectorAll('button')).find(
      (b) => b.getAttribute('aria-label') === '更正',
    )
    expect(editBtn).toBeTruthy()
    editBtn!.click()
    await nextTick()
    await nextTick()

    const inputs = findNumberInputs(host)
    expect(inputs).toHaveLength(4)
    setFieldValue(inputs[0]!, '120')
    setFieldValue(inputs[1]!, '0.0055')
    setFieldValue(inputs[2]!, '90')
    setFieldValue(inputs[3]!, '1.07')
    const textarea = host.querySelector<HTMLTextAreaElement>('textarea')
    expect(textarea).not.toBeNull()
    setFieldValue(textarea!, '复核后更正完成量与奖惩')
    await nextTick()

    const saveBtn = Array.from(host.querySelectorAll('button')).find((b) => b.textContent?.includes('保存更正'))
    expect(saveBtn).toBeTruthy()
    saveBtn!.click()
    await new Promise((r) => setTimeout(r, 20))
    await nextTick()

    expect(errors).toEqual([])
    expect(savedBodies).toHaveLength(1)
    expect(savedBodies[0]).toMatchObject({
      lineId: '501',
      projectCode: 'PRJ-01',
      baseId: '10',
      attributionMonth: '2026-12',
      pricingDetailId: '801',
      approvedQty: '120',
      unitPrice: '0.0055',
      coef: 90,
      bonus: '1.07',
      reason: '复核后更正完成量与奖惩',
    })
    expect(toasts.some((t) => t.kind === 'ok' && t.msg === '已更正内部结算明细')).toBe(true)
    expect(changed).toHaveBeenCalledTimes(1)

    app.unmount()
  })

  it('修改数值后漏填更正原因或清空系数时，必须显式报错且不发请求', async () => {
    const fetchMock = vi.fn()
    vi.stubGlobal('fetch', fetchMock)

    const errors: unknown[] = []
    const open = ref(false)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({
      components: { BaseInternalSettleLineDrawer },
      setup: () => ({ open, mounted: SAMPLE_MOUNTED, editLine: SAMPLE_LINE }),
      template: `
        <BaseInternalSettleLineDrawer
          v-model:open="open"
          project-code="PRJ-01"
          base-id="10"
          attribution-month="2026-12"
          :mounted-details="mounted"
          :edit-line="editLine"
        />
      `,
    })
    app.config.errorHandler = (err) => { errors.push(err) }
    app.mount(host)

    open.value = true
    await nextTick()
    await nextTick()

    const inputs = findNumberInputs(host)
    setFieldValue(inputs[0]!, '150')
    await nextTick()

    const saveBtn = Array.from(host.querySelectorAll('button')).find((b) => b.textContent?.includes('保存更正'))!
    saveBtn.click()
    await nextTick()

    expect(errors).toEqual([])
    expect(fetchMock).not.toHaveBeenCalled()
    expect(toasts.some((t) => t.kind === 'err' && t.msg === '更正内部结算明细须填写原因')).toBe(true)
    expect(host.textContent).toContain('更正内部结算明细须填写原因')

    // 清空系数并填原因 -> 必须拦截，不得按 Number('') === 0 放行
    clearToasts()
    setFieldValue(inputs[2]!, '')
    const textarea = host.querySelector<HTMLTextAreaElement>('textarea')!
    setFieldValue(textarea, '更正系数')
    await nextTick()
    saveBtn.click()
    await nextTick()

    expect(errors).toEqual([])
    expect(fetchMock).not.toHaveBeenCalled()
    expect(toasts.some((t) => t.kind === 'err' && t.msg === '系数须为 0 至 100 的整数')).toBe(true)

    app.unmount()
  })

  it('极小高精度单价（如 0.0000005）修改后保持十进制原串上送，不转科学计数法', async () => {
    const savedBodies: Record<string, unknown>[] = []
    const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input)
      if (url.includes('/internal-settlement/list')) {
        return new Response(JSON.stringify({ code: 'OK', data: { rows: [], hiddenColumns: {} } }))
      }
      if (url.includes('/internal-settlement/line/save')) {
        const body = JSON.parse(String(init?.body ?? '{}')) as Record<string, unknown>
        savedBodies.push(body)
        return new Response(JSON.stringify({ code: 'OK', data: makeDetail(SAMPLE_LINE) }))
      }
      throw new Error(`unexpected url ${url}`)
    })
    vi.stubGlobal('fetch', fetchMock)

    const errors: unknown[] = []
    const open = ref(false)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({
      components: { BaseInternalSettleLineDrawer },
      setup: () => ({ open, mounted: SAMPLE_MOUNTED, editLine: SAMPLE_LINE }),
      template: `
        <BaseInternalSettleLineDrawer
          v-model:open="open"
          project-code="PRJ-01"
          base-id="10"
          attribution-month="2026-12"
          :mounted-details="mounted"
          :edit-line="editLine"
        />
      `,
    })
    app.config.errorHandler = (err) => { errors.push(err) }
    app.mount(host)

    open.value = true
    await nextTick()
    await nextTick()

    const inputs = findNumberInputs(host)
    setFieldValue(inputs[1]!, '0.0000005')
    const textarea = host.querySelector<HTMLTextAreaElement>('textarea')!
    setFieldValue(textarea, '调整为极小高精度单价')
    await nextTick()

    const saveBtn = Array.from(host.querySelectorAll('button')).find((b) => b.textContent?.includes('保存更正'))!
    saveBtn.click()
    await new Promise((r) => setTimeout(r, 20))
    await nextTick()

    expect(errors).toEqual([])
    expect(savedBodies).toHaveLength(1)
    expect(savedBodies[0]?.unitPrice).toBe('0.0000005')

    app.unmount()
  })

  it('后端保存失败时，toast 与抽屉横幅均展示拒因且保持抽屉打开', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/internal-settlement/line/save')) {
        return new Response(JSON.stringify({
          code: 'BASEOP-1058',
          message: '更正内部结算明细须填写原因',
          data: null,
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: { rows: [], hiddenColumns: {} } }))
    })
    vi.stubGlobal('fetch', fetchMock)

    const errors: unknown[] = []
    const open = ref(false)
    const host = document.createElement('div')
    document.body.appendChild(host)
    const app = createApp({
      components: { BaseInternalSettleLineDrawer },
      setup: () => ({ open, mounted: SAMPLE_MOUNTED, editLine: SAMPLE_LINE }),
      template: `
        <BaseInternalSettleLineDrawer
          v-model:open="open"
          project-code="PRJ-01"
          base-id="10"
          attribution-month="2026-12"
          :mounted-details="mounted"
          :edit-line="editLine"
        />
      `,
    })
    app.config.errorHandler = (err) => { errors.push(err) }
    app.mount(host)

    open.value = true
    await nextTick()
    await nextTick()

    const textarea = host.querySelector<HTMLTextAreaElement>('textarea')!
    setFieldValue(textarea, '更正测试')
    await nextTick()

    const saveBtn = Array.from(host.querySelectorAll('button')).find((b) => b.textContent?.includes('保存更正'))!
    saveBtn.click()
    await new Promise((r) => setTimeout(r, 20))
    await nextTick()

    expect(errors).toEqual([])
    expect(open.value).toBe(true)
    expect(toasts.some((t) => t.kind === 'err' && t.msg === '更正内部结算明细须填写原因')).toBe(true)
    expect(host.textContent).toContain('更正内部结算明细须填写原因')

    app.unmount()
  })
})
