// 通用独立详情页第二竖栏 & 单行详情顶栏元信息桥接：
// - provideDetailRail / useDetailRail：KeepAlive 安全地向 DualRailNav 注入动态栏目（无 path 的按钮项）。
// - provideDetailHeader / useDetailHeader：KeepAlive 安全地向单行顶栏注入实体标题、独立返回路径与状态徽标。
// 零 src/data/* 依赖，供后续 09/10/15/20 等独立详情页统一复用。
import { provide, type ComputedRef, type InjectionKey, type MaybeRefOrGetter } from 'vue'
import type { RailSubTab } from '@/layouts/railLayout'
import { bindBridgeEntry, createBridgeContext, type BridgeContext } from '@/components/layoutBridge'

export type { BridgeContext }

export interface DetailRailConfig {
  items: RailSubTab[]
  activeKey: string
  onSelect: (key: string) => void
}

export interface DetailHeaderBadge {
  label: string
  tone: string
}

export interface DetailHeaderMeta {
  title: string
  backTo?: string
  badges?: DetailHeaderBadge[]
}

const DETAIL_RAIL_KEY: InjectionKey<BridgeContext<DetailRailConfig>> = Symbol('detail-rail')
const DETAIL_HEADER_KEY: InjectionKey<BridgeContext<DetailHeaderMeta>> = Symbol('detail-header')

export function provideDetailRail(): { config: ComputedRef<DetailRailConfig | null> } {
  const ctx = createBridgeContext<DetailRailConfig>()
  provide(DETAIL_RAIL_KEY, ctx)
  return { config: ctx.value }
}

export function useDetailRail(source: MaybeRefOrGetter<DetailRailConfig | null>): boolean {
  return bindBridgeEntry(DETAIL_RAIL_KEY, source, 'detail-rail-entry')
}

export function provideDetailHeader(): { meta: ComputedRef<DetailHeaderMeta | null> } {
  const ctx = createBridgeContext<DetailHeaderMeta>()
  provide(DETAIL_HEADER_KEY, ctx)
  return { meta: ctx.value }
}

export function useDetailHeader(source: MaybeRefOrGetter<DetailHeaderMeta | null>): boolean {
  return bindBridgeEntry(DETAIL_HEADER_KEY, source, 'detail-header-entry')
}
