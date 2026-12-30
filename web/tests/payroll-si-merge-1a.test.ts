import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

// 1a 刀 V248 五险并入薪资项目: 参保方案页签退役, 「比例×基数」成为薪资项目的一个计算类型。
// 钉三处契约: ①页签不再出现 ②数据层不再有 si 域 ③项目弹窗有比例×基数配置段。
describe('五险并入薪资项目 (1a 刀 V248)', () => {
  // 页签定义 2026-11-14 菜单重组切片1 起住 PayrollConfigPanel (三列表签整体搬入), 两文件同扫防回潮
  const payrollView = ['src/views/payroll/index.vue', 'src/components/PayrollConfigPanel.vue']
    .map((f) => readFileSync(join(process.cwd(), f), 'utf8')).join('\n')
  const payrollData = ['src/data/payroll.ts', 'src/data/payroll-calc-kinds.ts']
    .map((p) => readFileSync(join(process.cwd(), p), 'utf8')).join('\n')
  const itemModal = readFileSync(join(process.cwd(), 'src/components/PayrollItemModal.vue'), 'utf8')

  it('参保方案页签已退役', () => {
    expect(payrollView).not.toContain("label: '参保方案'")
    expect(payrollView).not.toContain('PayrollSiPanel')
  })

  it('比例×基数计算类型在册', () => {
    expect(payrollData).toMatch(/code: 11, label: '比例×基数'/)
    expect(payrollData).toContain("config: 'rateBase'")
  })

  it('项目弹窗有基数项目 + 比例 + 按组覆写三段', () => {
    expect(itemModal).toContain("kind.config === 'rateBase'")
    expect(itemModal).toContain('form.rateBaseItemId')
    expect(itemModal).toContain('form.groupRates')
  })
})
