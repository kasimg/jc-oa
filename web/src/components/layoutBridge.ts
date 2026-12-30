// 主框架 provide/inject 桥接共享底座：
// 统一 KeepAlive 下多路由实例按激活顺序（order）抢占、失活/卸载自动撤除的生命周期语义。
// 零 src/data/* 依赖，供 filterRailBridge / subTabsBridge / topbarActionsBridge / detailRailBridge 复用。
import {
  computed,
  inject,
  onActivated,
  onBeforeUnmount,
  onDeactivated,
  shallowRef,
  toValue,
  watch,
  type ComputedRef,
  type InjectionKey,
  type MaybeRefOrGetter,
} from 'vue'

interface BridgeRegistration<T> {
  order: number
  value: T | null
}

export interface BridgeContext<T> {
  value: ComputedRef<T | null>
  setEntry: (token: symbol, order: number, value: T | null) => void
  removeEntry: (token: symbol) => void
  nextOrder: () => number
}

/** 创建 KeepAlive 安全的桥接上下文（后激活条目优先） */
export function createBridgeContext<T>(): BridgeContext<T> {
  const entries = shallowRef<Map<symbol, BridgeRegistration<T>>>(new Map())
  let seq = 0

  const setEntry = (token: symbol, order: number, value: T | null): void => {
    const next = new Map(entries.value)
    next.set(token, { order, value })
    entries.value = next
  }

  const removeEntry = (token: symbol): void => {
    if (!entries.value.has(token)) return
    const next = new Map(entries.value)
    next.delete(token)
    entries.value = next
  }

  const value = computed<T | null>(() => {
    let best: BridgeRegistration<T> | null = null
    for (const reg of entries.value.values()) {
      if (!best || reg.order > best.order) best = reg
    }
    return best?.value ?? null
  })

  return {
    value,
    setEntry,
    removeEntry,
    nextOrder: () => ++seq,
  }
}

/** 绑定当前组件条目到桥接上下文；无 MainLayout 上下文时静默降级并返回 false */
export function bindBridgeEntry<T>(
  key: InjectionKey<BridgeContext<T>>,
  source: MaybeRefOrGetter<T | null>,
  label = 'layout-bridge-entry',
): boolean {
  const ctx = inject(key, null)
  if (!ctx) return false

  const token = Symbol(label)
  let order = ctx.nextOrder()
  const active = shallowRef(true)

  const sync = (): void => {
    const val = active.value ? toValue(source) : null
    if (val !== null) ctx.setEntry(token, order, val)
    else ctx.removeEntry(token)
  }

  watch([active, () => toValue(source)], sync, { immediate: true })

  onActivated(() => {
    order = ctx.nextOrder()
    active.value = true
    sync()
  })

  onDeactivated(() => {
    active.value = false
    ctx.removeEntry(token)
  })

  onBeforeUnmount(() => {
    active.value = false
    ctx.removeEntry(token)
  })

  return true
}
