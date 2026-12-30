// 本地列表排序的组合式抽象 — 收敛各页「排序键 + 方向 + 表头点击翻转 + sorted 计算」重复逻辑
// 语义保真: 同列点击 asc↔desc 翻转; 新列重置为 newKeyDir (默认 asc, 日报页签为 desc 先行)
// 未选列时 sorted 原样返回, 各页自己的默认排序在调用处兜底 (如 projects 创建时间倒序)
// 不覆盖的模型 (语义不同, 各页保留本地实现): ar/reim 的三态循环 (asc→desc→无) 与 system 的无键三态
import { shallowRef, type Ref, type ShallowRef } from 'vue'

type SortDir = 'asc' | 'desc'

interface UseSortOpts {
  /** 初始方向 (默认 'asc'; flowform 我的申请为 'desc') */
  initialDir?: SortDir
  /** 点新列时的方向 (默认 'asc'; ProjDailyTab 日报为 'desc') */
  newKeyDir?: SortDir
  /** 字符串比较 locale (默认 'zh'; flowform 用 'zh-CN') */
  locale?: string
}

export function useSort<K extends string>(initialKey: K | '', opts: UseSortOpts = {}): {
  key: Ref<K | ''>
  dir: Ref<SortDir>
  toggle: (k: K) => void
  mark: (k: K) => string
  sorted: <T>(rows: T[], getVal: (row: T, key: K) => string | number) => T[]
} {
  // 显式变量标注定型: shallowRef 的返回是条件类型, T 含泛型联合 (K | '') 时延迟解析,
  // return 处对不上 Ref<K | ''> —— 标注后 T 实化, 55 行直接 return 无需断言
  const key: ShallowRef<K | ''> = shallowRef<K | ''>(initialKey)
  const dir = shallowRef<SortDir>(opts.initialDir ?? 'asc')

  /** 表头点击: 同列翻转方向; 新列换键并重置方向 */
  function toggle(k: K): void {
    if (key.value === k) dir.value = dir.value === 'asc' ? 'desc' : 'asc'
    else {
      key.value = k
      dir.value = opts.newKeyDir ?? 'asc'
    }
  }

  /** 表头箭头: 当前列 ↑/↓, 其余 ↕ */
  function mark(k: K): string {
    return key.value === k ? (dir.value === 'asc' ? '↑' : '↓') : '↕'
  }

  /** 排序: 数字相减 / 字符串 localeCompare; 未选列时原样返回(是否拷贝交由调用方语义) */
  function sorted<T>(rows: T[], getVal: (row: T, key: K) => string | number): T[] {
    const k = key.value
    if (!k) return rows
    const d = dir.value === 'asc' ? 1 : -1
    return [...rows].sort((a, b) => {
      const va = getVal(a, k)
      const vb = getVal(b, k)
      return (typeof va === 'number' ? va - (vb as number) : String(va).localeCompare(String(vb), opts.locale ?? 'zh')) * d
    })
  }

  return {
    key,
    dir,
    toggle,
    mark,
    sorted,
  }
}
