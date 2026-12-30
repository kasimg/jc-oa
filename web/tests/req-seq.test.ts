import { describe, expect, it } from 'vitest'
import { reqSeq } from '@/utils/reqSeq'

// 列表竞态守卫单源 (花名册/薪酬/考勤接入): 同源并发加载只认最后一次, 晚到响应丢弃
describe('reqSeq', () => {
  it('最新序号放行, 旧序号拦截', () => {
    const s = reqSeq()
    const a = s.next()
    expect(s.isLatest(a)).toBe(true)
    const b = s.next()
    expect(s.isLatest(b)).toBe(true)
    expect(s.isLatest(a)).toBe(false)
  })
  it('序号严格递增且互不串号', () => {
    const s = reqSeq()
    expect(s.next()).not.toBe(s.next())
    expect(reqSeq().isLatest(s.next())).toBe(false)
  })
})
