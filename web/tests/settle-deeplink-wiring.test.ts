// /settle 深链 (?id= 申请详情 / ?billId= 结算单详情) 接线守卫: 消息 jump_url 已带单号 (V171/V180/V264),
// web 端据 query 落点。这里钉源码接线形状 —— 页面挂载/缓存两条路都调同一份 consumeQuery (只验接线,
// 不 mount 整页: 页面重依赖三键 boot 与权限钩子, mount 成本远高于收益)。
import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const src = readFileSync(resolve(__dirname, '../src/views/settle/index.vue'), 'utf8')

describe('settle 深链接线', () => {
  it('applyId 走 record 页签 + boot 后 nextTick 开 note 面板抽屉', () => {
    expect(src).toMatch(/tab\.value = 'record'/)
    expect(src).toMatch(/ensureSettlesBoot\(\)\.then\(\(\) => nextTick\(\(\) => recordRef\.value\?\.openDetail\(applyId\)\)\)/)
  })

  it('billId 走 bill 页签 + 直接置 billDetailId (弹窗 props 驱动)', () => {
    expect(src).toMatch(/tab\.value = 'bill'/)
    expect(src).toMatch(/billDetailId\.value = billId/)
  })

  it('?tab=urge&sub=records 透传面板记录签: 只认 records, 未知值折空回默认', () => {
    expect(src).toMatch(/else if \(q\.tab === 'urge'\) \{[\s\S]*?urgeSub\.value = q\.sub === 'records' \? 'records' : ''/)
    expect(src).toMatch(/<SettleUrgePanel[\s\S]*?:sub="urgeSub"/)
  })

  it('读完清 query: 四个旧参数与 id/billId 任一在场即 replace', () => {
    expect(src).toMatch(/q\.tab \|\| q\.new \|\| q\.proj \|\| q\.sup \|\| applyId \|\| billId/)
    expect(src).toMatch(/router\.replace\(\{ path: '\/settle', query: \{\} \}\)/)
  })

  it('首挂与缓存期两条入口共用 consumeQuery (KeepAlive 缓存期再点消息)', () => {
    expect(src).toMatch(/onMounted\(\(\) => \{[\s\S]*?consumeQuery\(\)/)
    expect(src).toMatch(/useSelfQueryWatch\('settle', \(\) => \[route\.query\.id, route\.query\.billId\], \(\) => consumeQuery\(\)\)/)
  })

  it('自域守卫: consumeQuery 首行判 route.name (失活期不响应别页 query)', () => {
    // 2026-11-16 串扰修复: KeepAlive 失活期 watch 照常触发, 无守卫会把别页 ?tab= 当自家深链再 replace 回 /settle
    expect(src).toMatch(/function consumeQuery\(\): void \{[\s\S]*?if \(route\.name !== 'settle'\) return/)
  })
})
