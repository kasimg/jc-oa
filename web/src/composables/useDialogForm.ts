import { readonly, shallowRef, type Ref } from 'vue'

/**
 * 弹窗表单公共样板 (OPT-20, 质量对比 §2.3「ar 7 近同弹窗」条):
 * 把「防重 → 校验拦下 → try 提交 / 成功回调 → catch 错误回显 → finally 复位忙态」骨架收成一处。
 * 开关载体(布尔或行 ref)与表单字段留在视图 —— v-if 直接绑载体, 本函数只管提交生命周期。
 * validate 返回文案 = 拦下且表单留在原地可改; act 抛错 = 失败, 同样留原地可重试;
 * 成功才走 after(关载体 + bump + toast), 失败路径不执行。
 * 返回的 err/saving 为 readonly —— 写口收成显式动作: reset() 与 fail(msg)。视图解构后成为
 * setup 顶层 → 模板自动解包, 原视图变量名可以原样保留。
 */
export function useDialogForm<T>(opts: {
  /** 校验: 返回错误文案则拦下提交并回显; 缺省不校验 */
  validate?: () => string
  /** 提交动作本身 (抓 id 防换指等准备也写在这); 返回值透传给 after */
  act: () => Promise<T>
  /** 成功后回调; 失败路径不执行 */
  after?: (result: T) => void
}): {
  err: Readonly<Ref<string>>
  saving: Readonly<Ref<boolean>>
  reset: () => void
  fail: (msg: string) => void
  run: () => Promise<void>
} {
  const err = shallowRef('')
  const saving = shallowRef(false)
  /** 重开弹窗/重选文件清上一单报错的显式动作 */
  function reset(): void {
    err.value = ''
  }
  /** 失败文案上屏的显式动作 */
  function fail(msg: string): void {
    err.value = msg
  }
  async function run(): Promise<void> {
    if (saving.value) return
    err.value = ''
    const msg = opts.validate?.() ?? ''
    if (msg) {
      err.value = msg
      return
    }
    saving.value = true
    try {
      const r = await opts.act()
      opts.after?.(r)
    } catch (e) {
      err.value = e instanceof Error ? e.message : String(e)
    } finally {
      saving.value = false
    }
  }
  return { err: readonly(err), saving: readonly(saving), reset, fail, run }
}
