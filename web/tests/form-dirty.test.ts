// 表单抽屉脏判定 composable 行为钉 (2026-12-22 抽屉遮罩判脏刀):
// 打开拍快照/深比较/改回原值/嵌套数组/稳定键序/异步回填重拍基线/已动不重置/自定义快照。
import { describe, expect, it } from 'vitest'
import { nextTick, reactive, ref, watch } from 'vue'
import { useFormDirty } from '@/composables/useFormDirty'

describe('useFormDirty 表单模型脏判定', () => {
  it('打开后未动 = clean; 改字段 = dirty; 改回原值 = clean; 关后再开重拍基线', async () => {
    const open = ref(false)
    const form = reactive({ name: '甲', blocks: [{ id: 'b1', rows: [{ qty: '1', remark: '' }] }] })
    const { isDirty } = useFormDirty(form, open)

    expect(isDirty()).toBe(false) // 未打开无基线
    open.value = true
    await nextTick()
    expect(isDirty()).toBe(false)

    form.name = '乙'
    expect(isDirty()).toBe(true)
    form.name = '甲'
    expect(isDirty()).toBe(false)

    // 嵌套数组/对象同算表单模型字段
    form.blocks[0].rows[0].remark = '改备注'
    expect(isDirty()).toBe(true)
    form.blocks[0].rows[0].remark = ''
    expect(isDirty()).toBe(false)

    // 新增/删行算改动
    form.blocks[0].rows.push({ qty: '2', remark: '' })
    expect(isDirty()).toBe(true)

    // 关闭清基线; 再次打开按新初值重拍
    open.value = false
    await nextTick()
    expect(isDirty()).toBe(false)
    open.value = true
    await nextTick()
    expect(isDirty()).toBe(false)
  })

  it('打开时消费方 watch(open) 同步回填: nextTick 快照拍到回填后的值, 不误报脏', async () => {
    const open = ref(false)
    const form = reactive({ name: '' })
    const { isDirty } = useFormDirty(form, open)
    // 消费方后注册回填 watch (常见写法: useResetOnOpen / watch open)
    watch(open, (v) => {
      if (v) Object.assign(form, { name: '回填值' })
    })

    open.value = true
    await nextTick()
    expect(form.name).toBe('回填值')
    expect(isDirty()).toBe(false)
  })

  it('refill 异步回填: 用户未动过则重拍基线 (不脏); 用户已动过则不重置基线 (仍脏)', async () => {
    const open = ref(false)
    const form = reactive({ name: '初始', tags: [] as string[] })
    const { isDirty, refill } = useFormDirty(form, open)

    // 场景 A: 未动过, 异步回填后基线 = 回填值
    open.value = true
    await nextTick()
    refill(() => { form.name = '服务端值'; form.tags = ['a'] })
    expect(isDirty()).toBe(false)
    form.tags = ['a', 'b']
    expect(isDirty()).toBe(true)

    // 场景 B: 已动过, 异步回填到达不重置基线 (相对旧基线仍脏)
    open.value = false
    await nextTick()
    open.value = true
    await nextTick()
    form.name = '用户先改'
    expect(isDirty()).toBe(true)
    refill(() => { form.name = '新服务端值' })
    expect(isDirty()).toBe(true)
  })

  it('对象键序不同但语义相同不误判; 自定义 snapshot 生效', async () => {
    const open = ref(true)
    const form = reactive<{ a: number; nested: Record<string, unknown> }>({ a: 1, nested: { x: 1, y: 2 } })
    const { isDirty } = useFormDirty(form, open)
    await nextTick()
    expect(isDirty()).toBe(false)

    form.nested = { y: 2, x: 1 }
    expect(isDirty()).toBe(false)

    // 自定义快照只盯 name 字段: 其它字段变化不算脏
    const open2 = ref(true)
    const form2 = reactive({ name: 'n1', note: '' })
    const handle = useFormDirty(form2, open2, { snapshot: (f) => f.name })
    await nextTick()
    form2.note = '只改备注'
    expect(handle.isDirty()).toBe(false)
    form2.name = 'n2'
    expect(handle.isDirty()).toBe(true)
  })

  it('capture 手动重拍基线 (即时落库/自动保存后用)', async () => {
    const open = ref(true)
    const form = reactive({ name: 'a' })
    const { isDirty, capture } = useFormDirty(form, open)
    await nextTick()
    form.name = 'b'
    expect(isDirty()).toBe(true)
    capture()
    expect(isDirty()).toBe(false)
  })

  it('getter 形态: 散落 ref 字段可聚合成表单模型比较', async () => {
    const open = ref(false)
    const name = ref('甲')
    const reason = ref('')
    const { isDirty } = useFormDirty(() => ({ name: name.value, reason: reason.value }), open)
    open.value = true
    await nextTick()
    expect(isDirty()).toBe(false)
    reason.value = '说明'
    expect(isDirty()).toBe(true)
    reason.value = ''
    expect(isDirty()).toBe(false)
  })
})