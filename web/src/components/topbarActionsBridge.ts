// 顶栏页面/栏目动作桥接: 经 provide/inject 将当前活跃路由页面的常用操作注入单行顶栏。
// KeepAlive 下按组件生命周期自动激活与撤除: onDeactivated / onBeforeUnmount 时移除自身条目，
// onActivated 时恢复自身条目，确保切页/切栏目/返回时只展示当前页当前有权使用的操作。
import { computed, provide, type Component, type ComputedRef, type InjectionKey, type MaybeRefOrGetter } from 'vue'
import { bindBridgeEntry, createBridgeContext, type BridgeContext } from '@/components/layoutBridge'

export interface TopbarActionItem {
  id: string
  label: string
  icon?: Component
  primary?: boolean
  /** 常驻直显标记（始终展示在「更多」之外，如项目详情三个高频入口） */
  pinned?: boolean
  disabled?: boolean
  loading?: boolean
  /** 低频操作标记: 优先收进「更多」下拉菜单 */
  secondary?: boolean
  onClick: () => void
}

export interface TopbarActionsContext {
  actions: ComputedRef<TopbarActionItem[]>
  setEntry: (token: symbol, order: number, items: TopbarActionItem[]) => void
  removeEntry: (token: symbol) => void
  nextOrder: () => number
}

const TOPBAR_ACTIONS_KEY: InjectionKey<BridgeContext<TopbarActionItem[]>> = Symbol('topbar-actions')

/** MainLayout 调用: 创建顶栏动作上下文并 provide 给子树路由页面 */
export function provideTopbarActions(): TopbarActionsContext {
  const base = createBridgeContext<TopbarActionItem[]>()
  const actions = computed<TopbarActionItem[]>(() => base.value.value ?? [])
  provide(TOPBAR_ACTIONS_KEY, base)
  return {
    actions,
    setEntry: base.setEntry,
    removeEntry: base.removeEntry,
    nextOrder: base.nextOrder,
  }
}

/** 业务页面调用: 注册当前页面/栏目动作到单行顶栏 (无 MainLayout 上下文时静默降级并返回 false) */
export function useTopbarActions(source: MaybeRefOrGetter<TopbarActionItem[]>): boolean {
  return bindBridgeEntry(TOPBAR_ACTIONS_KEY, source, 'topbar-action-entry')
}
