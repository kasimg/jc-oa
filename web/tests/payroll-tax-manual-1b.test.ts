import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

// 1b 刀: 个税与年终奖改手动型。钉四处契约:
// ①个税/年终奖页签退役 ②计税方式表单项退役 ③个税类型说明改为手填 ④税率字典读端点退役。
describe('个税/年终奖改手动型 (1b 刀)', () => {
  // 页签定义 2026-11-14 菜单重组切片1 起住 PayrollConfigPanel (三列表签整体搬入), 两文件同扫防回潮
  const payrollView = ['src/views/payroll/index.vue', 'src/components/PayrollConfigPanel.vue']
    .map((f) => readFileSync(join(process.cwd(), f), 'utf8')).join('\n')
  const payrollData = ['src/data/payroll.ts', 'src/data/payroll-calc-kinds.ts']
    .map((p) => readFileSync(join(process.cwd(), p), 'utf8')).join('\n')
  // 薪资设置字段随本刀搬入 薪资配置 → 薪资设置 面板 (PayrollSettingsPanel); 计税方式仍不得回潮
  const settingsPanel = readFileSync(join(process.cwd(), 'src/components/PayrollSettingsPanel.vue'), 'utf8')

  it('个税与年终奖页签已退役', () => {
    expect(payrollView).not.toContain("label: '个税'")
    expect(payrollView).not.toContain("label: '年终奖'")
    expect(payrollView).not.toContain('PayrollTaxPanel')
    expect(payrollView).not.toContain('PayrollBonusPanel')
  })

  it('薪资设置面板不再有计税方式字段', () => {
    expect(settingsPanel).not.toContain('taxMethod')
    expect(settingsPanel).not.toContain('TAX_METHOD_OPTIONS')
  })

  it('个税类型说明为手填口径', () => {
    expect(payrollData).toMatch(/code: 3, label: '个税', hint: '财务申报后/)
    expect(payrollData).not.toContain('按薪资组计税方式算个人所得税')
  })

  it('计税方式选项表已退役', () => {
    expect(payrollData).not.toContain('TAX_METHOD_OPTIONS')
  })
})
