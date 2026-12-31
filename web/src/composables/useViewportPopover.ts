// 视口级浮层定位 composable (ADR 0028): 供 OaSelect / MultiSelect 及工单 02 自绘日期/时间/区间弹层复用。
// 脱离弹窗/卡片 overflow-hidden 与滚动容器，使用 Teleport to="body" + fixed 视口锚定定位；
// 底部可用视口空间不足且上方更充裕时自动向上翻转（up=true，bottom 锚定紧贴触发框上缘）；
// 外部祖先滚区滚动（capture 监听）或窗口尺寸变化时实时重算定位，弹层内部滚动不误触发。
import { onBeforeUnmount, shallowRef, watch } from 'vue'
import type { CSSProperties, Ref } from 'vue'

export interface ViewportRect {
  top: number
  bottom: number
  left: number
  right: number
  width: number
  height: number
}

export interface ViewportPopoverOptions {
  /** 期望弹层尺寸（不传 width 时取触发框宽度） */
  gap?: number
  edge?: number
  minWidth?: number
  matchWidth?: boolean
  maxHeight?: number
  zIndex?: number
}

export interface ViewportPopoverResult {
  up: boolean
  top?: number
  bottom?: number
  left: number
  width: number
  maxHeight?: number
  style: CSSProperties
}

export interface UseViewportPopoverOptions extends ViewportPopoverOptions {
  /** 浮层 DOM getter：用于忽略弹层内部滚动、读取实际宽度及点击判定 */
  popoverEl?: () => HTMLElement | null
  /** 展开时用于判断是否需要翻转的预估高度（默认 248 = .oa-pop 240 + 8） */
  estimatedHeight?: () => number
  /** 外部滚动或缩放时行为：reposition（默认实时跟随）| close（平滑收起） */
  onScrollBehavior?: 'reposition' | 'close'
  /** 当 onScrollBehavior='close' 或需要外部收起时调用 */
  onRequestClose?: () => void
}

/** ADR 0029：Teleport 到 body 的浮层默认基准层级，对应 --z-modal-popover (60) */
export const DEFAULT_MODAL_POPOVER_Z_INDEX = 60

/** 纯函数：根据触发框矩形、弹层尺寸与视口尺寸计算 fixed 定位与是否上翻 */
export function computeViewportPopoverPosition(
  anchorRect: ViewportRect,
  popSize: { width?: number; height: number },
  viewport: { width: number; height: number },
  options: ViewportPopoverOptions = {},
): ViewportPopoverResult {
  const gap = options.gap ?? 4
  const edge = options.edge ?? 8
  const zIndex = options.zIndex ?? DEFAULT_MODAL_POPOVER_Z_INDEX

  const spaceBelow = viewport.height - anchorRect.bottom - gap - edge
  const spaceAbove = anchorRect.top - gap - edge
  const up = spaceBelow < popSize.height && spaceAbove > spaceBelow

  const rawWidth = options.matchWidth
    ? anchorRect.width
    : Math.max(options.minWidth ?? 0, popSize.width ?? anchorRect.width)
  const maxWidth = Math.max(0, viewport.width - edge * 2)
  const width = Math.min(rawWidth, maxWidth > 0 ? maxWidth : rawWidth)
  const left = Math.min(
    Math.max(edge, anchorRect.left),
    Math.max(edge, viewport.width - width - edge),
  )

  const avail = Math.max(0, up ? spaceAbove : spaceBelow)
  const maxHeight = options.maxHeight !== undefined
    ? Math.max(80, Math.min(options.maxHeight, avail))
    : undefined

  const style: CSSProperties = {
    position: 'fixed',
    left: `${Math.round(left)}px`,
    right: 'auto',
    zIndex,
  }
  if (width > 0) style.width = `${Math.round(width)}px`
  if (maxHeight !== undefined) style.maxHeight = `${Math.round(maxHeight)}px`

  if (up) {
    const bottom = Math.max(edge, viewport.height - anchorRect.top + gap)
    style.top = 'auto'
    style.bottom = `${Math.round(bottom)}px`
    return { up, bottom, left, width, maxHeight, style }
  }

  const top = Math.max(edge, anchorRect.bottom + gap)
  style.top = `${Math.round(top)}px`
  style.bottom = 'auto'
  return { up, top, left, width, maxHeight, style }
}

