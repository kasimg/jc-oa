// @vitest-environment jsdom
// 基地支出 Ticket 11 前端单元测试与接线验证：
// ① data/baseOperatingExpense.ts AP 付款待办加载、差额筛选、追加正负流水、停止/恢复跟进、财务软作废与 CSV 导出
// ② ApBaseExpenseTodoPanel / ApBaseExpensePayDrawer / views/ap/index.vue / BaseExpenseDetailDrawer / BaseExpensePanel 接线与红线检查
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating,approval,system,settle,reim'))

import {
  BASE_EXPENSE_AP_TODOS,
  BASE_EXPENSE_AP_TOTALS,
  BASE_EXPENSE_PAYMENT_STATES,
  OPERATING_EXPENSES,
  OPERATING_EXPENSE_TOTALS,
  addBaseExpensePayment,
  baseExpenseLedgerCsv,
  loadBaseExpenseApTodo,
  loadOperatingExpenses,
  setBaseExpenseFollowUp,
  voidPayableExpense,
} from '@/data/baseOperatingExpense'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('基地支出 Ticket 11 · AP 待办、收付流水与财务软作废数据层', () => {
  it('加载 AP 待办、追加收付流水、切换跟进、财务软作废与差额导出全链路', async () => {
    const apRows = [
      {
        id: '201',
        code: 'BEXAP0001',
        baseId: '10',
        baseName: '常州基地',
        categoryId: '5',
        categoryName: '房租',
        needPayment: true,
        modeText: '需付款',
        amount: '30000.00',
        occurredOn: '2026-11-05',
        attributionMonth: '2026-11',
        reason: '11月场地房租',
        attachments: [],
        approvalFormId: '701',
        payerEntity: '镇江嘉创',
        payeeName: '园区物业',
        payeeBank: '招行',
        payeeAccount: '62140001',
        expectedPayDate: '2026-11-20',
        applicantName: '张三',
        approvedAt: '2026-11-06 09:00:00',
        operatorName: '',
        recordedAt: '',
        voided: false,
        voidReason: '',
        voidedByName: '',
        voidedAt: '',
        followUpStopped: false,
        followUpNote: '',
        followUpAt: '',
        netPaid: '28000.00',
        diffAmount: '-2000.00',
        paymentCount: 1,
        paymentStatus: BASE_EXPENSE_PAYMENT_STATES.underpaid,
        inTodo: true,
      },
    ]

    const detailPayload = {
      ...apRows[0],
      frozen: true,
      payments: [
        {
          id: '9001',
          expenseId: '201',
          baseId: '10',
          paidOn: '2026-11-10',
          amount: '28000.00',
          payAccount: '工行-001',
          attachments: [],
          remark: '首期付款',
          serialNo: 'SN-WEB-1',
          createdByName: '财务甲',
          createdAt: '2026-11-10 14:00:00',
        },
      ],
      logs: [],
    }

    const calls: string[] = []
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      calls.push(url)
      if (url.includes('/base-operating/expense/ap-todo')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: apRows,
            hiddenColumns: {},
            approvedTotal: '30000.00',
            netPaidTotal: '28000.00',
            diffTotal: '-2000.00',
            activeTodoCount: 1,
          },
        }))
      }
      if (url.includes('/base-operating/expense/list')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: apRows,
            hiddenColumns: {},
            payableTotal: '30000.00',
            filingTotal: '0.00',
            netPaidTotal: '28000.00',
          },
        }))
      }
      return new Response(JSON.stringify({ code: 'OK', data: detailPayload }))
    })
    vi.stubGlobal('fetch', fetchMock)

    await loadOperatingExpenses({ baseId: '10', hasDiff: 'true' })
    expect(OPERATING_EXPENSES).toHaveLength(1)
    expect(OPERATING_EXPENSE_TOTALS.netPaidTotal).toBe('28000.00')

    await loadBaseExpenseApTodo({ includeStopped: false, includeSettled: false })
    expect(BASE_EXPENSE_AP_TODOS).toHaveLength(1)
    expect(BASE_EXPENSE_AP_TODOS[0]?.diffAmount).toBe('-2000.00')
    expect(BASE_EXPENSE_AP_TOTALS.activeTodoCount).toBe(1)

    const added = await addBaseExpensePayment({
      expenseId: '201',
      paidOn: '2026-11-12',
      amount: '-500.00',
      payAccount: '工行-001',
      serialNo: 'SN-WEB-2',
      remark: '退款冲减',
      attachments: [],
    })
    expect(added.payments).toHaveLength(1)
    expect(calls.some((c) => c.includes('/base-operating/expense/payment/add'))).toBe(true)

    await setBaseExpenseFollowUp('201', true, '暂缓跟进')
    expect(calls.some((c) => c.includes('/base-operating/expense/follow-up'))).toBe(true)

    await voidPayableExpense('201', '账号有误作废重提')
    expect(calls.some((c) => c.includes('/base-operating/expense/payable/void'))).toBe(true)

    const csv = baseExpenseLedgerCsv(BASE_EXPENSE_AP_TODOS)
    expect(csv).toContain('BEXAP0001')
    expect(csv).toContain('"28,000.00"')
    expect(csv).toContain('"-2,000.00"')
    expect(csv).toContain('少付')

    vi.unstubAllGlobals()
  })
})

describe('基地支出 Ticket 11 · AP 与基地详情视图接线及红线检查', () => {
  it('views/ap/index.vue 接入基地支出待办面板并保留原有三类徽标与权限判据', () => {
    const apView = src('views/ap/index.vue')
    expect(apView).toContain('ApBaseExpenseTodoPanel')
    expect(apView).toContain("PT['baseoperating.payment']")
    expect(apView).toContain('付款待办（三类）')
  })

  it('ApBaseExpenseTodoPanel 与 ApBaseExpensePayDrawer 遵守 useFormDirty、Drawer :dirty :busy 与权限点闸', () => {
    const panel = src('components/ApBaseExpenseTodoPanel.vue')
    const drawer = src('components/ApBaseExpensePayDrawer.vue')
    expect(panel).toContain('ApBaseExpensePayDrawer')
    expect(panel).toContain('baseExpenseLedgerCsv')
    expect(drawer).toContain('useFormDirty')
    expect(drawer).toContain(':dirty="isDirty"')
    expect(drawer).toContain(':busy="busy"')
    expect(drawer).toContain("PT['baseoperating.payment']")
    expect(drawer).toContain('paymentCount === 0')
  })

  it('BaseExpenseDetailDrawer 复用 BaseExpensePaymentProgressBlock 展示累计净实付、差额、付款进度及收付流水列表；BaseExpensePanel 支持差额筛选与导出', () => {
    const detail = src('components/BaseExpenseDetailDrawer.vue')
    const progress = src('components/BaseExpensePaymentProgressBlock.vue')
    const panel = src('components/BaseExpensePanel.vue')
    expect(detail).toContain('BaseExpensePaymentProgressBlock')
    expect(progress).toContain('累计净实付')
    expect(progress).toContain('detail.payments')
    expect(panel).toContain('diffAmount')
    expect(panel).toContain('baseExpenseLedgerCsv')
  })
})
