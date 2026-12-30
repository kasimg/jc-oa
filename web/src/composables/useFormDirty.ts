import { nextTick, shallowRef, toValue, watch, type MaybeRefOrGetter } from 'vue'

/**
 * 表单抽屉脏判定 (2026-12-22 抽屉遮罩判脏刀):
 * 打开时拍一份表单模型深快照, 点遮罩/× 时按需再序列化一次比较 —— 不跑常驻 deep watch,
 * 输入过程零额外开销 (序列化只发生在打开/关闭点击/异步回填三个瞬间)。
 *
 * 接线 (配方 coding-write-modal):
 *   const form = reactive(...)
 *   const { isDirty, refill } = useFormDirty(form, () => props.open) // 或传 open ref
 *   <Drawer :open="open" :dirty="isDirty" :busy="busy" ...>
 *
 * 异步回填详情: 用 refill(() => Object.assign(form, row)) 包住回填 —— 用户未动过 (pristine)
 * 时回填完成后重拍基线 (不误报脏); 用户已动过则保留旧基线 (仍视为有改动)。
 * 即时落库/自动保存类动作后可手动 capture() 重拍基线。
 *
 * 口径: 只比较传入的表单模型 (含嵌套数组/对象); 页签/搜索/展开/行选等 UI 态不在模型内不算脏;
 * 改回原值 = 无改动。默认快照做键序归一化, 同一语义不同键序也视为相等。
 */
interface FormDirtyOptions<T> {
  /** 自定义快照 (File/Blob 等不可 JSON 化值/只关心部分字段时用); 缺省稳定序列化整个表单模型 */
  snapshot?: (form: T) => string
}

interface FormDirtyHandle {
  /** 点遮罩/× 时调用: 当前表单与打开时基线不同即 true (不建立响应式依赖) */
  isDirty: () => boolean
  /** 手动重拍基线 (异步回填完成/即时落库后) */
  capture: () => void
  /** 异步回填包装: 回填前未脏才在回填后重拍基线, 已脏不重置 */
  refill: (apply: () => void) => void
}

/** 稳定序列化: 对象键排序 + Date/数组递归, undefined 与缺失键可区分 */
function stableSnapshot(value: unknown): string {
  if (value === null || typeof value !== 'object') {
    // undefined/function/symbol 经 JSON.stringify 为 undefined, String() 兜成 "undefined" 可区分
    return String(JSON.stringify(value))
  }
  if (value instanceof Date) return JSON.stringify(value)
  if (Array.isArray(value)) return `[${value.map(stableSnapshot).join(',')}]`
  const keys = Object.keys(value).sort()
  return `{${keys.map((k) => `${JSON.stringify(k)}:${stableSnapshot((value as Record<string, unknown>)[k])}`).join(',')}}`
}

/**
 * @param source 表单模型 reactive 对象, 或返回当前表单模型快照的 getter
 *   (散落 ref 字段的抽屉写 `() => ({ name: name.value, remark: remark.value })`)
 */
export function useFormDirty<T>(
  source: T | (() => T),
  open: MaybeRefOrGetter<boolean | undefined>,
  opts: FormDirtyOptions<T> = {},
): FormDirtyHandle {
  const read = typeof source === 'function' ? source as () => T : () => source
  const serialize = opts.snapshot ?? ((value: T) => stableSnapshot(value))
  const baseline = shallowRef<string | null>(null)
  const isOpen = (): boolean => Boolean(toValue(open))

  function capture(): void {
    baseline.value = serialize(read())
  }

  function isDirty(): boolean {
    return baseline.value !== null && serialize(read()) !== baseline.value
  }

  function refill(apply: () => void): void {
    const pristine = baseline.value === null || !isDirty()
    apply()
    if (pristine) capture()
  }

  // 打开后拍基线: flush post 等消费方 watch(open)/useResetOnOpen (默认 pre) 同步回填写完再快照;
  // 首次 immediate (oldValue undefined) 再等一拍 nextTick, 防 setup 后注册的回填 watch 晚于本函数
  watch(isOpen, (v, oldValue) => {
    if (!v) {
      baseline.value = null
      return
    }
    if (oldValue === undefined) {
      void nextTick(() => {
        if (isOpen()) capture()
      })
      return
    }
    capture()
  }, { immediate: true, flush: 'post' })

  return { isDirty, capture, refill }
}