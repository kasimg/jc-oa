// 旧地址 /payslip 重定向 (薪酬菜单重组 刀3 切片2) — 逐行钉映射规则。
// 映射本体是纯函数 data/payrollNav.resolvePayslipRedirect (router 的 redirect 回调只有一行转调),
// 故本测不起路由、不挂组件: 「旧链接还能不能落到对的签」在纯函数层断死。
//
// 背景: 电子工资条独立菜单项 2026-11-14 撤掉, 三签并入 /payroll 的「电子工资条」一级签。
// /payslip 从 2024 起就是这三签的地址 (发放记录/反馈记录/发放统计), 分享出去的链接与
// 收藏要长期可用 —— 只缺省与三个合法值有落点, 未知值不编造。
import { describe, expect, it } from 'vitest'
import { PAYROLL_TABS, resolvePayslipRedirect, subsOf } from '@/data/payrollNav'

describe('resolvePayslipRedirect — 旧 /payslip?tab=… → /payroll?tab=slip&sub=…', () => {
  it('无 query (裸 /payslip) → 发放记录', () => {
    expect(resolvePayslipRedirect()).toBe('/payroll?tab=slip&sub=batches')
    expect(resolvePayslipRedirect({})).toBe('/payroll?tab=slip&sub=batches')
  })

  it('?tab=batches → 发放记录', () => {
    expect(resolvePayslipRedirect({ tab: 'batches' })).toBe('/payroll?tab=slip&sub=batches')
  })

  it('?tab=feedbacks → 反馈记录', () => {
    expect(resolvePayslipRedirect({ tab: 'feedbacks' })).toBe('/payroll?tab=slip&sub=feedbacks')
  })

  it('?tab=stats → 发放统计', () => {
    expect(resolvePayslipRedirect({ tab: 'stats' })).toBe('/payroll?tab=slip&sub=stats')
  })

  it('?tab=ghost (不存在的签) → 落发放记录, 不白屏不报错', () => {
    expect(resolvePayslipRedirect({ tab: 'ghost' })).toBe('/payroll?tab=slip&sub=batches')
  })

  it('其它历史词形也不编造落点: 单数 feedback / 空串 / null / 重复参数一律落发放记录', () => {
    // 计划档 §3.1 例子表里写过 ?tab=feedback 的单数形; 原页真实键是 feedbacks, 单数不认 (落默认)
    expect(resolvePayslipRedirect({ tab: 'feedback' })).toBe('/payroll?tab=slip&sub=batches')
    expect(resolvePayslipRedirect({ tab: '' })).toBe('/payroll?tab=slip&sub=batches')
    expect(resolvePayslipRedirect({ tab: null })).toBe('/payroll?tab=slip&sub=batches')
    // 重复参数 (数组) 取首个, 与 resolveNav 的 firstValue 同口径
    expect(resolvePayslipRedirect({ tab: ['stats', 'ghost'] })).toBe('/payroll?tab=slip&sub=stats')
    expect(resolvePayslipRedirect({ tab: [null, 'stats'] })).toBe('/payroll?tab=slip&sub=batches')
  })

  it('落点与分组表自洽: tab=slip 存在, 三个 sub 都是 slip 组的真实二级签键', () => {
    const slip = PAYROLL_TABS.find((t) => t.key === 'slip')
    expect(slip, 'payrollNav 里没有 slip 一级签').toBeDefined()
    expect(subsOf('slip').map((s) => s.key)).toEqual(['batches', 'feedbacks', 'stats'])
    for (const tab of ['batches', 'feedbacks', 'stats', 'ghost']) {
      const url = resolvePayslipRedirect({ tab })
      const sub = new URLSearchParams(url.split('?')[1]).get('sub')
      expect(subsOf('slip').some((s) => s.key === sub), `${url} 的 sub 不是 slip 组二级签`).toBe(true)
    }
  })
})
