// @vitest-environment jsdom
// 基地经营 Ticket 10 前端单元测试与接线验证：
// ① data/baseOperatingExpense.ts 分类字典、仅备案直录、列表分列汇总、复制原单与 2140 ext 构造
// ② 视图接线与红线检查（useFormDirty / Drawer / 权限点 / 分列汇总 / DICT_ELSEWHERE）
import { describe, expect, it, vi } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'baseOperating,approval,system'))

import { DICT_ELSEWHERE } from '@/biz/dict'
import {
  BASE_EXPENSE_APPROVAL_FORM_TYPE,
  EXPENSE_CATEGORIES,
  OPERATING_EXPENSES,
  OPERATING_EXPENSE_TOTALS,
  buildBaseExpenseApprovalExt,
  copyDraftFromExpense,
  createFilingExpense,
  deleteExpenseCategory,
  loadExpenseCategories,
  loadOperatingExpenses,
  saveExpenseCategory,
  toggleExpenseCategory,
  updateFilingExpense,
  voidFilingExpense,
} from '@/data/baseOperatingExpense'

const src = (f: string): string => readFileSync(resolve(import.meta.dirname, '../src', f), 'utf8')

describe('基地支出 Ticket 10 · data/baseOperatingExpense 契约与载荷构造', () => {
  it('空 baseId 调用 loadOperatingExpenses 显式拒查，不放宽请求', async () => {
    await expect(loadOperatingExpenses({ baseId: '' })).rejects.toThrow('请先选择基地')
  })

  it('分类维护、仅备案增改作废、分列汇总与复制原单 ext 构造全链路', async () => {
    const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
      const url = String(input)
      if (url.includes('/base-operating/expense/categories')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              { id: '1', name: '社保费用', sortNum: 10, enabled: true, preset: true, referenced: true },
              { id: '2', name: '房租', sortNum: 50, enabled: true, preset: true, referenced: false },
            ],
            hiddenColumns: {},
          },
        }))
      }
      if (url.includes('/base-operating/expense/list')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: {
            rows: [
              {
                id: '100',
                code: 'BEXAAA111',
                baseId: '10',
                baseName: '常州基地',
                categoryId: '2',
                categoryName: '房租',
                needPayment: true,
                modeText: '需付款',
                amount: '12000.00',
                occurredOn: '2026-11-05',
                attributionMonth: '2026-11',
                reason: '11月房租',
                attachments: [],
                approvalFormId: '501',
                payerEntity: '镇江嘉创',
                payeeName: '园区物业',
                payeeBank: '招行',
                payeeAccount: '62140001',
                expectedPayDate: '2026-11-20',
                applicantName: '张三',
                approvedAt: '2026-11-06 10:00:00',
                operatorName: '',
                recordedAt: '',
                voided: false,
                voidReason: '',
                voidedByName: '',
                voidedAt: '',
                followUpStopped: false,
              },
              {
                id: '101',
                code: 'BEXBBB222',
                baseId: '10',
                baseName: '常州基地',
                categoryId: '1',
                categoryName: '社保费用',
                needPayment: false,
                modeText: '仅备案',
                amount: '3000.00',
                occurredOn: '2026-11-08',
                attributionMonth: '2026-11',
                reason: '已付社保备案',
                attachments: [],
                approvalFormId: '',
                payerEntity: '',
                payeeName: '',
                payeeBank: '',
                payeeAccount: '',
                expectedPayDate: '',
                applicantName: '',
                approvedAt: '',
                operatorName: '李四',
                recordedAt: '2026-11-08 12:00:00',
                voided: false,
                voidReason: '',
                voidedByName: '',
                voidedAt: '',
                followUpStopped: false,
              },
            ],
            hiddenColumns: {},
            payableTotal: '12000.00',
            filingTotal: '3000.00',
          },
        }))
      }
      if (url.includes('/base-operating/expense/category/save')
        || url.includes('/base-operating/expense/category/toggle')) {
        return new Response(JSON.stringify({
          code: 'OK',
          data: { id: '3', name: '水电费', sortNum: 40, enabled: true, preset: true, referenced: false },
        }))
      }
      if (url.includes('/base-operating/expense/category/delete')) {
        return new Response(JSON.stringify({ code: 'OK', data: null }))
      }
      return new Response(JSON.stringify({
        code: 'OK',
        data: {
          id: '101',
          code: 'BEXBBB222',
          baseId: '10',
          baseName: '常州基地',
          categoryId: '1',
          categoryName: '社保费用',
          needPayment: false,
          modeText: '仅备案',
          amount: '3000.00',
          occurredOn: '2026-11-08',
          attributionMonth: '2026-11',
          reason: '已付社保备案',
          attachments: [],
          voided: false,
          frozen: false,
          logs: [],
        },
      }))
    })
    vi.stubGlobal('fetch', fetchMock)

    await loadExpenseCategories(true)
    expect(EXPENSE_CATEGORIES).toHaveLength(2)
    expect(EXPENSE_CATEGORIES[0]?.referenced).toBe(true)

    await saveExpenseCategory({ name: '差旅杂费', sortNum: 90 })
    await toggleExpenseCategory('3', false)
    await deleteExpenseCategory('3')

    await loadOperatingExpenses({ baseId: '10', month: '2026-11' })
    expect(OPERATING_EXPENSES).toHaveLength(2)
    expect(OPERATING_EXPENSE_TOTALS.payableTotal).toBe('12000.00')
    expect(OPERATING_EXPENSE_TOTALS.filingTotal).toBe('3000.00')

    await createFilingExpense({
      baseId: '10',
      categoryId: '1',
      amount: '3000.00',
      occurredOn: '2026-11-08',
      reason: '已付社保备案',
      attachments: [],
    })
    await updateFilingExpense({
      id: '101',
      categoryId: '1',
      amount: '3100.00',
      occurredOn: '2026-11-08',
      reason: '更正金额',
      editReason: '核对账单',
      attachments: [],
    })
    await voidFilingExpense('101', '重复登记')

    const payableRow = OPERATING_EXPENSES[0]!
    const draft = copyDraftFromExpense(payableRow)
    const ext = JSON.parse(buildBaseExpenseApprovalExt(draft)) as { ctrls: { k: string; v: string }[] }
    expect(BASE_EXPENSE_APPROVAL_FORM_TYPE).toBe(2140)
    expect(ext.ctrls.find((c) => c.k === 'base')?.v).toContain('"10"')
    expect(ext.ctrls.find((c) => c.k === 'dictPick')?.v).toBe('房租')
    expect(ext.ctrls.find((c) => c.k === 'text#5')?.v).toBe('62140001')

    vi.unstubAllGlobals()
  })
})

