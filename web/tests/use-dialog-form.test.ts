// useDialogForm 单元测试: 提交防重 / validate + onInvalid / act 抛错 + onError / reset / fail
import { describe, expect, it, vi } from 'vitest'
import { useDialogForm } from '@/composables/useDialogForm'

describe('useDialogForm', () => {
  it('校验失败时写入 err、调用 onInvalid 且不触发 act / onError', async () => {
    const act = vi.fn(async () => 'ok')
    const after = vi.fn()
    const onInvalid = vi.fn()
    const onError = vi.fn()
    const f = useDialogForm({
      validate: () => '请填写名称',
      onInvalid,
      act,
      after,
      onError,
    })
    await f.run()
    expect(f.err.value).toBe('请填写名称')
    expect(f.saving.value).toBe(false)
    expect(onInvalid).toHaveBeenCalledWith('请填写名称')
    expect(act).not.toHaveBeenCalled()
    expect(after).not.toHaveBeenCalled()
    expect(onError).not.toHaveBeenCalled()
  })

  it('act 成功时透传结果给 after 并复位 saving', async () => {
    const after = vi.fn()
    const f = useDialogForm({
      act: async () => 42,
      after,
    })
    await f.run()
    expect(f.err.value).toBe('')
    expect(f.saving.value).toBe(false)
    expect(after).toHaveBeenCalledWith(42)
  })

  it('act 抛错时回显 err、调用 onError 且不走 after', async () => {
    const after = vi.fn()
    const onError = vi.fn()
    const f = useDialogForm({
      act: async () => { throw new Error('保存失败') },
      after,
      onError,
    })
    await f.run()
    expect(f.err.value).toBe('保存失败')
    expect(f.saving.value).toBe(false)
    expect(onError).toHaveBeenCalledWith('保存失败')
    expect(after).not.toHaveBeenCalled()
    f.reset()
    expect(f.err.value).toBe('')
  })

  it('saving 为 true 时防重拦截并发 run', async () => {
    let release!: () => void
    const act = vi.fn(() => new Promise<void>((r) => { release = r }))
    const f = useDialogForm({ act })
    const p1 = f.run()
    const p2 = f.run()
    expect(f.saving.value).toBe(true)
    expect(act).toHaveBeenCalledTimes(1)
    release()
    await Promise.all([p1, p2])
    expect(f.saving.value).toBe(false)
  })
})
