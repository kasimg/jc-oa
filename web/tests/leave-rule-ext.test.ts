// 假种规则参数与调整动作码 (配给刀②③): ext 形状单源 data/leave.ts, 动作码对齐后端
// AttendanceConstants (1发放/2扣减/3设为指定值/4清零 — 旧前端 clear=3 是一直错发的活缺陷, 本刀对齐钉死)
import { describe, expect, it } from 'vitest'
import {
  ADJUST_ACTIONS, buildLeaveRuleExt, emptyLeaveRuleFields, parseLeaveRuleExt,
} from '@/data/leave'

describe('假种规则参数 ext (V208 形状)', () => {
  it('全空折空串 = 请求不带, 后端保持原值', () => {
    expect(buildLeaveRuleExt(emptyLeaveRuleFields())).toBe('')
    expect(buildLeaveRuleExt({ attachLabel: '  ', attachMinDays: null, monthlyCapDays: null, maxDays: null })).toBe('')
  })

  it('部分字段只落有值键 (缺省键不出现 = 后端读侧不启用)', () => {
    const json = buildLeaveRuleExt({ attachLabel: '医院证明', attachMinDays: 1, monthlyCapDays: null, maxDays: null })
    expect(JSON.parse(json)).toEqual({ attachLabel: '医院证明', attachMinDays: 1 })
  })

  it('parse: 脏 JSON 折空形状 (读侧容错同后端), 缺键折 null/空串', () => {
    expect(parseLeaveRuleExt('not-json')).toEqual(emptyLeaveRuleFields())
    expect(parseLeaveRuleExt('')).toEqual(emptyLeaveRuleFields())
    const parsed = parseLeaveRuleExt('{"attachLabel":"结婚证","maxDays":6}')
    expect(parsed.attachLabel).toBe('结婚证')
    expect(parsed.maxDays).toBe(6)
    expect(parsed.attachMinDays).toBeNull()
    expect(parsed.monthlyCapDays).toBeNull()
  })

  it('round-trip: build → parse 保真', () => {
    const fields = { attachLabel: '出生证明', attachMinDays: null, monthlyCapDays: 1, maxDays: null }
    expect(parseLeaveRuleExt(buildLeaveRuleExt(fields))).toEqual(fields)
  })
})

describe('余额调整动作码 (对齐后端 AttendanceConstants)', () => {
  it('1 发放 / 2 扣减 / 3 设为指定值 / 4 清零', () => {
    expect(ADJUST_ACTIONS).toEqual({ grant: 1, deduct: 2, set: 3, clear: 4 })
  })
})
