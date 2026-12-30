// 需求动作面表驱动测试 (切片4): 状态 0~5 × 角色 (提交人/受理人/管理点/无关人) → 可操作动作清单。
// 判据单源 = biz/demand.ts demandActionsOf (三签列表与详情按钮都只渲染它算出来的键);
// 覆盖终态全禁、待验收期验收/退回、受理期编辑仅提交人、manage 旁路与端点点位门槛。
import { describe, expect, it } from 'vitest'
import {
  DEMAND_STATUS, DEMAND_STATES, DEMAND_STATUS_OPTIONS, canCommentDemand, demandActionsOf,
  demandPriorityTone, demandRoleOf, demandStatusTone, isDemandClosed,
  type DemandActionKey, type DemandActor,
} from '@/biz/demand'

type Role = 'submitter' | 'handler' | 'manager' | 'outsider'

function actorOf(role: Role): DemandActor {
  if (role === 'submitter') return { name: '张三', canUse: true, canHandle: false, canManage: false }
  if (role === 'handler') return { name: '李四', canUse: true, canHandle: true, canManage: false }
  if (role === 'manager') return { name: '王五', canUse: true, canHandle: true, canManage: true }
  return { name: '赵六', canUse: true, canHandle: true, canManage: false }
}

function rowOf(status: number): { status: number, submitterName: string, handlerName: string } {
  return { status, submitterName: '张三', handlerName: '李四' }
}

function keysOf(status: number, role: Role): DemandActionKey[] {
  return demandActionsOf(rowOf(status), actorOf(role))
}

const MATRIX: Record<number, Record<Role, DemandActionKey[]>> = {
  [DEMAND_STATUS.pending]: {
    submitter: ['edit', 'cancel'],
    handler: ['accept', 'reject'],
    manager: ['accept', 'reject', 'reassign', 'cancel'],
    outsider: [],
  },
  [DEMAND_STATUS.processing]: {
    submitter: [],
    handler: ['finish'],
    manager: ['finish'],
    outsider: [],
  },
  [DEMAND_STATUS.waitingAccept]: {
    submitter: ['verify', 'return'],
    handler: [],
    manager: ['forceFinish'],
    outsider: [],
  },
  [DEMAND_STATUS.done]: { submitter: [], handler: [], manager: [], outsider: [] },
  [DEMAND_STATUS.rejected]: { submitter: [], handler: [], manager: [], outsider: [] },
  [DEMAND_STATUS.cancelled]: { submitter: [], handler: [], manager: [], outsider: [] },
}

describe('demandActionsOf 状态 × 角色矩阵', () => {
  for (const status of Object.keys(MATRIX).map(Number)) {
    for (const role of ['submitter', 'handler', 'manager', 'outsider'] as Role[]) {
      it(`状态 ${status} (${DEMAND_STATES[statusKeyOf(status)]}) × ${role}`, () => {
        expect(keysOf(status, role)).toEqual(MATRIX[status]?.[role])
      })
    }
  }

  it('清单无重复键 (管理点兼为受理人时不重复出受理钮)', () => {
    const adminAsSubmitter: DemandActor = { name: '张三', canUse: true, canHandle: true, canManage: true }
    const keys = demandActionsOf(rowOf(DEMAND_STATUS.pending), adminAsSubmitter)
    expect(new Set(keys).size).toBe(keys.length)
    expect(keys).toContain('edit')
  })

  it('manage 旁路不等于端点点位: 只持 manage 点 → 待受理只出改派, 待验收只出强制完成', () => {
    const managerOnly: DemandActor = { name: '王五', canUse: false, canHandle: false, canManage: true }
    expect(demandActionsOf(rowOf(DEMAND_STATUS.pending), managerOnly)).toEqual(['reassign'])
    expect(demandActionsOf(rowOf(DEMAND_STATUS.processing), managerOnly)).toEqual([])
    expect(demandActionsOf(rowOf(DEMAND_STATUS.waitingAccept), managerOnly)).toEqual(['forceFinish'])
  })

  it('受理期编辑只认提交人 (受理人/管理点都不出编辑钮)', () => {
    expect(keysOf(DEMAND_STATUS.pending, 'submitter')).toContain('edit')
    expect(keysOf(DEMAND_STATUS.pending, 'handler')).not.toContain('edit')
    expect(keysOf(DEMAND_STATUS.pending, 'manager')).not.toContain('edit')
  })

  it('待验收期验收/退回只认提交人, 强制完成只认管理点', () => {
    expect(keysOf(DEMAND_STATUS.waitingAccept, 'submitter')).toEqual(['verify', 'return'])
    expect(keysOf(DEMAND_STATUS.waitingAccept, 'handler')).toEqual([])
    expect(keysOf(DEMAND_STATUS.waitingAccept, 'manager')).toEqual(['forceFinish'])
  })

  it('终态 3/4/5 全禁 (含管理点)', () => {
    for (const s of [DEMAND_STATUS.done, DEMAND_STATUS.rejected, DEMAND_STATUS.cancelled]) {
      expect(isDemandClosed(s)).toBe(true)
      for (const role of ['submitter', 'handler', 'manager', 'outsider'] as Role[]) {
        expect(demandActionsOf(rowOf(s), actorOf(role))).toEqual([])
      }
    }
  })
})

