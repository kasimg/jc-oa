// D2 directory 归口件契约单测 (B9b 翻独立端点轨): GET /api/directory 换水落位 /
// 缺行显式警示不回落 (L23) / makeBoot 失败清槽可重试 + 成功单飞。
// 一条用例走完整生命周期 —— makeBoot 的 boot 槽闭包在模块内, 成功后缓存,
// 拆多条用例会互相吃到上一条的槽位 (失败清槽/成功缓存正是被钉的语义)。
import { afterEach, describe, expect, it, vi } from 'vitest'

import { DIRECTORY, ensureDirectory } from '@/data/directory'
import { BOOT_ERRORS } from '@/data/helpers'

describe('directory 归口件 (D2, B9b 端点轨)', () => {
  afterEach(() => {
    delete BOOT_ERRORS.directory
    DIRECTORY.splice(0, DIRECTORY.length)
    vi.unstubAllGlobals()
  })

  it('缺行: BOOT_ERRORS 显式警示 + 目录保持空 (L23 不回落) → 修复后重试落位并清错 → 成功单飞', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, json: async () => ({ code: 'OK', data: null }) })))
    await ensureDirectory()
    expect(BOOT_ERRORS.directory).toContain('缺目录行')
    expect(DIRECTORY).toEqual([])

    const rows = [{ username: 'admin', displayName: '管理员', role: 'admin', roleName: '系统管理员' }]
    // makeBoot 失败清槽: 下次调用真重发 (可重试语义与原 bootstrap 轨同)
    const fetchOk = vi.fn(async () => ({ ok: true, json: async () => ({ code: 'OK', data: rows }) }))
    vi.stubGlobal('fetch', fetchOk)
    await ensureDirectory()
    expect(BOOT_ERRORS.directory).toBeUndefined()
    expect(DIRECTORY).toEqual(rows)

    await ensureDirectory()
    expect(fetchOk).toHaveBeenCalledTimes(1) // 成功单飞: 不再重发
  })
})
