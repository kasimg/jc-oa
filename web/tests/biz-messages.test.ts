// F100 · 消息口径单源 src/biz/messages.ts (借鉴 SRC/web/src/biz/messages.js)
// 类型色六类与图标两枚是「一屏消息分得出哪条是坏消息」的唯一依据, 断言照 SRC
// biz/__tests__/biz-flow.test.js:904-906 的期望逐格钉住; 排序那份将来还要喂顶栏铃铛浮层 (F101),
// 「浮层里的第一条不是列表里的第一条」只能靠两处共用同一个函数来防。
import { describe, expect, it } from 'vitest'
import { BELL_MAX, MSG_AUDIENCE, MSG_TONE, bellRows, messagesSorted, msgIcon, msgTone } from '@/biz/messages'

describe('MSG_TONE 六类配色', () => {
  it('验收/打款 info、结算/催促 warn、催收 down、公告 teal (SRC biz/messages.js:25-26 同值)', () => {
    expect([msgTone('验收'), msgTone('打款')]).toEqual(['info', 'info'])
    expect([msgTone('结算'), msgTone('催促')]).toEqual(['warn', 'warn'])
    expect(msgTone('催收')).toBe('down')
    expect(msgTone('公告')).toBe('teal')
    expect(MSG_TONE['催收']).toBe('down')
  })

  it('认不出的类型落 mute (素色), 不给一个无样式的类名就是本页 badge 的缺省态', () => {
    expect(msgTone('待办')).toBe('mute') // 本仓 seed 用得多的那一类, SRC 表里也没有
    expect(msgTone('notice_broadcast')).toBe('mute')
    expect(msgTone('')).toBe('mute')
    expect(msgTone(undefined)).toBe('mute')
  })
})

describe('msgIcon 两枚', () => {
  it('公告是发出去的 send, 其余都是等你处理的 bell', () => {
    expect(msgIcon('公告')).toBe('send')
    expect(['结算', '催收', '催促', '待办', ''].every((t) => msgIcon(t) === 'bell')).toBe(true)
  })

  it('供应商变更三枚 (V190 收编换独立 key) 沿用原「公告」视觉: teal + send, 不退化', () => {
    expect(['supplier_change_submit', 'supplier_change_approved', 'supplier_change_rejected']
      .every((t) => msgTone(t) === 'teal' && msgIcon(t) === 'send')).toBe(true)
  })
})

describe('MSG_AUDIENCE 受众 → 收件角色', () => {
  it('五档键序与值照 SRC AUDIENCE (弹窗下拉的选项顺序就是这一份的键序)', () => {
    expect(Object.keys(MSG_AUDIENCE)).toEqual(['全员', '商务专员', '项目经理', '财务', '供应商'])
    expect(Object.values(MSG_AUDIENCE)).toEqual(['*', 'business', 'pm', 'finance', 'supplier'])
  })
})

describe('messagesSorted', () => {
  it('按时间倒序, 同一时刻按 id 倒序, 且不改动入参数组', () => {
    const rows = [
      { id: 1, createdAt: '2026-09-20 08:00:00' },
      { id: 3, createdAt: '2026-09-22 08:00:00' },
      { id: 2, createdAt: '2026-09-22 08:00:00' },
    ]
    expect(messagesSorted(rows).map((r) => r.id)).toEqual([3, 2, 1])
    expect(rows.map((r) => r.id)).toEqual([1, 3, 2])
  })

  it('API 轨的 ISO 带 T 与 mock 轨的空值都排得动', () => {
    const rows = [
      { id: 'a', createdAt: '2026-09-23T09:00:00' },
      { id: 'b', createdAt: '2026-09-23 08:00:00' },
      { id: 'c' },
    ]
    expect(messagesSorted(rows).map((r) => r.id)).toEqual(['a', 'b', 'c'])
    expect(messagesSorted(undefined)).toEqual([])
  })

  it('同时刻的 Long 字符串 id 按数值倒序 (字典序会把 "9" 排在 "40" 前, 后端行会倒挂)', () => {
    const rows = [
      { id: '9', createdAt: '2026-09-23T09:00:00' },
      { id: '40', createdAt: '2026-09-23T09:00:00' },
      { id: '100', createdAt: '2026-09-23T09:00:00' },
    ]
    expect(messagesSorted(rows).map((r) => r.id)).toEqual(['100', '40', '9'])
    // 非数值 id (本地随机行) 仍走字典序兜底, 不 NaN 比较
    expect(messagesSorted([{ id: 'x1', createdAt: '' }, { id: 'x2', createdAt: '' }]).map((r) => r.id)).toEqual(['x2', 'x1'])
  })
})

describe('bellRows 顶栏浮层取数 (F101)', () => {
  const row = (id: number, min: number): { id: number, type: string, title: string, body: string, link: string, at: string, createdAt: string, read: boolean } => ({
    id,
    type: '结算',
    title: `第 ${id} 条`,
    body: '正文',
    link: 'settle',
    at: `${min} 分钟前`,
    createdAt: `2026-09-29 09:${String(min).padStart(2, '0')}:00`,
    read: false,
  })

  it('最多 8 条 (SRC BellPop BELL_MAX), 且第一条就是列表页排序后的第一条', () => {
    const rows = Array.from({ length: 13 }, (_, i) => row(i + 1, i + 1))
    const got = bellRows(rows)
    expect(got).toHaveLength(BELL_MAX)
    expect(got.map((r) => r.id)).toEqual([13, 12, 11, 10, 9, 8, 7, 6])
    expect(got[0]!.id).toBe(messagesSorted(rows)[0]!.id)
  })

  it('空表给空数组, 浮层据此出「没有消息」而不是崩', () => {
    expect(bellRows(undefined)).toEqual([])
    expect(bellRows([])).toEqual([])
  })

  it('不改动入参 (浮层与列表页读同一份 reactive 表)', () => {
    const rows = [row(1, 1), row(2, 2)]
    bellRows(rows)
    expect(rows.map((r) => r.id)).toEqual([1, 2])
  })
})
