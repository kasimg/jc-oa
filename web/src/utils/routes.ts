// 路由存在性兜底 (借鉴 SRC/web/src/pages/Messages.vue:26-32 的 hasRoute):
// 本仓有 '/:pathMatch(.*)*' 通配 redirect, router.resolve 对任何路径都「有匹配」,
// 光看 matched 会把死链送进 redirect —— 认出通配与 placeholder 闸, 「去处理」才是按钮不是死链。
import { router } from '@/router'

/** 该 link (裸路径, 可带 query) 在本仓有实页吗 —— 占位页、通配兜底与未注册路径都算不存在 */
export function hasRoute(link: string): boolean {
  if (!link) return false
  const path = link.startsWith('/') ? link : `/${link}`
  const matched = router.resolve(path).matched
  if (!matched.length) return false
  return !matched.some((r) => r.meta.placeholder === true || String(r.path).includes(':pathMatch'))
}

