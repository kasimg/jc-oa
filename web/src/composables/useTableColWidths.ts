// OaTable 列宽拖拽与 localStorage 持久化 composable (ADR 0029):
// - 按「当前路由路径 + tableKey（缺省回退列 key 签名）」隔离存贮，仅存手动拖过的列
// - 双击表头拖拽线还原单列默认宽度；resetAllColWidths 一键清空并同步移除存贮键
// - 全程 try/catch 兼容无痕模式或禁用 localStorage 环境
import { computed, onBeforeUnmount, ref, watch, type ComputedRef, type Ref } from 'vue'
import { useOptionalRoute } from '@/components/tableModuleTheme'
import type { OaCol } from '@/components/oaTableTypes'

const MIN_COL_WIDTH = 60
const COL_WIDTH_STORAGE_PREFIX = 'oa:col-widths:'

export function canResizeTableCol<T>(col: OaCol<T>): boolean {
  return col.type !== 'actions'
}

export function useTableColWidths<T>(opts: {
  cols: () => OaCol<T>[]
  tableKey: () => string | undefined
  thMap: Map<string, HTMLElement>
}): {
  colWidths: Ref<Record<string, number>>
  hasCustomColWidths: ComputedRef<boolean>
  colWidthStyle: (col: OaCol<T>) => Record<string, string> | undefined
  onResizeStart: (ev: MouseEvent, key: string) => void
  resetColWidth: (key: string) => void
  resetAllColWidths: () => void
  consumeSuppressHeaderClick: () => boolean
} {
  const routeRef = useOptionalRoute()
  const colWidths = ref<Record<string, number>>({})

  const storageKey = computed(() => {
    const path = routeRef?.path || (typeof window !== 'undefined' ? window.location.pathname : '') || '/'
    const tableId = opts.tableKey()?.trim() || opts.cols().map((c) => c.key).join(',')
    return `${COL_WIDTH_STORAGE_PREFIX}${path}:${tableId}`
  })

  const hasCustomColWidths = computed(() => Object.keys(colWidths.value).length > 0)

  function readSaved(key: string): Record<string, number> {
    try {
      if (typeof localStorage === 'undefined') return {}
      const raw = localStorage.getItem(key)
      if (!raw) return {}
      const parsed: unknown = JSON.parse(raw)
      if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return {}
      const validKeys = new Set(opts.cols().filter((c) => canResizeTableCol(c)).map((c) => c.key))
      const out: Record<string, number> = {}
      for (const [k, v] of Object.entries(parsed as Record<string, unknown>)) {
        if (validKeys.has(k) && typeof v === 'number' && Number.isFinite(v) && v >= MIN_COL_WIDTH) {
          out[k] = Math.round(v)
        }
      }
      return out
    } catch {
      return {}
    }
  }

  function writeSaved(key: string, widths: Record<string, number>): void {
    try {
      if (typeof localStorage === 'undefined') return
      if (Object.keys(widths).length === 0) localStorage.removeItem(key)
      else localStorage.setItem(key, JSON.stringify(widths))
    } catch {
      // 兼容无痕模式或禁存储环境
    }
  }

  watch(storageKey, (key) => {
    colWidths.value = readSaved(key)
  }, { immediate: true })

  let resizeState: { key: string; startX: number; startWidth: number } | null = null
  let resizeDidDrag = false
  let suppressHeaderClick = false

  function colWidthStyle(col: OaCol<T>): Record<string, string> | undefined {
    const w = colWidths.value[col.key]
    if (w === undefined) return undefined
    return { width: `${w}px`, minWidth: `${w}px`, maxWidth: `${w}px` }
  }

  function onResizeMove(ev: MouseEvent): void {
    if (!resizeState) return
    const nextWidth = Math.max(MIN_COL_WIDTH, Math.round(resizeState.startWidth + (ev.clientX - resizeState.startX)))
    colWidths.value = { ...colWidths.value, [resizeState.key]: nextWidth }
    resizeDidDrag = true
  }

  function stopResize(): void {
    document.removeEventListener('mousemove', onResizeMove)
    document.removeEventListener('mouseup', stopResize)
    if (resizeDidDrag) {
      suppressHeaderClick = true
      writeSaved(storageKey.value, colWidths.value)
    }
    resizeState = null
    resizeDidDrag = false
  }

  function onResizeStart(ev: MouseEvent, key: string): void {
    const th = opts.thMap.get(key)
    const startWidth = colWidths.value[key] ?? (th ? Math.round(th.getBoundingClientRect().width) || 120 : 120)
    resizeState = { key, startX: ev.clientX, startWidth }
    resizeDidDrag = false
    document.addEventListener('mousemove', onResizeMove)
    document.addEventListener('mouseup', stopResize)
  }

  function resetColWidth(key: string): void {
    if (!(key in colWidths.value)) return
    const next = { ...colWidths.value }
    delete next[key]
    colWidths.value = next
    writeSaved(storageKey.value, next)
  }

  function resetAllColWidths(): void {
    colWidths.value = {}
    writeSaved(storageKey.value, {})
  }

  function consumeSuppressHeaderClick(): boolean {
    if (!suppressHeaderClick) return false
    suppressHeaderClick = false
    return true
  }

  onBeforeUnmount(() => {
    document.removeEventListener('mousemove', onResizeMove)
    document.removeEventListener('mouseup', stopResize)
  })

  return {
    colWidths,
    hasCustomColWidths,
    colWidthStyle,
    onResizeStart,
    resetColWidth,
    resetAllColWidths,
    consumeSuppressHeaderClick,
  }
}
