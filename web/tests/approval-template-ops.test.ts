// V172 审批模板体系 + 条件维刀: 预设维按行推导纯函数钉行为 (照后端
// ApprovalFlowWriteService.presetOf + ApprovalConditionDimEnum.customDims 同判据; 保存闸
// 以后端复核, 这里钉前端单源口径)。condDims 开关机制已退役, 折算函数一并删; 刀2 发起
// 范围重构: 全类型加发起人维, DEF_KINDS 随变体退役换 INITIATOR_KINDS 同形钉。
import { describe, expect, it } from 'vitest'
import {
  APPROVAL_TEMPLATES, CONDITION_DIMS, CUSTOM_CONTROL_AMOUNT, CUSTOM_TYPE_BASE,
  INITIATOR_KINDS, customCtrlRenderList, dimsPresetFor,
  type ApprovalCustomTypeRow,
} from '../src/data/approval'

const LEAVE = 9
const OUTING = 10
const ASSET = 43
const CUSTOM = CUSTOM_TYPE_BASE + 1

describe('dimsPresetFor (按行推导预设)', () => {
  it('内置型照组件自带维 (刀2 全型加员工标签): 请假=部门+标签+时长+时长天+假种, 公出=部门+标签+时长+时长天, 资产=部门+标签', () => {
    expect(dimsPresetFor(LEAVE)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator, CONDITION_DIMS.duration,
        CONDITION_DIMS.durationDays, CONDITION_DIMS.leaveType])
    expect(dimsPresetFor(OUTING)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator, CONDITION_DIMS.duration,
        CONDITION_DIMS.durationDays])
    expect(dimsPresetFor(ASSET)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator])
  })

  it('薪酬三型 = 部门+标签+金额 (内置型不读缓存行)', () => {
    expect(dimsPresetFor(100)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator, CONDITION_DIMS.amount])
  })

  it('自定义型缺缓存行 = 兜底部门+标签 (金额维度贯通: 拿不到模板不再恒给金额, 拉到再给)', () => {
    expect(dimsPresetFor(CUSTOM)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator])
  })

  it('自定义行按行折: 部门与标签恒有; 金额挂控件或明细金额列; 假种挂 LEAVE 组件或池 leaveType (resign 同名键不算)', () => {
    const key = String(CUSTOM)
    const put = (patch: Partial<ApprovalCustomTypeRow>): void => {
      APPROVAL_TEMPLATES[key] = { ...baseRow(key), ...patch }
    }
    put({ controls: ['amount'] })
    expect(dimsPresetFor(CUSTOM)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator, CONDITION_DIMS.amount])
    // 明细金额列同样供给金额维 (控件被互斥闸挤掉, 运行时金额 = 明细合计)
    put({
      controls: ['lines'],
      meta: { lines: { name: '明细', required: false, hint: '', content: '',
        children: [{ t: 'amount', name: '金额', required: true }] } },
    })
    expect(dimsPresetFor(CUSTOM)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator, CONDITION_DIMS.amount])
    // 明细不含金额列 = 不给金额维
    put({
      controls: ['lines'],
      meta: { lines: { name: '明细', required: false, hint: '', content: '',
        children: [{ t: 'text', name: '事项', required: false }] } },
    })
    expect(dimsPresetFor(CUSTOM)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator])
    put({ controls: ['text'], component: 'leave', meta: {} })
    expect(dimsPresetFor(CUSTOM)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator, CONDITION_DIMS.leaveType])
    put({ controls: ['leaveType'], meta: {} })
    expect(dimsPresetFor(CUSTOM)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator, CONDITION_DIMS.leaveType])
    put({ controls: ['amount'], component: 'resign', meta: {} })
    // resign 的 leaveType 键是离职类型, 不构成假种供给
    expect(dimsPresetFor(CUSTOM)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator, CONDITION_DIMS.amount])
    put({ controls: [] })
    expect(dimsPresetFor(CUSTOM)).toEqual(
      [CONDITION_DIMS.dept, CONDITION_DIMS.empTag, CONDITION_DIMS.initiator])
    delete APPROVAL_TEMPLATES[key]
  })
})

describe('customCtrlRenderList (发起渲染清单, 条件维刀薄片)', () => {
  it('绑 leave 且池未挂 = 头部插假期类型; 池已挂 = 池序优先; 其余行原样', () => {
    expect(customCtrlRenderList({ ...baseRow('1'), component: 'leave', controls: ['text'] }))
      .toEqual(['leaveType', 'text'])
    expect(customCtrlRenderList(
      { ...baseRow('1'), component: 'leave', controls: ['leaveType', 'text'] }))
      .toEqual(['leaveType', 'text'])
    expect(customCtrlRenderList({ ...baseRow('1'), component: 'resign', controls: ['text'] }))
      .toEqual(['text'])
    expect(customCtrlRenderList(undefined)).toEqual([])
  })
})

describe('发起人三型与控件常量', () => {
  it('INITIATOR_KINDS 与后端 ApprovalInitiatorKindEnum 码同形; 金额控件名与后端 ext.controls 值同形', () => {
    expect(INITIATOR_KINDS.dept).toBe(1)
    expect(INITIATOR_KINDS.tag).toBe(2)
    expect(INITIATOR_KINDS.members).toBe(3)
    expect(CUSTOM_CONTROL_AMOUNT).toBe('amount')
  })
})

function baseRow(id: string): ApprovalCustomTypeRow {
  return {
    id,
    formType: CUSTOM,
    name: '行',
    remark: '',
    enabled: true,
    controls: [],
    meta: {},
    component: null,
    preset: false,
    fields: [],
    controlsFirst: false,
    launchable: true,
    retired: false,
    endRequired: false,
  }
}
