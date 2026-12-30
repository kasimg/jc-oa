// 供应商使用手册 (门户 /guide.html) 接线单测:
// ① 邀约整段消息带手册链接, 链接从入驻链接同源推导 (测试/正式环境各自成链, 不另配地址)
// ② 手册页注册为门户第二构建入口, 激活页/登录页两处入口都链到它 —— 防后续改版悄悄丢入口
import { describe, expect, it } from 'vitest'
import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'
import { guideUrlOf, inviteMessage } from '@/biz/supplier'

const WEB = fileURLToPath(new URL('..', import.meta.url))
const read = (p: string): string => readFileSync(join(WEB, p), 'utf8')

describe('guideUrlOf: 手册地址 = 入驻链接同源 /guide.html', () => {
  it('正式域名 / 测试裸口 / 本机 dev 三档', () => {
    expect(guideUrlOf('https://partner.example.com/invite/0a1b2c3d')).toBe('https://partner.example.com/guide.html')
    expect(guideUrlOf('http://192.0.2.10:8096/invite/0a1b2c3d')).toBe('http://192.0.2.10:8096/guide.html')
    expect(guideUrlOf('http://localhost:5175/invite/0a1b2c3d')).toBe('http://localhost:5175/guide.html')
  })

  it('门户挂子路径时保留前缀', () => {
    expect(guideUrlOf('https://example.com/partner/invite/0a1b2c3d')).toBe('https://example.com/partner/guide.html')
  })
})

describe('inviteMessage: 整段消息带手册链接与对接人提示', () => {
  const msg = inviteMessage('镇江演示数据有限公司', 's0012', 'https://partner.example.com/invite/0a1b2c3d')
  const lines = msg.split('\n')

  it('账号 / 入驻链接 / 手册链接逐行在位, 手册紧跟操作说明之后', () => {
    expect(lines[0]).toBe('【嘉创科技供应商门户入驻邀请】')
    expect(lines).toContain('登录账号：s0012')
    expect(lines).toContain('入驻链接：https://partner.example.com/invite/0a1b2c3d')
    expect(lines).toContain('使用手册（第一次使用建议先看）：https://partner.example.com/guide.html')
    expect(lines.findIndex((l) => l.startsWith('使用手册'))).toBe(lines.findIndex((l) => l.startsWith('请用浏览器打开')) + 1)
  })

  it('规则行与对接人提示收尾', () => {
    expect(msg).toContain('链接 7 天内有效、仅可使用一次')
    expect(lines.at(-1)).toBe('如有疑问，请联系您的商务对接人。')
  })
})

describe('手册页接线', () => {
  it('guide.html 在门户根且注册为构建入口', () => {
    expect(existsSync(join(WEB, 'portal/guide.html'))).toBe(true)
    expect(read('vite.portal.config.ts')).toMatch(/guide:\s*fileURLToPath\(new URL\('\.\/portal\/guide\.html'/)
  })

  it('激活页与登录页都有手册入口', () => {
    for (const p of ['portal/src/views/invite/index.vue', 'portal/src/views/login/index.vue']) {
      expect(read(p), p).toContain('href="/guide.html"')
    }
  })
})
