import { watch, type Ref } from 'vue'

/**
 * 打开即重置 (2026-11-13 薪酬修毛病刀; 不做草稿保留 —— 关窗不存、二次打开从初始值起):
 * 抽屉/弹窗的 open 由父层按钮置 true, 本函数在 false→true 那一刻跑 factory 把表单抹回初值;
 * 关闭时不做事 (父层可能正读最后一屏回执)。返回手动 reset —— 父组件换行/换档 (editId 变更)
 * 需要立刻重填时自调。
 *
 * 用法:
 *   const open = defineModel<boolean>('open', { default: false })
 *   const form = reactive<FooInput>({ name: '', amount: 0 })
 *   useResetOnOpen(open, () => Object.assign(form, { name: '', amount: 0 }))
 * 编辑态初值来自 props (editRow/editId) 时, factory 里照自己的 props 取 —— 本函数不碰 props。
 */
export function useResetOnOpen(
  open: Ref<boolean | undefined>,
  factory: () => void,
): () => void {
  watch(open, (isOpen) => {
    if (isOpen) factory()
  })
  return factory
}
