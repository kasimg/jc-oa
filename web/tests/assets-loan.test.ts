// AB3 租借在外单测: assetLoan 判据全支路 (与 server AssetMapping.loanOf 同判据互为校验) +
// daysToDue/dueState 三档边界 (正好 30 天/负一天, AB7 看板共用件) + loanDueState 占位 +
// 台账租借列/筛选与详情在借信息行扫描钉 (文案单源钉, assets-f124 先例;
// 弹窗显隐扫描面已随 2026-10-20 手工流转弹窗退役删除 —— 在借行的写入口 = FM-ASSET-LOAN 申请单)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import {
  assetLoan,
  daysToDue,
  dueState,
  loanDueState,
  DUE_STATES,
  type AssetLog,
} from '@/data/assets'

const VIEW = readFileSync('src/views/assets/index.vue', 'utf8')

function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

beforeEach(() => {
  stubSession()
})
afterEach(() => {
  vi.unstubAllGlobals()
})

/** 造一条日志 (dueOn 传 undefined = 不带键, 传 '' = 带空键, 两者口径都是「未带日期」) */
function log(kind: AssetLog['kind'], dueOn?: string, who = '张三'): AssetLog {
  return { id: 'AL1', assetId: 'A1', kind, who, at: '2026-10-10', note: '', by: '管理员', ...(dueOn === undefined ? {} : { dueOn }) }
}

describe('assetLoan 判据 (前后端同判据)', () => {
  it('领用带日期 = 在借, 带出 {dueOn, 登记时间, 领用人}', () => {
    expect(assetLoan([log('领用', '2026-11-15', '张三')], 'A1')).toEqual({
      dueOn: '2026-11-15', at: '2026-10-10', who: '张三',
    })
  })

  it('领用不带日期 = 长期配发, 清在借 (缺键与空串同口径)', () => {
    expect(assetLoan([log('领用')], 'A1')).toBeNull()
    expect(assetLoan([log('领用', '')], 'A1')).toBeNull()
  })

  it('归还 / 报废 / 丢失清在借', () => {
    const loaned = [log('领用', '2026-11-15')]
    expect(assetLoan([...loaned, log('归还', undefined, '')], 'A1')).toBeNull()
    expect(assetLoan([...loaned, log('报废', undefined, '')], 'A1')).toBeNull()
    expect(assetLoan([...loaned, log('丢失', undefined, '')], 'A1')).toBeNull()
  })

  it('送修 / 修复 / 盘点不清 —— 修着也欠着', () => {
    const loaned = [log('领用', '2026-11-15')]
    expect(assetLoan([...loaned, log('送修', undefined, '')], 'A1')).toEqual({ dueOn: '2026-11-15', at: '2026-10-10', who: '张三' })
    expect(assetLoan([...loaned, log('送修'), log('修复', undefined, '')], 'A1')).not.toBeNull()
    expect(assetLoan([...loaned, log('盘点', undefined, '')], 'A1')).not.toBeNull()
  })

  it('调拨换人带新日期 = 在借行切到调拨行; 调拨不带日期 = 长期配发清', () => {
    const logs = [log('领用', '2026-11-15'), log('调拨', '2026-12-01', '李四')]
    expect(assetLoan(logs, 'A1')).toEqual({ dueOn: '2026-12-01', at: '2026-10-10', who: '李四' })
    expect(assetLoan([log('领用', '2026-11-15'), log('调拨', undefined, '李四')], 'A1')).toBeNull()
  })

  it('归还后送修不复活在借; 他资产的日志不干扰', () => {
    expect(assetLoan([log('领用', '2026-11-15'), log('归还', undefined, ''), log('送修')], 'A1')).toBeNull()
    expect(assetLoan([log('领用', '2026-11-15'), { ...log('送修'), assetId: 'B2' }], 'A1')).not.toBeNull()
  })
})

describe('日期档三函数 (AB7 看板共用件)', () => {
  const today = '2026-10-17'

  it('daysToDue: 日期缺失返回 null, 负 = 已过期', () => {
    expect(daysToDue('', today)).toBeNull()
    expect(daysToDue(null, today)).toBeNull()
    expect(daysToDue(undefined, today)).toBeNull()
    expect(daysToDue(today, today)).toBe(0)
    expect(daysToDue('2026-11-16', today)).toBe(30)
    expect(daysToDue('2026-10-16', today)).toBe(-1)
  })

  it('dueState 三档边界: 正好 30 天 = 临期, 31 = 未到期, 负一天 = 已过期, 空 = 未填', () => {
    expect(dueState('2026-11-16', today)).toBe('soon') // 正好 30 天
    expect(dueState('2026-11-15', today)).toBe('soon')
    expect(dueState('2026-11-17', today)).toBe('ok')
    expect(dueState('2026-10-16', today)).toBe('overdue') // 负一天
    expect(dueState(today, today)).toBe('soon') // 今天到期 = 临期
    expect(dueState('', today)).toBe('none')
    expect(dueState('2026-10-24', today, 7)).toBe('soon') // 窗宽可调
    expect(dueState('2026-10-25', today, 7)).toBe('ok')
  })

  it('loanDueState: 不在借 = 「未租借」占位, 在借走日期档 (含未填兜底)', () => {
    expect(loanDueState(null, today)).toBe('notRented')
    expect(DUE_STATES.notRented).toBe('未租借')
    expect(loanDueState({ dueOn: '2026-11-16', at: '2026-10-10', who: '张三' }, today)).toBe('soon')
    expect(loanDueState({ dueOn: '2026-10-16', at: '2026-10-10', who: '张三' }, today)).toBe('overdue')
    expect(loanDueState({ dueOn: '', at: '2026-10-10', who: '张三' }, today)).toBe('none')
  })
})

describe('台账租借面 (扫描钉)', () => {
  it('台账: 租借状态列 + 两值筛选 + 详情在借信息行, 判据引 loanOf 单源查表 (2026-11-05 派生信息表收编)', () => {
    expect(VIEW).toContain('租借状态')
    expect(VIEW).toContain('LOAN_STATES.onLoan')
    expect(VIEW).toContain('LOAN_STATES.notRented')
    expect(VIEW).toContain('loanOf(a)')
    expect(VIEW).not.toContain('assetLoan(ASSET_LOGS')
    expect(VIEW).toContain('在借信息')
  })

  it('手工流转弹窗已退役: 台账无「流转」按钮、无登记流转/登记归还入口 (在借写入口 = FM-ASSET-LOAN 申请单)', () => {
    expect(VIEW).not.toContain('登记流转')
    expect(VIEW).not.toContain('登记归还')
    expect(VIEW).not.toContain('openFlow')
  })
})
