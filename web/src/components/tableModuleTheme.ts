import { computed, inject, type ComputedRef, type InjectionKey } from 'vue'
import * as VueRouter from 'vue-router'
import type { RouteLocationNormalizedLoaded } from 'vue-router'
import { resolveModalModuleKey } from '@/composables/useModalForm'
import type { ModuleColorKey } from '@/layouts/railLayout'

/**
 * 安全获取当前路由：
 * - 真路由 / 无路由单测：优先 inject(routeLocationKey, null)，无路由时不产生 Vue 警告
 * - 部分 vi.mock('vue-router', () => ({ useRoute: ... })) 缺 routeLocationKey：回退 useRoute()
 */
export function useOptionalRoute(): Partial<RouteLocationNormalizedLoaded> | null {
  try {
    if (Object.prototype.hasOwnProperty.call(VueRouter, 'routeLocationKey')) {
      const key = (VueRouter as unknown as { routeLocationKey?: InjectionKey<RouteLocationNormalizedLoaded> }).routeLocationKey
      if (key) return inject(key, null)
    }
  } catch {
    // 缺 routeLocationKey 时走 useRoute 回退
  }
  try {
    if (Object.prototype.hasOwnProperty.call(VueRouter, 'useRoute') && typeof VueRouter.useRoute === 'function') {
      return VueRouter.useRoute() ?? null
    }
  } catch {
    return null
  }
  return null
}

export type TableModuleColorProp = ModuleColorKey | 'none'

const PORTAL_PATH_PREFIXES = ['/portal', '/onboard']
const PORTAL_NAME_PREFIXES = ['portal', 'onboard']

/**
 * 解析表格/列表壳/分页条当前应使用的模块色键：
 * - 显式传 'none'：保持中性（不注入模块色）
 * - 显式传 6 大模块键：直接覆盖
 * - 供应商门户/匿名入职页：保持独立，返回 null
 * - 其他主站路由：复用 resolveModalModuleKey 的路由到 6 大一级菜单映射
 */
export function resolveTableModuleKey(
  explicitModule?: TableModuleColorProp,
  routeName?: string,
  routePath?: string,
): ModuleColorKey | null {
  if (explicitModule === 'none') return null
  if (explicitModule) return explicitModule
  const path = (routePath ?? '').trim().toLowerCase()
  const name = (routeName ?? '').trim().toLowerCase()
  if (
    PORTAL_PATH_PREFIXES.some((p) => path === p || path.startsWith(`${p}/`))
    || PORTAL_NAME_PREFIXES.some((p) => name === p || name.startsWith(`${p}-`))
  ) {
    return null
  }
  return resolveModalModuleKey(undefined, routeName, routePath)
}

/** 供 ListPane / OaTable / TablePager 复用的响应式模块色计算 (无路由环境下静默降级不抛 warn) */
export function useTableModuleTheme(explicit: () => TableModuleColorProp | undefined): {
  moduleKey: ComputedRef<ModuleColorKey | null>
  themeAttrs: ComputedRef<{ 'data-module-color'?: ModuleColorKey; style?: Record<string, string> }>
} {
  const route = useOptionalRoute()
  const moduleKey = computed<ModuleColorKey | null>(() => {
    const rName = route?.name ? String(route.name) : undefined
    const rPath = route?.path ? String(route.path) : undefined
    return resolveTableModuleKey(explicit(), rName, rPath)
  })
  const themeAttrs = computed(() => {
    const key = moduleKey.value
    if (!key) return {}
    return {
      'data-module-color': key,
      style: { '--tbl-mod': `var(--color-mod-${key})` },
    }
  })
  return { moduleKey, themeAttrs }
}
