// 本地列表筛选的组合式抽象 — 收敛各页「关键词多列匹配 + 下拉等值 + filtered 计算 + 清空」重复逻辑
// (杂项修复刀 2026-11-13; 与 usePager/useSort 同居, 纯配置驱动零域知识 A13:
//   下拉选项由调用方从 data/filters/<模块>.ts 引, 本层不认域)
// 用法: const f = useListFilters(rows, { keywordKeys: ['name'], selects: [{ key: 'enabled', options }] })
// filtered 直喂 OaTable 前端切片 (行数缩水 OaTable 自夹末页) 或 usePager(() => f.filtered.value);
// 关键词/下拉变化即时生效 (本地全量过滤, 无服务端往返)
import { computed, reactive, shallowRef } from 'vue'
import type { ComputedRef, Ref } from 'vue'

/** OaSelect 选项契约 ({v,t}); data/filters/ 静态定义即「模拟数据源」 */
export interface FilterOption {
  v: string
  t: string
}

/** 下拉等值筛选项: key = 筛选作用的行字段 (行值 String() 后与 v 严格相等; 未选 '' = 不筛) */
interface FilterSelectDef<K extends string> {
  key: K
  options: readonly FilterOption[]
}

interface UseListFiltersOpts<K extends string> {
  /** 关键词 includes 匹配的行字段 (任一命中即保留) */
  keywordKeys?: readonly K[]
  /** 下拉等值筛选项 */
  selects?: readonly FilterSelectDef<K>[]
  /** 关键词匹配是否忽略大小写 (默认 false 保持大小写敏感) */
  ignoreCase?: boolean
}

export function useListFilters<T extends object, K extends Extract<keyof T, string>>(
  rows: () => readonly T[],
  opts: UseListFiltersOpts<K>,
): {
  keyword: Ref<string>
  /** 各下拉当前值 ('' = 未筛); 模板 v-model 直绑 selects.<key> */
  selects: Record<K, string>
  filtered: ComputedRef<T[]>
  /** 清空关键词与全部下拉 (筛选条「清空筛选」钮) */
  reset: () => void
  /** 任一筛选生效中 (清空钮 disabled 判据) */
  hasActive: ComputedRef<boolean>
} {
  const keyword = shallowRef('')
  const selects = reactive(Object.fromEntries((opts.selects ?? []).map((s) => [s.key, '']))) as Record<K, string>

  const filtered = computed(() => {
    const rawKw = keyword.value.trim()
    const kw = opts.ignoreCase ? rawKw.toLowerCase() : rawKw
    const selDefs = opts.selects ?? []
    const activeSel = selDefs.filter((s) => selects[s.key] !== '')
    return rows().filter((r) => {
      if (kw) {
        const hit = (opts.keywordKeys ?? []).some((k) => {
          const text = String(r[k] ?? '')
          return (opts.ignoreCase ? text.toLowerCase() : text).includes(kw)
        })
        if (!hit) return false
      }
      return activeSel.every((s) => String(r[s.key]) === selects[s.key])
    })
  })

  function reset(): void {
    keyword.value = ''
    for (const s of opts.selects ?? []) selects[s.key] = ''
  }

  const hasActive = computed(() => keyword.value !== '' || (opts.selects ?? []).some((s) => selects[s.key] !== ''))

  return { keyword, selects, filtered, reset, hasActive }
}
