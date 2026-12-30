// 考勤月报按钮钉 (2026-11-11 薪酬考勤授点刀 + V292 整组封账第二刀): 月报页签操作区 notify/封账入口。
// 按钮点闸 = attendance.monthly.confirm / attendance.monthly.seal (与后端 @RequiresPoint 同词面)。
// 扫描钉形状照 assets-repair.test.ts 先例: view + data + 词面单源读文本断言, 不挂载组件。
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'

const VIEW = readFileSync('src/components/AttendanceMonthlyPanel.vue', 'utf8')
const DATA = readFileSync('src/data/attendanceMonthly.ts', 'utf8')
const PT = readFileSync('src/permPoints.ts', 'utf8')

describe('月报「下发确认」入口 (V149 notify)', () => {
  it('按钮挂 attendance.monthly.confirm 点闸, 词面进 permPoints 单源表', () => {
    expect(VIEW).toContain("auth.hasPoint(PT['attendance.monthly.confirm'])")
    expect(PT).toContain("'attendance.monthly.confirm': 'attendance.monthly.confirm'")
  })

  it('data 层写函数收口 /attendance/monthly/notify (action 1 组内邀请), 无裸 code 判定', () => {
    expect(DATA).toContain("'/attendance/monthly/notify'")
    expect(DATA).toContain('notifyAttendanceMonthly')
    // E11 判码单源: data 层不许裸判信封 code
    expect(DATA).not.toMatch(/\.code\s*[!=]==?\s*['"]OK['"]/)
  })

  it('下发/批量下发/催办按当前组收窄: 请求带 groupId, 未选组前端拦', () => {
    expect(DATA).toContain('action: number, groupId: string')
    expect(DATA).toContain('const body: Record<string, unknown> = { year, month, action, groupId }')
    expect(DATA).toContain("if (!groupId) throw new Error('下发须先选择考勤组')")
    expect(VIEW).toContain('notifyAttendanceMonthly(monthly.year, monthly.month, NOTIFY_ACTION.send, monthly.groupId)')
    expect(VIEW).toContain('notifyAttendanceMonthly(monthly.year, monthly.month, NOTIFY_ACTION.send, monthly.groupId, ids)')
    expect(VIEW).toContain('notifyAttendanceMonthly(monthly.year, monthly.month, NOTIFY_ACTION.remind, monthly.groupId, ids)')
  })

  it('回执句式 F2: 对象 + 已 + 动词', () => {
    expect(VIEW).toContain('确认邀请已下发')
  })
})

describe('月报「整组封账/解封」入口 (V292)', () => {
  it('组×月表头封账/解封挂 attendance.monthly.seal 点闸, 词面进 permPoints 单源表', () => {
    expect(VIEW).toContain("auth.hasPoint(PT['attendance.monthly.seal'])")
    expect(PT).toContain("'attendance.monthly.seal': 'attendance.monthly.seal'")
  })

  it('封账/解封走组维度请求 (groupId/year/month), 预演与财务落档端点已删', () => {
    expect(DATA).toContain('sealAttendanceGroupMonth')
    expect(DATA).toContain('unsealAttendanceGroupMonth')
    expect(DATA).toContain("'/attendance/monthly/seal'")
    expect(DATA).toContain("'/attendance/monthly/unseal'")
    expect(DATA).toContain('groupId: input.groupId, year: input.year, month: input.month')
    expect(DATA).not.toContain('/attendance/monthly/seal/preview')
    expect(DATA).not.toContain('finance-approve')
    expect(DATA).not.toContain('sealDigest')
  })

  it('封账确认文案钉后果原句', () => {
    expect(VIEW).toContain('封账后将锁定本月考勤并允许计薪')
  })
})
