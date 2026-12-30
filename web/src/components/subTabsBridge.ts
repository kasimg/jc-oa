// 第二条 48px 竖栏页内目的地桥接：经 provide/inject 将单路由多页签页面的功能目的地注入第二条竖栏。
// KeepAlive 下按组件生命周期自动激活与撤除；无注入项时 MainLayout 回落至路由级 resolveSubTabs。
// 零 data/ 依赖，保持 MainLayout 静态模块图干净。
import { computed, provide, type ComputedRef, type InjectionKey, type MaybeRefOrGetter } from 'vue'
import type { RailSubTab } from '@/layouts/railLayout'
import { bindBridgeEntry, createBridgeContext, type BridgeContext } from '@/components/layoutBridge'

export interface SubTabsContext {
  items: ComputedRef<RailSubTab[]>
  setEntry: (token: symbol, order: number, items: RailSubTab[]) => void
  removeEntry: (token: symbol) => void
  nextOrder: () => number
}

const SUB_TABS_KEY: InjectionKey<BridgeContext<RailSubTab[]>> = Symbol('sub-tabs')

/** MainLayout 调用：创建页内目的地上下文并 provide 给子树页面 */
export function provideSubTabs(): SubTabsContext {
  const base = createBridgeContext<RailSubTab[]>()
  const items = computed<RailSubTab[]>(() => base.value.value ?? [])
  provide(SUB_TABS_KEY, base)
  return {
    items,
    setEntry: base.setEntry,
    removeEntry: base.removeEntry,
    nextOrder: base.nextOrder,
  }
}

/** 业务页面调用：注册当前页面的功能目的地到第二条 48px 竖栏（返回是否已接入 MainLayout 上下文） */
export function useSubTabs(source: MaybeRefOrGetter<RailSubTab[]>): boolean {
  return bindBridgeEntry(SUB_TABS_KEY, source, 'sub-tabs-entry')
}
