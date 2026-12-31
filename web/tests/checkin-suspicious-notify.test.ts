// 可疑打卡通知接收人数据层 (2026-12-07 可疑卡通知刀):
// ① mock 轨: 保存只改内存不发网络 ② API 轨: /config 键 JSON 数组回灌 + 缺键/脏值回落空表
// + 保存端点请求体形状/返回回灌/业务码上抛 (照 system-wiring.test.ts 双轨形状)
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { SYSTEM_API_ON } from '@/data/system'
import { CHECKIN_SUSPICIOUS_NOTIFY, saveCheckinSuspiciousNotify } from '@/data/systemCheckin'
import { PERSON_ACCOUNTS, type PersonCandidateRow } from '@/data/personSource'
import { receiverOptions } from '@/biz/people'

describe('可疑打卡通知接收人 mock 轨', () => {
  it('保存只改内存台账, 空表 = 清空', async () => {
    expect(SYSTEM_API_ON).toBe(false)
    await saveCheckinSuspiciousNotify(['7', '9'])
    expect(CHECKIN_SUSPICIOUS_NOTIFY.userIds).toEqual(['7', '9'])
    await saveCheckinSuspiciousNotify([])
    expect(CHECKIN_SUSPICIOUS_NOTIFY.userIds).toEqual([])
  })
})

describe('接收人候选构造 (2026-12-16 样式收敛: MultiSelect 壳 id 域)', () => {
  function row(userId: string, nickname: string): PersonCandidateRow {
    return {
      employeeId: `e${userId}`, empName: nickname, departmentId: 'd1', departmentName: '测试部',
      userId, nickname, workStatus: 2, jobPositionId: 'p1', jobPositionName: '测试岗',
    }
  }

  afterEach(() => {
    PERSON_ACCOUNTS.splice(0, PERSON_ACCOUNTS.length)
  })

  it('值域 = 账号 id (非显示名), 候选词面 名（#id）区分重名; 标签姓名与详情也按 ID 各自携带', () => {
    PERSON_ACCOUNTS.push(row('101', '张三'), row('102', '张三'))
    expect(receiverOptions()).toEqual([
      { v: '101', t: '张三（#101）', name: '张三', detail: '张三 · 测试部 · 测试岗 · 账号 #101' },
      { v: '102', t: '张三（#102）', name: '张三', detail: '张三 · 测试部 · 测试岗 · 账号 #102' },
    ])
  })

  it('档案姓名优先于显示名; 不同显示名补在详情里', () => {
    PERSON_ACCOUNTS.push({ ...row('103', '三哥'), empName: '张三' })
    const [opt] = receiverOptions()
    expect(opt?.name).toBe('张三')
    expect(opt?.t).toBe('三哥（#103）')
    expect(opt?.detail).toContain('显示名 三哥')
    expect(opt?.detail).toContain('账号 #103')
  })

  it('keep 兜住池外原值 (配置里已停用账号不许悄悄摘掉), 池内去重', () => {
    PERSON_ACCOUNTS.push(row('101', '张三'))
    expect(receiverOptions(['999', '101'])).toEqual([
      { v: '999', t: '用户 #999', name: '用户 #999', detail: '用户 #999' },
      { v: '101', t: '张三（#101）', name: '张三', detail: '张三 · 测试部 · 测试岗 · 账号 #101' },
    ])
  })

  it('池未落位显式空池不回落, 仅 keep 原值', () => {
    expect(receiverOptions()).toEqual([])
    expect(receiverOptions(['7'])).toEqual([{ v: '7', t: '用户 #7', name: '用户 #7', detail: '用户 #7' }])
  })
})

describe('可疑打卡通知接收人 API 轨', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    vi.resetModules()
  })

  interface Call { url: string; body?: unknown }

  /** 假后端: /config 回新键 (值可控) + 保存端点回显名单; 其余读端点给空壳防预取炸 */
  function fakeFetch(configRaw: unknown, calls: Call[]): ReturnType<typeof vi.fn> {
    const envelope = (data: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      ({ ok: true, json: async () => ({ code: 'OK', message: 'ok', data }) })
    const shell = (rows: unknown): { ok: boolean, json: () => Promise<{ code: string, message: string, data: unknown }> } =>
      envelope({ rows, hiddenColumns: {} })
    return vi.fn(async (url: string, init?: RequestInit) => {
      calls.push({ url, body: init?.body ? JSON.parse(String(init.body)) : undefined })
      if (url.endsWith('/api/config')) {
        return shell({ 'checkin.suspicious_notify_users': configRaw })
      }
      if (url.endsWith('/api/system/checkinSuspiciousNotifySave')) {
        const body = JSON.parse(String(init?.body)) as { userIds: string[] }
        if (body.userIds.includes('bad')) {
          return { ok: true, json: async () => ({ code: 'SYS-0063', message: '通知接收人「bad」不是启用的内部账号', data: null }) }
        }
        return envelope(body.userIds)
      }
      if (url.endsWith('/api/dictTypes') || url.endsWith('/api/channels')) return shell([])
      if (url.endsWith('/api/DICT')) return shell({})
      throw new Error(`未预置的 URL: ${url}`)
    })
  }

  async function importTrack(configRaw: unknown, calls: Call[]): Promise<typeof import('@/data/systemCheckin')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'system')
    vi.stubGlobal('fetch', fakeFetch(configRaw, calls))
    return await import('@/data/systemCheckin')
  }

  it('loadCheckinParams 回灌 JSON 字符串数组; 非字符串元素剔除, 缺键/脏值回落空表', async () => {
    const calls: Call[] = []
    const mod = await importTrack('["7","9"]', calls)
    await mod.loadCheckinParams()
    expect(mod.CHECKIN_SUSPICIOUS_NOTIFY.userIds).toEqual(['7', '9'])

    const mixed = await importTrack('["7", 9]', calls)
    await mixed.loadCheckinParams()
    expect(mixed.CHECKIN_SUSPICIOUS_NOTIFY.userIds).toEqual(['7'])

    const dirty = await importTrack('not-json', calls)
    await dirty.loadCheckinParams()
    expect(dirty.CHECKIN_SUSPICIOUS_NOTIFY.userIds).toEqual([])

    const missing = await importTrack(undefined, calls)
    await missing.loadCheckinParams()
    expect(missing.CHECKIN_SUSPICIOUS_NOTIFY.userIds).toEqual([])
  })

  it('保存端点: 请求体形状 + 返回回灌 + 业务码上抛', async () => {
    const calls: Call[] = []
    const mod = await importTrack('[]', calls)
    await mod.saveCheckinSuspiciousNotify(['7', '9'])
    expect(calls.at(-1)).toEqual({
      url: '/api/system/checkinSuspiciousNotifySave',
      body: { userIds: ['7', '9'] },
    })
    expect(mod.CHECKIN_SUSPICIOUS_NOTIFY.userIds).toEqual(['7', '9'])
    await expect(mod.saveCheckinSuspiciousNotify(['bad'])).rejects.toThrow('不是启用的内部账号')
  })
})