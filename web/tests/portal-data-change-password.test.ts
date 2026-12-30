// 供应商门户数据层改密：统一响应解包校验业务码，后端拒绝时把真实错误抛出（不再吞错）
import { beforeEach, describe, expect, it, vi } from 'vitest'

const mocks = vi.hoisted(() => ({ post: vi.fn(), get: vi.fn() }))
vi.mock('@/api/http', () => ({ post: mocks.post, get: mocks.get }))

import { changePassword } from '../portal/src/data'

beforeEach(() => {
  mocks.post.mockReset()
})

describe('portal changePassword', () => {
  it('业务码非 OK 时抛出后端报错文案', async () => {
    mocks.post.mockResolvedValue({ code: 'SYS-0004', message: '原密码不正确', data: null })
    await expect(changePassword('old', 'NewPass123')).rejects.toThrow('原密码不正确')
  })

  it('业务码 OK 且 data=null 时正常返回', async () => {
    mocks.post.mockResolvedValue({ code: 'OK', message: 'ok', data: null })
    await expect(changePassword('old', 'NewPass123')).resolves.toBeUndefined()
  })
})
