// @vitest-environment node
// 离职本人发起刀⑤ 纯函数/源文本钉 (T1/T5/T9/T10/T11 的 web 面):
//   ① resignExtJson: 备注必填、原因 trim/≤200、只带两个 ext 键 (员工/类型/类别归服务器);
//   ② 人事入口候选 = 被动五类 (2~6), 主动 1 不出;
//   ③ 发起弹窗四栏源文本: 部门只读 + 两个 OaTextarea + 无员工/类型/类别下拉;
//   ④ 调整离职信息类别选填 (空槽 = 不记类别); 待离职列表说明文字不重复括注.
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { RESIGN_DESC_MAX, resignExtJson } from '@/data/approval'
import { PASSIVE_LEAVE_TYPE_OPTIONS } from '@/data/personnel'

const web = (f: string): string => readFileSync(resolve(import.meta.dirname, '..', f), 'utf8')

describe('离职本人发起 ext (刀⑤ D29/D37)', () => {
  it('备注必填: 空/空白 throw; 原因选填', () => {
    expect(() => resignExtJson({ leaveReasonDesc: '', remark: '' })).toThrow('离职备注为必填')
    expect(() => resignExtJson({ leaveReasonDesc: '原因', remark: '  ' })).toThrow('离职备注为必填')
    expect(resignExtJson({ leaveReasonDesc: '', remark: ' 交接 ' })).toBe('{"remark":"交接"}')
  })

  it('原因 trim 后入 ext; 超 200 字 throw', () => {
    const ext = JSON.parse(resignExtJson({ leaveReasonDesc: ' 个人原因 ', remark: '交接' })) as Record<string, unknown>
    expect(ext).toEqual({ leaveReasonDesc: '个人原因', remark: '交接' })
    expect(() => resignExtJson({ leaveReasonDesc: '长'.repeat(RESIGN_DESC_MAX + 1), remark: '交接' }))
      .toThrow(`离职原因不能超过 ${RESIGN_DESC_MAX} 字`)
  })

  it('ext 不带 employeeId/leaveType/leaveReason (服务器权威写入)', () => {
    const ext = JSON.parse(resignExtJson({ leaveReasonDesc: '原因', remark: '备注' })) as Record<string, unknown>
    expect(Object.keys(ext).sort()).toEqual(['leaveReasonDesc', 'remark'])
  })
})

describe('人事入口被动五类 (刀⑤ D30/D37)', () => {
  it('候选只有 2/3/4/5/6, 主动 1 不可选', () => {
    expect(PASSIVE_LEAVE_TYPE_OPTIONS.map((t) => t.code)).toEqual([2, 3, 4, 5, 6])
  })

  it('发起弹窗与花名册办理离职都用被动候选', () => {
    expect(web('src/components/PersonnelDepartureApplyModal.vue')).toContain('PASSIVE_LEAVE_TYPE_OPTIONS')
    expect(web('src/components/PersonnelLeaveModal.vue')).toContain('PASSIVE_LEAVE_TYPE_OPTIONS')
  })
})

describe('发起弹窗四栏 (刀⑤ D29)', () => {
  const modal = web('src/components/ApprovalApplyModal.vue')
  // 四栏自 2026-11-26 巨文件闸拆出 (ApprovalResignFields), 弹窗只挂外壳
  const fields = web('src/components/ApprovalResignFields.vue')

  it('部门只读 + 离职日期 + 原因/备注多行, 无员工/类型/类别下拉', () => {
    expect(modal).toContain('<ApprovalResignFields')
    expect(fields).toContain('deptName')
    expect(fields).toContain('disabled')
    expect(modal).not.toContain('resignEmployeeId')
    expect(modal).not.toContain('resignLeaveType')
    expect(modal).not.toContain('resignLeaveReason')
    expect(fields).not.toContain('resignEmployeeId')
    expect(fields).not.toContain('resignLeaveType')
    expect(fields).not.toContain('resignLeaveReason')
    expect(fields).toContain('RESIGN_DESC_MAX')
    expect(fields.match(/<OaTextarea/g)?.length ?? 0).toBeGreaterThanOrEqual(2)
  })
})

describe('调整/列表兜底 (刀⑤ D36/D31)', () => {
  it('调整离职信息原因类别有空槽 (空 = 不记类别), 不再必填拦截', () => {
    const update = web('src/components/PersonnelLeaveUpdateModal.vue')
    expect(update).toContain('（不记类别）')
    expect(update).not.toContain('离职原因为必填')
  })

  it('待离职列表: 无类别时原因列显示说明文字, 不重复括注', () => {
    expect(web('src/views/personneldeparture/index.vue'))
      .toContain("row.leaveReasonDesc !== row.leaveReasonText")
  })
})