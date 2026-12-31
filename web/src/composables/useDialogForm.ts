import { readonly, shallowRef, type Ref } from 'vue'

/**
 * 弹窗表单提交生命周期样板 (OPT-20, 质量对比 §2.3「ar 7 近同弹窗」条):
 * 把「防重 → 校验拦下 → try 提交 / 成功回调 → catch 错误回显 → finally 复位忙态」骨架收成一处。
 * 与 useModalForm.ts 的分工边界 (正交互补):
 * - useDialogForm 负责**提交状态机** (saving 防重 / validate 拦下 / err 回显 / onInvalid / onError / after),
 *   适用于所有表单弹窗 (短表单与多分组长表单皆可使用);
 * - useModalForm 负责 ADR 0025 居中弹窗的**视觉色盘与折叠分组首错定位** (provideModalPalette / focusFirstError),
 *   多分组长表单可在 onInvalid 回调里配合 focusFirstError() 展开首个含错分组并聚焦控件。
 *
 * 开关载体(布尔或行 ref)与表单字段留在视图 —— v-if 直接绑载体, 本函数只管提交生命周期。
 * validate 返回文案 = 拦下且表单留在原地可改 (不触发 onError); act 抛错 = 失败, 同样留原地可重试;
 * 成功才走 after(关载体 + bump + toast), 失败路径不执行。
 * 返回的 err/saving 为 readonly —— 写口收成显式动作: reset() 与 fail(msg)。视图解构后成为
 * setup 顶层 → 模板自动解包, 原视图变量名可以原样保留。
 */
export function useDialogForm<T>(opts: {
  /** 校验: 返回错误文案则拦下提交并回显; 缺省不校验 */
  validate?: () => string
  /** 校验失败时附加动作 (如聚焦首错输入框或调用 focusFirstError); 仅 validate 返回非空文案时触发 */
  onInvalid?: (msg: string) => void
  /** 提交动作本身 (抓 id 防换指等准备也写在这); 返回值透传给 after */
  act: () => Promise<T>
  /** 成功后回调; 失败路径不执行 */
  after?: (result: T) => void
  /** act 抛错时附加动作 (如 toast 提示); 校验拦截不触发 */
  onError?: (msg: string) => void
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
      opts.onInvalid?.(msg)
      return
    }
    saving.value = true
    try {
      const r = await opts.act()
      opts.after?.(r)
    } catch (e) {
      const text = e instanceof Error ? e.message : String(e)
      err.value = text
      opts.onError?.(text)
    } finally {
      saving.value = false
    }
  }
  return { err: readonly(err), saving: readonly(saving), reset, fail, run }
}