describe('基地支出 Ticket 10 · 视图接线与红线检查', () => {
  it('base_expense_category 收口进 DICT_ELSEWHERE，禁止系统通用字典绕过引用保护', () => {
    expect(DICT_ELSEWHERE.base_expense_category).toBeTruthy()
  })

  it('基地经营页面与支出面板正确接入页签、权限点、分列汇总及复制重提', () => {
    const page = src('views/base-operating/index.vue')
    const panel = src('components/BaseExpensePanel.vue')
    expect(page).toContain('BaseExpensePanel')
    expect(page).toContain("PT['baseoperating.expense']")
    expect(panel).toContain('需付款审批合计')
    expect(panel).toContain('仅备案金额合计')
    expect(panel).toContain('复制原单')
    expect(panel).toContain('登记仅备案支出')
    expect(panel).toContain('发起付款支出审批')
  })

  it('四个支出抽屉全部接入 useFormDirty、Drawer :dirty :busy 与审批 2140', () => {
    for (const file of [
      'components/BaseExpenseCategoryDrawer.vue',
      'components/BaseExpenseFilingDrawer.vue',
      'components/BaseExpenseApplyDrawer.vue',
      'components/BaseExpenseDetailDrawer.vue',
    ]) {
      const content = src(file)
      expect(content).toContain('useFormDirty')
      expect(content).toContain(':dirty="isDirty"')
      expect(content).toContain(':busy="busy"')
    }
    const apply = src('components/BaseExpenseApplyDrawer.vue')
    expect(apply).toContain('BASE_EXPENSE_APPROVAL_FORM_TYPE')
    expect(apply).toContain('applyApproval')
    expect(apply).toContain('ApprovalChainPickFields')
  })
})
