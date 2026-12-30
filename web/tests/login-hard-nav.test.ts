// 登录成功整页重载钉 (委托授权修刀 2026-10-30, 腾讯冒烟发现 E 跨账号残影): data 层模块级
// 台账 + makeBoot 成功备忘是进程级单例, 登录若走 SPA 内跳转, 上一账号灌过的台账原样带进
// 新会话 (残影实测: wangtingwei 登出 → linchuan 登录, /team 仍见前账号行集)。登录是账号
// 边界, 三处成功路径 (mock/API/首登改密) 一律整页重载, 禁 router.push 回潮。
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'

const WEB = fileURLToPath(new URL('..', import.meta.url))
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

describe('登录成功 = 整页重载 (跨账号残影防线, 2026-10-30)', () => {
  const src = read('src/views/login/index.vue')

  it('成功出口是 window.location.href, SPA 内跳转不在场', () => {
    // 落点统一 (2026-11-15 工作台全退役): 全员落员工中心, 整页重载, SPA 内跳转照旧不在场。
    expect(src).toContain("window.location.href = '/mine'")
    expect(src).not.toContain('router.push')
    expect(src).not.toContain('from \'vue-router\'')
  })
})
