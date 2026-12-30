// 日报口径层单测 (F73, 借 SRC/web/src/biz/daily.js 的汇总填写语义)
// 钉死三件事: ①汇总单轨后量进项目总量, 供应商维度拆分与家数 (supCount/bySup) 已删; ②合格率按产量加权、未填不参与;
// ③页签行一天一行。全部纯函数, 数据由调用方传入 (biz 分层约定)。
import { describe, expect, it } from 'vitest'
import {
  DAILY_ALL, DAILY_ALL_NAME, dailyAllCombos, dailyAllQty, dailyRows, daySummary,
  fillStages, isDailyAll, weightedRate,
} from '@/biz/daily'
import { projectDone } from '@/biz/pricing'
import type { DailyEntry, Project } from '@/data/projects'

function entry(date: string, sup: string, quality: number | '', qtys: [string, string, number][], heads: Record<string, number> = {}): DailyEntry {
  return { date, sup, by: '管理员', quality, items: qtys.map(([type, unit, qty]) => ({ type, unit, qty })), heads }
}
function proj(daily: DailyEntry[]): Project {
  return {
    id: 'PRJ-T', name: 'T', pm: '甲', state: '执行中', customer: 'C101', started: '', deadline: '',
    accuracy: '', createdAt: '', stages: ['标注'], tags: [], insiders: 0, logs: [],
    parties: [
      { sup: 'S001', items: [{ type: '内容审核', unit: '条', stage: '标注', ap: 1, ar: 2, est: 0, done: 10 }, { type: '切片', unit: '帧', stage: '质检', ap: null, ar: null, est: 0, done: 0 }] },
      { sup: 'S002', items: [{ type: '内容审核', unit: '条', stage: '初审', ap: 1, ar: 2, est: 0, done: 5 }] },
    ],
    pricing: [], daily,
  } as unknown as Project
}

describe('biz/daily 汇总填写口径', () => {
  it('哨兵常量与 isDailyAll', () => {
    expect(DAILY_ALL).toBe('__ALL__')
    expect(DAILY_ALL_NAME).toContain('汇总填写')
    expect(isDailyAll(DAILY_ALL)).toBe(true)
    expect(isDailyAll('S001')).toBe(false)
  })

  it('daySummary: 按天维度归集; 供应商维度拆分与家数已收 (supCount/bySup 字段已删, 汇总单轨定案7)', () => {
    const p = proj([
      entry('2026-09-20', 'S001', 98, [['内容审核', '条', 100]], { 标注: 4 }),
      entry('2026-09-20', 'S002', '', [['内容审核', '条', 40]]),
      entry('2026-09-20', DAILY_ALL, 90, [['切片', '帧', 30]], { 质检: 2 }),
      entry('2026-09-19', 'S001', 80, [['内容审核', '条', 10]]),
    ])
    const s = daySummary(p, '2026-09-20')
    expect(s.total).toBe(170)
    expect(s.rows).toHaveLength(3)
    expect(s.byUnit['内容审核 · 条']).toBe(140)
    expect(s.byStage).toEqual({ 标注: 4, 质检: 2 })
    // 加权: 未填合格率的 S002 条分子分母都不进 → (100×98 + 30×90)/130 = 96.2 (1 位小数)
    expect(s.rate).toBe(96.2)
    // supUnit 同供应商同组合归并, 每条带自己的加权合格率
    const su = s.supUnit.find((x) => x.sup === 'S001')
    expect(su?.qty).toBe(100)
    expect(su?.rate).toBe(98)
    // 负钉: 供应商维度字段不许回潮 (单轨后恒一家, 拆分与家数无意义)
    expect('supCount' in s).toBe(false)
    expect('bySup' in s).toBe(false)
  })

  it('weightedRate: 产量加权 1 位小数; 全未填 = null; 0 量不抬高权重', () => {
    expect(weightedRate([entry('d', 'S1', 98, [['a', 'b', 100]]), entry('d', 'S2', 60, [['a', 'b', 100]])])).toBe(79)
    expect(weightedRate([entry('d', 'S1', '', [['a', 'b', 50]])])).toBeNull()
    expect(weightedRate([])).toBeNull()
  })

  it('dailyRows: 一天一行, 日期降序; 汇总量单独可取 (dailyAllQty)', () => {
    const p = proj([
      entry('2026-09-19', DAILY_ALL, '', [['内容审核', '条', 300]]),
      entry('2026-09-20', 'S001', 98, [['内容审核', '条', 10]], { 标注: 3 }),
    ])
    const rows = dailyRows(p)
    expect(rows.map((r) => r.date)).toEqual(['2026-09-20', '2026-09-19'])
    expect(rows[1]).toMatchObject({ qty: 300, rate: null, people: 0, n: 1 })
    expect(dailyAllQty(p)).toBe(300)
  })

  it('projectDone 联动: Σ parties done + 汇总量; projectAp 与供应商侧不含汇总 (SRC projDone/projAP 分口径)', () => {
    const p = proj([entry('2026-09-20', DAILY_ALL, '', [['内容审核', '条', 500]])])
    expect(projectDone(p)).toBe(10 + 5 + 500)
  })

  it('组合行: 汇总=全供应商并集按 类型|单位 去重; 环节=条目 stage ∪ 项目 stages', () => {
    const p = proj([])
    expect(fillStages(p, 'S001')).toEqual(['标注', '质检'])
    expect(fillStages(p, DAILY_ALL)).toEqual(['标注', '质检', '初审'])
    const combos = dailyAllCombos(p)
    expect(combos).toHaveLength(2)
    expect(combos[0]).toMatchObject({ type: '内容审核', unit: '条' })
  })
})