describe('canCommentDemand 留言资格', () => {
  it('当事人非终态可留言; 终态全禁', () => {
    for (const s of [DEMAND_STATUS.pending, DEMAND_STATUS.processing, DEMAND_STATUS.waitingAccept]) {
      expect(canCommentDemand(rowOf(s), actorOf('submitter'))).toBe(true)
      expect(canCommentDemand(rowOf(s), actorOf('handler'))).toBe(true)
    }
    for (const s of [DEMAND_STATUS.done, DEMAND_STATUS.rejected, DEMAND_STATUS.cancelled]) {
      expect(canCommentDemand(rowOf(s), actorOf('submitter'))).toBe(false)
      expect(canCommentDemand(rowOf(s), actorOf('handler'))).toBe(false)
    }
  })

  it('管理点非当事人不能留言 (与服务端 gateParticipant 同口径); 无关人有 use 点也不行', () => {
    expect(canCommentDemand(rowOf(DEMAND_STATUS.processing), actorOf('manager'))).toBe(false)
    expect(canCommentDemand(rowOf(DEMAND_STATUS.processing), actorOf('outsider'))).toBe(false)
  })

  it('缺 use 点不能留言 (端点 @RequiresPoint(demand.use) 的前端映射)', () => {
    const noUse: DemandActor = { name: '张三', canUse: false, canHandle: true, canManage: true }
    expect(canCommentDemand(rowOf(DEMAND_STATUS.processing), noUse)).toBe(false)
  })
})

describe('状态/优先级词面与徽标色', () => {
  it('状态选项码值 0~5 与生成链词面一一对齐', () => {
    expect(DEMAND_STATUS_OPTIONS.map((o) => o.code)).toEqual([0, 1, 2, 3, 4, 5])
    expect(DEMAND_STATUS_OPTIONS.map((o) => o.label)).toEqual([
      DEMAND_STATES.pending, DEMAND_STATES.processing, DEMAND_STATES.waitingAccept,
      DEMAND_STATES.done, DEMAND_STATES.rejected, DEMAND_STATES.cancelled,
    ])
  })

  it('状态徽标色: 完成绿 / 驳回红 / 取消灰 / 处理中蓝 / 待受理与待验收橙', () => {
    expect(demandStatusTone(DEMAND_STATUS.done)).toBe('up')
    expect(demandStatusTone(DEMAND_STATUS.rejected)).toBe('down')
    expect(demandStatusTone(DEMAND_STATUS.cancelled)).toBe('mute')
    expect(demandStatusTone(DEMAND_STATUS.processing)).toBe('info')
    expect(demandStatusTone(DEMAND_STATUS.pending)).toBe('warn')
    expect(demandStatusTone(DEMAND_STATUS.waitingAccept)).toBe('warn')
  })

  it('优先级徽标色: 高红 / 中橙 / 低灰', () => {
    expect(demandPriorityTone(1)).toBe('down')
    expect(demandPriorityTone(2)).toBe('warn')
    expect(demandPriorityTone(3)).toBe('mute')
  })

  it('当事人判据按显示名相等, 空名不认任何人', () => {
    expect(demandRoleOf(rowOf(0), { name: ' 张三 ' })).toEqual({ submitter: true, handler: false })
    expect(demandRoleOf(rowOf(0), { name: '' })).toEqual({ submitter: false, handler: false })
  })
})

/** 状态码 → 生成链键 (仅测试断言文案用) */
function statusKeyOf(status: number): keyof typeof DEMAND_STATES {
  if (status === DEMAND_STATUS.pending) return 'pending'
  if (status === DEMAND_STATUS.processing) return 'processing'
  if (status === DEMAND_STATUS.waitingAccept) return 'waitingAccept'
  if (status === DEMAND_STATUS.done) return 'done'
  if (status === DEMAND_STATUS.rejected) return 'rejected'
  return 'cancelled'
}