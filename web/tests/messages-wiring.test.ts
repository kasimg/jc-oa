// 消息域双轨接线单测 (契约 docs/api-contracts/message.md §2/§3)
// ① mock 轨 ('mock' 显式): MSG_API_ON 关, MSGS 恒空 (原站抓包 0 行), publishNotice/markAllRead
//    本地 mutate (校验: 标题必填文案与后端 MSG-0001 同字);
// ② API 轨: vi.stubEnv 换轨 + 假 fetch, 验 bootstrap 一键换水 / publish 成功后重拉
//    GET /api/messages 换水收敛 (首行即后端真实 id, 不再本地造假 id 行) / 重拉失败不回滚发布 /
//    read-all await 后逐行置态 / markRead await /msg/read 单行置态 (L08 接真) / 失败抛错不落本地
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 轨须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { MSGS, MSG_API_ON, ensureMsgsBoot, markAllRead, publishNotice, unreadCount } from '@/data/messages'

/** 会话存根: sessionName() 读 localStorage, node 环境没有, 统一 stub (settles/ar 同款) */
function stubSession(): void {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'msg_smoke', name: '消息冒烟账号' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
}

describe('msg 数据层 mock 轨', () => {
  const fetchSpy = vi.fn()

  beforeEach(() => {
    stubSession()
    MSGS.splice(0, MSGS.length)
    vi.stubGlobal('fetch', fetchSpy)
    fetchSpy.mockClear()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it("'mock' 显式开关为关, MSGS 恒空 (原站抓包 0 行), 零网络请求", async () => {
    expect(MSG_API_ON).toBe(false)
    await ensureMsgsBoot()
    expect(fetchSpy).not.toHaveBeenCalled() // 开关关: 模块自挂预取零网络
    expect(MSGS).toHaveLength(0)
    expect(unreadCount.value).toBe(0)
  })

  it('publishNotice 本地 unshift 一行 (notify 构造器形状): 标题文案与后端 MSG-0001 同字, 内容与受众照 SRC checkNotice', async () => {
    await expect(publishNotice('  ', 'x')).rejects.toThrow('公告标题为必填')
    // F100: 正文由「可空」改必填, 文案逐字取 SRC biz/messages.js checkNotice
    await expect(publishNotice('甲', '  ')).rejects.toThrow('内容必填 —— 一条没有正文的公告，收到的人不知道要做什么')
    await expect(publishNotice('甲', '乙', '外包')).rejects.toThrow('受众不对')
    expect(fetchSpy).not.toHaveBeenCalled() // 三条校验全前置在发请求之前: 校验失败零请求
    await publishNotice('9 月全员大会通知', '周五 15:00 一楼会议室')
    expect(MSGS).toHaveLength(1)
    const row = MSGS[0]!
    expect(row.type).toBe('notice_broadcast')
    expect(row.title).toBe('9 月全员大会通知')
    expect(row.body).toBe('周五 15:00 一楼会议室')
    expect(row.link).toBe('')
    expect(Array.isArray(row.to)).toBe(true)
    expect(row.at).toBe('刚刚')
    expect(row.read).toBe(false)
    expect(unreadCount.value).toBe(1)
  })

  it('markAllRead 本地逐行置态: unreadCount 归零, 再发布新行未读数回到 1', async () => {
    await publishNotice('一', '正文一')
    await publishNotice('二', '正文二')
    await markAllRead()
    expect(unreadCount.value).toBe(0)
    expect(MSGS.every((m) => m.read)).toBe(true)
    await publishNotice('三', '正文三')
    expect(unreadCount.value).toBe(1)
  })
})

describe('msg 数据层 API 轨', () => {
  beforeEach(() => {
    stubSession()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
    vi.unstubAllEnvs()
    MSGS.splice(0, MSGS.length)
  })

  function fakeFetch(calls: Array<{ url: string, body?: unknown }>, opts: {
    rows?: unknown, fail?: boolean, inserted?: number, updated?: number,
    /** 发布成功后重拉的权威行 (= 后端 messages 表新增行); 缺省仍回 opts.rows */
    rowsAfterPublish?: unknown, hydrateFailAfterPublish?: boolean,
  }): ReturnType<typeof vi.fn> {
    let published = false
    return vi.fn(async (url: string, init?: { body?: string }) => {
      calls.push({ url, body: init?.body ? JSON.parse(init.body) : undefined })
      if (opts.fail) return { ok: false, status: 500, json: async () => ({}) }
      if (url.endsWith('/msg/publish')) {
        published = true
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { inserted: opts.inserted ?? 1 } }) }
      }
      if (url.endsWith('/msg/read-all')) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { updated: opts.updated ?? 1 } }) }
      }
      if (url.endsWith('/msg/read')) {
        return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { updated: opts.updated ?? 1 } }) }
      }
      if (published && opts.hydrateFailAfterPublish) return { ok: false, status: 500, json: async () => ({}) }
      // B8b 读端点壳 {rows, hiddenColumns} (rows=null 保持现值, [] 合法真空态)
      const rows = published && opts.rowsAfterPublish !== undefined ? opts.rowsAfterPublish : opts.rows
      return { ok: true, json: async () => ({ code: 'OK', message: 'ok', data: { rows, hiddenColumns: {} } }) }
    })
  }

  /** 换轨要靠「先设 env + 再动态 import」, 模块作用域的预取才会带着假 fetch 跑起来 */
  async function importApiTrack(calls: Array<{ url: string, body?: unknown }>, opts: {
    rows?: unknown, fail?: boolean, inserted?: number, updated?: number,
    rowsAfterPublish?: unknown, hydrateFailAfterPublish?: boolean,
  }): Promise<typeof import('@/data/messages')> {
    vi.resetModules()
    vi.stubEnv('VITE_API_DOMAINS', 'msg')
    vi.stubGlobal('fetch', fakeFetch(calls, opts))
    const mod = await import('@/data/messages')
    await mod.ensureMsgsBoot() // 模块自挂的同一 promise 去重
    return mod
  }

  it('读端点一键换水: messages 行包整组替换进 MSGS, 未读数跟随 (B8b)', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const rows = [
      { id: 91, type: 'notice_broadcast', title: '甲', body: '', link: '', to: ['msg_smoke'], at: '刚刚', createdAt: '2026-09-23T09:00:00', read: false },
      { id: 90, type: 'notice_broadcast', title: '乙', body: '已读行', link: '', to: ['msg_smoke'], at: '1 小时前', createdAt: '2026-09-23T08:00:00', read: true },
    ]
    const mod = await importApiTrack(calls, { rows })
    expect(mod.MSG_API_ON).toBe(true)
    expect(calls).toHaveLength(1)
    expect(calls[0]?.url).toBe('/api/messages')
    expect(mod.MSGS).toHaveLength(2)
    expect(mod.MSGS[0]?.title).toBe('甲')
    expect(mod.unreadCount.value).toBe(1)
  })

  it('publish await 后端 {inserted} 成功后重拉 GET /api/messages 换水: 首行 = 后端真实 id, 对该行 markRead 真发真 id', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const before = [
      { id: 91, type: 'notice_broadcast', title: '旧公告', body: '', link: '', to: ['msg_smoke'], at: '昨天', createdAt: '2026-09-22T09:00:00', read: true },
    ]
    const after = [
      { id: 92, type: 'notice_broadcast', title: '全员公告', body: '正文', link: '', to: ['msg_smoke'], at: '刚刚', createdAt: '2026-09-23T09:00:00', read: false },
      ...before,
    ]
    const mod = await importApiTrack(calls, { rows: before, rowsAfterPublish: after, inserted: 2 })
    await mod.publishNotice('全员公告', '正文', '财务')
    const post = calls.find((c) => c.url === '/api/msg/publish')
    expect(post).toBeDefined()
    // 受众与外部渠道都不进请求体: sys_message 无对应列, publish 恒全员广播 (契约 §5-C)
    expect(post?.body).toEqual({ title: '全员公告', body: '正文' })
    // 发布成功后重拉: 列表整组换水为后端权威, 首行 id 是后端真实 id (非 Date.now 假 id)
    expect(calls.filter((c) => c.url === '/api/messages')).toHaveLength(2) // boot 一次 + publish 后重拉一次
    expect(mod.MSGS).toHaveLength(2)
    expect(mod.MSGS[0]?.id).toBe(92)
    expect(mod.MSGS[0]?.title).toBe('全员公告')

    // 假 id 症状根治: 对这行标记已读, 发出去的 id 必须是后端真实 id
    await mod.markRead(mod.MSGS[0]!.id)
    expect(calls.find((c) => c.url === '/api/msg/read')?.body).toEqual({ id: 92 })
    expect(mod.MSGS[0]?.read).toBe(true)
  })

  it('publish 成功但重拉失败: 不抛错、不插假行 (列表保持旧值), 下次换水自愈', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const before = [
      { id: 91, type: 'notice_broadcast', title: '旧公告', body: '', link: '', to: ['msg_smoke'], at: '昨天', createdAt: '2026-09-22T09:00:00', read: false },
    ]
    const mod = await importApiTrack(calls, { rows: before, hydrateFailAfterPublish: true })
    await expect(mod.publishNotice('全员公告', '正文')).resolves.toBeUndefined()
    expect(calls.find((c) => c.url === '/api/msg/publish')).toBeDefined()
    expect(mod.MSGS).toHaveLength(1) // 不插假行
    expect(mod.MSGS[0]?.id).toBe(91) // 旧值留原地 (下次换水自愈)
  })

  it('markRead await /msg/read 后单行置态 (body 只带 {id}); 已读行短路零请求', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const rows = [
      { id: 91, type: 'notice_broadcast', title: '甲', body: '', link: '', to: ['msg_smoke'], at: '刚刚', createdAt: '2026-09-23T09:00:00', read: false },
      { id: 90, type: 'notice_broadcast', title: '乙', body: '已读行', link: '', to: ['msg_smoke'], at: '1 小时前', createdAt: '2026-09-23T08:00:00', read: true },
    ]
    const mod = await importApiTrack(calls, { rows })
    await mod.markRead(91)
    const readCall = calls.find((c) => c.url === '/api/msg/read')
    expect(readCall).toBeDefined()
    expect(readCall?.body).toEqual({ id: 91 }) // L08: 整条 id 原样回传, 后端 Long 两轨 number|string 都收
    expect(mod.unreadCount.value).toBe(0)
    expect(mod.MSGS[0]?.read).toBe(true)

    // 已读行直接短路: 幂等端点少打一枪
    const n = calls.length
    await mod.markRead(90)
    expect(calls).toHaveLength(n)
  })

  it('read-all await 后端 {updated} 后本地逐行置态; 后端失败不落本地且错误上抛', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    // 发布后重拉的权威表 = 两条未读 (行由后端给, 不再本地造)
    const rows = [
      { id: 93, type: 'notice_broadcast', title: '甲', body: '正文甲', link: '', to: ['msg_smoke'], at: '刚刚', createdAt: '2026-09-23T09:00:00', read: false },
      { id: 94, type: 'notice_broadcast', title: '乙', body: '正文乙', link: '', to: ['msg_smoke'], at: '刚刚', createdAt: '2026-09-23T09:01:00', read: false },
    ]
    const mod = await importApiTrack(calls, { rows: [], rowsAfterPublish: rows, updated: 2 })
    await mod.publishNotice('甲', '正文甲')
    await mod.publishNotice('乙', '正文乙')
    expect(mod.unreadCount.value).toBe(2)
    await mod.markAllRead()
    expect(calls.find((c) => c.url === '/api/msg/read-all')).toBeDefined()
    expect(mod.unreadCount.value).toBe(0)
    expect(mod.MSGS.every((m) => m.read)).toBe(true)

    // 失败轨: 后端 500 → publishNotice 抛错, 本地不插行 (不出现假成功行)
    const failing = await importApiTrack([], { fail: true })
    await expect(failing.publishNotice('丙', '正文丙')).rejects.toThrow()
    expect(failing.MSGS).toHaveLength(0)
    await expect(failing.markAllRead()).rejects.toThrow()
  })

  it('bootstrap 失败留空数组可重试: boot 复位后再取真实请求', async () => {
    const calls: Array<{ url: string, body?: unknown }> = []
    const mod = await importApiTrack(calls, { fail: true })
    expect(mod.MSGS).toHaveLength(0)
    await mod.ensureMsgsBoot()
    expect(calls.length).toBeGreaterThanOrEqual(2) // 失败复位后再触发 (而非缓存失败 promise)
  })
})