/** 扫描触发框祖先中最高数值 z-index，确保 Teleport 弹层始终高于所在居中弹窗（含二级嵌套弹窗） */
function resolveZIndex(anchor: HTMLElement, base: number): number {
  let maxZ = base
  if (typeof getComputedStyle === 'undefined') return maxZ
  for (let el: HTMLElement | null = anchor; el; el = el.parentElement) {
    const raw = getComputedStyle(el).zIndex
    if (!raw || raw === 'auto') continue
    const n = Number.parseInt(raw, 10)
    if (Number.isFinite(n) && n >= maxZ) maxZ = n + 10
  }
  return maxZ
}

/**
 * 视口浮层定位 composable：
 * - 展开时立刻测算位置与翻转方向；
 * - 仅在展开态通过 capture 监听 window scroll / resize 实时跟随（忽略弹层自身滚动）；
 * - 收起或卸载时自动清理监听。
 */
export function useViewportPopover(
  anchorEl: () => HTMLElement | null,
  open: Readonly<Ref<boolean>>,
  options: UseViewportPopoverOptions = {},
): {
  up: Readonly<Ref<boolean>>
  style: Readonly<Ref<CSSProperties>>
  update: () => void
  containsTarget: (target: EventTarget | null) => boolean
} {
  const up = shallowRef(false)
  const style = shallowRef<CSSProperties>({
    position: 'fixed',
    zIndex: options.zIndex ?? DEFAULT_MODAL_POPOVER_Z_INDEX,
  })
  const estimatedHeight = options.estimatedHeight ?? (() => 248)
  let bound = false

  function update(): void {
    const anchor = anchorEl()
    if (!anchor) return
    const anchorRect = anchor.getBoundingClientRect()
    const pop = options.popoverEl?.()
    const vw = window.innerWidth || 1280
    const vh = window.innerHeight || 800
    const zIndex = resolveZIndex(anchor, options.zIndex ?? DEFAULT_MODAL_POPOVER_Z_INDEX)

    const res = computeViewportPopoverPosition(
      anchorRect,
      {
        width: pop?.offsetWidth || anchorRect.width,
        height: estimatedHeight(),
      },
      { width: vw, height: vh },
      { ...options, zIndex },
    )
    up.value = res.up
    style.value = res.style
  }

  function onScroll(e: Event): void {
    if (!open.value) return
    const pop = options.popoverEl?.()
    const target = e.target as Node | null
    // 忽略弹层内部滚动（用户正在滚动选项列表）
    if (pop && target && (target === pop || pop.contains(target))) return
    if (options.onScrollBehavior === 'close') {
      options.onRequestClose?.()
      return
    }
    update()
  }

  function onResize(): void {
    if (!open.value) return
    if (options.onScrollBehavior === 'close') {
      options.onRequestClose?.()
      return
    }
    update()
  }

  function bind(): void {
    if (bound || typeof window === 'undefined') return
    window.addEventListener('scroll', onScroll, true)
    window.addEventListener('resize', onResize)
    bound = true
  }

  function unbind(): void {
    if (!bound || typeof window === 'undefined') return
    window.removeEventListener('scroll', onScroll, true)
    window.removeEventListener('resize', onResize)
    bound = false
  }

  function containsTarget(target: EventTarget | null): boolean {
    const node = target as Node | null
    if (!node) return false
    const pop = options.popoverEl?.()
    return Boolean(pop && (pop === node || pop.contains(node)))
  }

  watch(open, (v) => {
    if (v) {
      update()
      bind()
    } else {
      unbind()
    }
  }, { immediate: true })

  onBeforeUnmount(unbind)

  return { up, style, update, containsTarget }
}
