// OPT-19 (质量对比 §2.3「13 模块样板复制」): src/data/helpers.ts 共享样板层契约单测
// unwrap/unwrapRow 判码分流 · withArrayKeys 兜底 · logHydrate/makeBoot 换水单飞
// (B9b: bootstrapTables/tableRows 读键块随聚合退役删除, 32 读键全走各域 GET 端点)
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { logHydrate, makeBoot, unwrap, unwrapRow, withArrayKeys, BOOT_ERRORS,
} from '@/data/helpers'
import { daysBetween, money0 } from '@/utils/format'

describe('unwrap / unwrapRow 判码分流', () => {
  it('OK 且 data 非空: 原样返回', () => {
    expect(unwrap({ code: 'OK', data: { id: '1' } }, '保存')).toEqual({ id: '1' })
  })
  it('非 OK: 取 message; 无 message 折成「{action}失败 (code)」', () => {
    expect(() => unwrap({ code: 'STL-0002', message: '终态不可操作', data: null }, '审批通过')).toThrow('终态不可操作')
    expect(() => unwrap({ code: 'PRJ-0009', data: null }, '催办')).toThrow('催办失败 (PRJ-0009)')
  })
  it('OK 但 data 缺失: unwrap 抛「{action}失败」(data 恒非空端点的收窄出口)', () => {
    expect(() => unwrap({ code: 'OK', data: null }, '保存项目')).toThrow('保存项目失败')
  })
  it('unwrapRow: data 缺失抛调用方传的「主档不存在」同源文案', () => {
    expect(() => unwrapRow({ code: 'OK', data: null }, '保存项目', '项目不存在或已删除')).toThrow('项目不存在或已删除')
    expect(unwrapRow({ code: 'OK', data: { id: '2' } }, '保存项目', '项目不存在或已删除')).toEqual({ id: '2' })
  })
  it('unwrapRow: 传 normalize 则对行原地套用 (数组键兜底挂在这里)', () => {
    const row = unwrapRow({ code: 'OK', data: { id: '3', logs: '错位串' } as object }, '保存', '没了', (r) => withArrayKeys(r as { id: string } & Record<string, unknown>, ['logs']))
    expect(row).toEqual({ id: '3', logs: [] })
  })
})

describe('withArrayKeys 数组键兜底', () => {
  it('数组键保留引用内容, 非数组(null/undefined/错位值)替换 []', () => {
    const logs = [{ at: '1' }]
    expect(withArrayKeys({ logs, note: 'x' } as { logs: unknown, note: string }, ['logs'])).toEqual({ logs, note: 'x' })
    expect(withArrayKeys({ logs: null } as { logs: unknown }, ['logs'])).toEqual({ logs: [] })
    expect(withArrayKeys({} as { logs?: unknown }, ['logs'])).toEqual({ logs: [] })
    expect(withArrayKeys({ logs: '错位' } as { logs: unknown }, ['logs'])).toEqual({ logs: [] })
  })
  it('不认识的键不动、原行不被改写 (返回副本)', () => {
    const raw = { a: 1, b: [2], c: 's' }
    const out = withArrayKeys(raw as unknown as { b: number[] }, ['b', 'zz' as keyof { b: number[] }])
    expect(out).toEqual({ a: 1, b: [2], c: 's', zz: [] })
    expect(out).not.toBe(raw)
  })
})

describe('logHydrate / makeBoot 换水单飞', () => {
  let warn: ReturnType<typeof vi.spyOn>
  beforeEach(() => {
    warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined)
  })
  afterEach(() => {
    vi.restoreAllMocks()
  })
  it('logHydrate: 中性文案「[域] bootstrap 预取失败:」(L23 起不再断言回落 mock —— 真轨已无 mock 可回落)', () => {
    logHydrate('projects', new Error('x'))
    expect(warn).toHaveBeenCalledWith('[projects] bootstrap 预取失败:', expect.any(Error))
  })
  it('makeBoot: 开关关=不跑 hydrate', async () => {
    const run = vi.fn(async () => undefined)
    await makeBoot(false, run, 'd').boot()
    expect(run).not.toHaveBeenCalled()
  })
  it('makeBoot: 成功后 promise 去重 (多次调用共用一次 hydrate)', async () => {
    const run = vi.fn(async () => undefined)
    const { boot } = makeBoot(true, run, 'd')
    const p1 = boot(); const p2 = boot()
    expect(p1).toBe(p2)
    await p1
    expect(run).toHaveBeenCalledTimes(1)
  })
  it('makeBoot: 失败清槽可重试 + 挂域级错误(BOOT_ERRORS) + 落降级日志; 返回 resolved 不向外抛', async () => {
    let boom = true
    const run = vi.fn(async () => { if (boom) throw new Error('断网') })
    const { boot } = makeBoot(true, run, 'flows')
    await expect(boot()).resolves.toBeUndefined() // 已 catch, rejection 不外泄
    expect(warn).toHaveBeenCalledWith('[flows] bootstrap 预取失败:', expect.any(Error))
    expect(BOOT_ERRORS['flows']).toBe('断网') // L23: 人话错误挂出 (DataLoadBanner 消费)
    boom = false
    await boot() // 槽已清: 第二次真重跑
    expect(run).toHaveBeenCalledTimes(2)
    expect(BOOT_ERRORS['flows']).toBeUndefined() // 落位清错误 (警示条消失)
  })
  it('makeBoot.reset: 成功后作废备忘, 下次 boot 真发 hydrate (读模型 K1 手动重取)', async () => {
    const run = vi.fn(async () => undefined)
    const { boot, reset } = makeBoot(true, run, 'proj')
    await boot()
    expect(run).toHaveBeenCalledTimes(1)
    reset()
    await boot()
    expect(run).toHaveBeenCalledTimes(2) // 备忘已作废: 真发第二次
    await boot()
    expect(run).toHaveBeenCalledTimes(2) // 重发落位后恢复去重
  })
  it('makeBoot.reset: 失败后槽本为 null, reset 幂等无害, 再次调用仍真发重试', async () => {
    let boom = true
    const run = vi.fn(async () => { if (boom) throw new Error('断网') })
    const { boot, reset } = makeBoot(true, run, 'proj2')
    await boot() // 失败: 槽清空 + 挂 BOOT_ERRORS
    expect(BOOT_ERRORS['proj2']).toBe('断网')
    reset()
    boom = false
    await boot()
    expect(run).toHaveBeenCalledTimes(2) // 失败后点钮能真发 (refreshProjects 链路)
    expect(BOOT_ERRORS['proj2']).toBeUndefined()
  })
})

describe('daysBetween (单源 @/utils/format, biz/contracts 再导出)', () => {
  it('b - a 天数; 空串记 0', () => {
    expect(daysBetween('2026-09-01', '2026-09-20')).toBe(19)
    expect(daysBetween('2026-09-20', '2026-09-01')).toBe(-19)
    expect(daysBetween('', '2026-09-01')).toBe(0)
  })
})

describe('money0 (SRC utils/format.js:11; 表格 0 显示成空白, 一屏 0.00 会淹掉有数的行)', () => {
  it('null/undefined/0 → 空串; 有数走 money 千分位两位小数', () => {
    expect(money0(null)).toBe('')
    expect(money0(undefined)).toBe('')
    expect(money0(0)).toBe('')
    expect(money0(12000)).toBe('12,000.00')
  })
})
