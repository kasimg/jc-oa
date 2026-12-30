// 薪资设置面板源码守卫 (薪资设置入口搬入薪资配置页 v1): 入口从考勤组弹窗搬到
// 薪资配置 → 薪资设置 二级签 (PayrollSettingsPanel), 四章各防一种回潮:
//   ① 新面板取数必须只经 data 层候选台账, 不裸打 API;
//   ② 考勤组弹窗不再残留任何薪资设置字段/函数;
//   ③ 新面板可见行为词面 (选组占位/停用标注/保存回执/发薪日校验) 不得漂移;
//   ④ PayrollConfigPanel 始终挂载新签。
// 手法照 arch-guard / drawer-reset-guard: 只读源码文本, 零依赖。
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url)) // fileURLToPath 解码 URL 编码 (worktree 目录名含中文时 .pathname 是百分号编码)
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

const settingsPanel = read('src/components/PayrollSettingsPanel.vue')
const attendanceGroupModal = read('src/components/AttendanceGroupModal.vue')
const payrollConfigPanel = read('src/components/PayrollConfigPanel.vue')

describe('薪资设置面板源码守卫 (入口搬入薪资配置页 v1)', () => {
  it('新面板取数只经 data 层 (无裸 @/api/http 调用, 候选走台账)', () => {
    expect(settingsPanel).not.toMatch(/@\/api\/http/)
    expect(settingsPanel).not.toContain('get(')
    expect(settingsPanel).not.toContain("'/attendance/groups/options'")
    expect(settingsPanel).toContain('loadAttendanceGroupOptions')
    expect(settingsPanel).toContain('ATT_GROUP_OPTIONS')
    expect(settingsPanel).toContain('loadPayrollTemplateOptions')
    expect(settingsPanel).toContain('loadPayrollGroupConfig')
    expect(settingsPanel).toContain('savePayrollGroupConfig')
  })

  it('考勤组弹窗不再有薪资字段/函数', () => {
    expect(attendanceGroupModal).not.toContain('savePayrollGroupConfig')
    expect(attendanceGroupModal).not.toContain('loadPayrollGroupConfig')
    expect(attendanceGroupModal).not.toContain('SAL_TEMPLATE_OPTIONS')
    expect(attendanceGroupModal).not.toContain('formalAdjustMode')
    expect(attendanceGroupModal).not.toContain('salary')
    expect(attendanceGroupModal).not.toContain('periodStartDay')
  })

  it('新面板可见行为词面齐全', () => {
    expect(settingsPanel).toContain('请选择考勤组')
    expect(settingsPanel).toContain('（停用）')
    expect(settingsPanel).toContain('薪资设置已保存')
    expect(settingsPanel).toContain('请填写 1~31 的发薪日')
  })

  it('PayrollConfigPanel 挂载薪资设置新签', () => {
    expect(payrollConfigPanel).toContain("active === 'settings'")
    expect(payrollConfigPanel).toContain('PayrollSettingsPanel')
  })
})