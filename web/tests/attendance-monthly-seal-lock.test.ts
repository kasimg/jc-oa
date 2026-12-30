// 整组封账锁月钉 (V292 第二刀): 封账后前端同步收口 —— 行级只留明细、批量重算/下发禁用并给提示、
// 代确认按点闸隐藏; 员工自助封账后收起确认; 计薪取消确认在工资条已发送时须理由+通知。
// 形状照 attendance-monthly-notify.test.ts 先例: 读源码文本断言, 不挂载组件。
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'

const PANEL = readFileSync('src/components/AttendanceMonthlyPanel.vue', 'utf8')
const ATT_DATA = readFileSync('src/data/attendance.ts', 'utf8')
const MONTHLY_DATA = readFileSync('src/data/attendanceMonthly.ts', 'utf8')
const SELF = readFileSync('src/components/MyAttendancePanel.vue', 'utf8')
const SELF_DATA = readFileSync('src/data/selfAttendance.ts', 'utf8')
const PAYROLL = readFileSync('src/components/PayrollMonthlyPanel.vue', 'utf8')
const PAYROLL_DATA = readFileSync('src/data/payrollMonthly.ts', 'utf8')
const PAYROLL_VIEW = readFileSync('src/views/payroll/index.vue', 'utf8')

describe('月报封账后锁月 (V292)', () => {
  it('组筛选默认第一个启用组, 组切换即查, 读面收窄带 groupId', () => {
    expect(PANEL).toContain('ATT_GROUP_OPTIONS.find((g) => g.enabled)?.id')
    expect(PANEL).toContain('function onGroupChange(v: string): void')
    expect(ATT_DATA).toContain("if (q.groupId) params.set('groupId', q.groupId)")
  })

  it('已封账行只留明细 (重算/改判/代确认全收起), 代确认另挂点闸', () => {
    expect(PANEL).toContain("if (row.sealed) return ['detail']")
    expect(PANEL).toContain(".filter((k) => !row.sealed || k === 'detail')")
    expect(PANEL).toContain("a.k !== 'confirm' || auth.hasPoint(PT['attendance.monthly.confirm'])")
  })

  it('封账本月/解封按钮 + 封账态徽标在组×月表头', () => {
    expect(PANEL).toContain('封账本月')
    expect(PANEL).toContain('本月考勤已封账')
    expect(PANEL).toContain("data-test=\"seal-badge\"")
    expect(PANEL).toContain("'已封账' : '未封账'")
  })

  it('重算按当前组收窄; 已确认预检由服务端 ATT-1115 点名, 确认后带 acknowledgeConfirmed 重提', () => {
    expect(PANEL).toContain('重算当前组')
    expect(PANEL).toContain('recalcAttendanceMonthlyGroup(')
    expect(PANEL).toContain('e instanceof AttendanceGroupRecalcConfirmedError')
    expect(PANEL).toContain('acknowledgesConfirmed = true')
    expect(PANEL).toContain('该组有已确认人员，重算将退回未确认，确认继续？')
    expect(MONTHLY_DATA).toContain("ATTENDANCE_RECALC_CONFIRMED_CODE = 'ATT-1115'")
    expect(MONTHLY_DATA).toContain('acknowledgeConfirmed: acknowledgeConfirmed || undefined')
    expect(ATT_DATA).not.toContain('recalcAttendanceMonthlyAllGroups')
  })

  it('下发/批量下发/催办按当前组收窄; 封账组禁用重算/下发', () => {
    expect(MONTHLY_DATA).toContain('action: number, groupId: string')
    expect(MONTHLY_DATA).toContain("if (!groupId) throw new Error('下发须先选择考勤组')")
    expect(PANEL).toContain('notifyAttendanceMonthly(monthly.year, monthly.month, NOTIFY_ACTION.send, monthly.groupId)')
    expect(PANEL).toContain('本月已封账，不可再重算（先解封）')
    expect(PANEL).toContain('本月已封账，不可再下发确认邀请')
    expect(PANEL).toContain(':selectable="Boolean(monthly.groupId) && Boolean(monthly.month) && !sealedNow')
  })
})

describe('员工自助封账收口', () => {
  it('monthlyOf 映射 sealed, 封账后隐藏确认按钮并出已封账徽标; 已确认文案改未封账期可重算口径', () => {
    expect(SELF_DATA).toContain('sealed: x.sealed === true')
    expect(SELF).toContain('monthly.value?.sealed === true')
    expect(SELF).toContain('v-if="isSealed"')
    expect(SELF).toContain('本月考勤已封账')
    expect(SELF).toContain('已确认（人事重算后会回到未确认）')
    expect(SELF).toMatch(/v-else-if="isConfirmed"[\s\S]*?v-else[\s\S]*?确认本月考勤/)
  })
})

describe('计薪生成下线与取消确认通知闸 (V292)', () => {
  it('生成函数/按钮/端点全删', () => {
    expect(PAYROLL_DATA).not.toContain('generatePayrollMonthlies')
    expect(PAYROLL).not.toContain('生成本月单')
    expect(PAYROLL_VIEW).not.toContain('生成本月单')
    expect(PAYROLL_DATA).not.toContain("'/payroll/monthly/generate'")
  })

  it('取消确认请求带理由与通知勾选, slipSent 取统计读面', () => {
    expect(PAYROLL_DATA).toContain('slipSent: boolOr(view.slipSent, false)')
    expect(PAYROLL).toContain("SAL_MONTHLY_STATS.row?.slipSent === true")
    expect(PAYROLL).toContain('已在内部群通知相关员工')
    expect(PAYROLL).toContain('notifyAck: unlockForm.notifyAck || undefined')
    expect(PAYROLL_DATA).toContain('notifyAck: input.notifyAck || undefined')
  })
})