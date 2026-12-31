// 预设 1 · 清透白卡居中弹窗共享色盘、模块色映射与折叠校验定位 composable (ADR 0025):
// - 复用 railLayout.ts 的 6 大侧栏模块语义色令牌，避免重复维护 hex；
// - 固定环状有序低饱和色盘: [主业务湖蓝, 行政青绿, 个人紫蓝, 财务琥珀, 人事紫, 系统灰蓝]；
// - 父弹窗按所属模块色起步，子分组按注册序号自动轮取 (也可显式传 paletteIndex / color)；
// - 校验失败时调用 focusFirstError() 自动展开首个含错已收起分组、滚动并聚焦首错控件；
// - 与 useDialogForm.ts 正交互补：本文件只管色盘与分组首错定位，提交防重/校验/报错生命周期归 useDialogForm。
import { inject, nextTick, provide, shallowRef, toValue, type InjectionKey, type MaybeRefOrGetter, type ShallowRef } from 'vue'
import { groupOf } from '@/menus'
import { MODULE_COLOR_VARS, resolveGroupColorKey, type ModuleColorKey } from '@/layouts/railLayout'

export type { ModuleColorKey }

/** 固定环状低饱和色盘顺序（ADR 0025 §2） */
export const MODAL_PALETTE_ORDER: readonly ModuleColorKey[] = [
  'business',
  'admin',
  'personal',
  'finance',
  'hr',
  'system',
] as const

export interface ModalPaletteToken {
  key: ModuleColorKey
  color: string
  soft: string
  /** 静止态左竖条低饱和淡色 */
  barSoft: string
  /** 焦点态卡片轻亮边框色 */
  border: string
}

export const MODAL_PALETTE_TOKENS: Record<ModuleColorKey, ModalPaletteToken> = {
  business: {
    key: 'business',
    color: MODULE_COLOR_VARS.business.color,
    soft: MODULE_COLOR_VARS.business.soft,
    barSoft: 'color-mix(in srgb, var(--color-mod-business) 30%, transparent)',
    border: 'color-mix(in srgb, var(--color-mod-business) 38%, transparent)',
  },
  admin: {
    key: 'admin',
    color: MODULE_COLOR_VARS.admin.color,
    soft: MODULE_COLOR_VARS.admin.soft,
    barSoft: 'color-mix(in srgb, var(--color-mod-admin) 30%, transparent)',
    border: 'color-mix(in srgb, var(--color-mod-admin) 38%, transparent)',
  },
  personal: {
    key: 'personal',
    color: MODULE_COLOR_VARS.personal.color,
    soft: MODULE_COLOR_VARS.personal.soft,
    barSoft: 'color-mix(in srgb, var(--color-mod-personal) 30%, transparent)',
    border: 'color-mix(in srgb, var(--color-mod-personal) 38%, transparent)',
  },
  finance: {
    key: 'finance',
    color: MODULE_COLOR_VARS.finance.color,
    soft: MODULE_COLOR_VARS.finance.soft,
    barSoft: 'color-mix(in srgb, var(--color-mod-finance) 30%, transparent)',
    border: 'color-mix(in srgb, var(--color-mod-finance) 38%, transparent)',
  },
  hr: {
    key: 'hr',
    color: MODULE_COLOR_VARS.hr.color,
    soft: MODULE_COLOR_VARS.hr.soft,
    barSoft: 'color-mix(in srgb, var(--color-mod-hr) 30%, transparent)',
    border: 'color-mix(in srgb, var(--color-mod-hr) 38%, transparent)',
  },
  system: {
    key: 'system',
    color: MODULE_COLOR_VARS.system.color,
    soft: MODULE_COLOR_VARS.system.soft,
    barSoft: 'color-mix(in srgb, var(--color-mod-system) 30%, transparent)',
    border: 'color-mix(in srgb, var(--color-mod-system) 38%, transparent)',
  },
}

/** 根据路由名/路径解析一级模块色键；支持显式覆盖，无归属或门户默认湖蓝 business */
export function resolveModalModuleKey(
  explicitModule?: ModuleColorKey,
  routeName?: string,
  routePath?: string,
): ModuleColorKey {
  if (explicitModule) return explicitModule
  const nameKey = (routeName ?? '').trim()
  if (nameKey) {
    const g = groupOf(nameKey)
    if (g) return resolveGroupColorKey(g)
  }
  const pathSeg = (routePath ?? '').trim().replace(/^\/+/, '').split('/')[0] ?? ''
  if (pathSeg) {
    const g = groupOf(pathSeg)
    if (g) return resolveGroupColorKey(g)
    // 兼容常见路由 path 别名 (router/index.ts 与 menus.ts 路径段不一致的少数入口)
    const pathAliases: Record<string, string> = {
      reports: 'workreport',
      tasks: 'task',
      bases: 'base',
    }
    const aliased = pathAliases[pathSeg]
    if (aliased) {
      const ag = groupOf(aliased)
      if (ag) return resolveGroupColorKey(ag)
    }
  }
  return 'business'
}

export function getPaletteToken(key: ModuleColorKey): ModalPaletteToken {
  return MODAL_PALETTE_TOKENS[key] ?? MODAL_PALETTE_TOKENS.business
}

export function getPaletteByOffset(startKey: ModuleColorKey, index: number): ModuleColorKey {
  const startIdx = MODAL_PALETTE_ORDER.indexOf(startKey)
  const base = startIdx >= 0 ? startIdx : 0
  const len = MODAL_PALETTE_ORDER.length
  const safeIdx = ((base + Math.floor(index)) % len + len) % len
  return MODAL_PALETTE_ORDER[safeIdx]!
}

// ── 分组色盘上下文 ──
export interface ModalPaletteContext {
  startKey: () => ModuleColorKey
  nextIndex: () => number
}

const MODAL_PALETTE_KEY: InjectionKey<ModalPaletteContext> = Symbol('oa-modal-palette')

export function provideModalPalette(startKey: MaybeRefOrGetter<ModuleColorKey>): ModalPaletteContext {
  let cursor = 0
  const ctx: ModalPaletteContext = {
    startKey: () => toValue(startKey) ?? 'business',
    nextIndex: () => {
      const i = cursor
      cursor += 1
      return i
    },
  }
  provide(MODAL_PALETTE_KEY, ctx)
  return ctx
}

export function useModalPalette(): ModalPaletteContext | null {
  return inject(MODAL_PALETTE_KEY, null)
}

// ── 分组折叠与校验首错定位上下文 ──
export interface ModalSectionRegistration {
  id: string
  expand: () => void
  collapse: () => void
  isExpanded: () => boolean
  getEl: () => HTMLElement | null
  getErrorCount: () => number
}

export interface ModalValidationContext {
  firstErrorMessage: ShallowRef<string>
  registerSection: (reg: ModalSectionRegistration) => () => void
  focusFirstError: (containerEl?: HTMLElement | null) => Promise<boolean>
  clearFirstError: () => void
}

const MODAL_VALIDATION_KEY: InjectionKey<ModalValidationContext> = Symbol('oa-modal-validation')

const ERROR_SEL = '[data-error="true"], [aria-invalid="true"], .oa-field-error'
const FOCUSABLE_SEL = 'input:not([disabled]):not([type="hidden"]), textarea:not([disabled]), select:not([disabled]), [tabindex]:not([tabindex="-1"]):not([disabled]), button:not([disabled])'

export function useModalValidation(): ModalValidationContext {
  const sections: ModalSectionRegistration[] = []
  const firstErrorMessage = shallowRef('')

  function registerSection(reg: ModalSectionRegistration): () => void {
    sections.push(reg)
    return () => {
      const idx = sections.indexOf(reg)
      if (idx !== -1) sections.splice(idx, 1)
    }
  }

  function clearFirstError(): void {
    firstErrorMessage.value = ''
  }

  async function focusFirstError(containerEl?: HTMLElement | null): Promise<boolean> {
    let targetEl: HTMLElement | null = null
    let targetSection: ModalSectionRegistration | null = null

    for (const sec of sections) {
      const el = sec.getEl()
      const errNode = el?.querySelector<HTMLElement>(ERROR_SEL) ?? null
      if (errNode || sec.getErrorCount() > 0) {
        targetSection = sec
        targetEl = errNode ?? el
        break
      }
    }

    if (!targetEl && containerEl) {
      targetEl = containerEl.querySelector<HTMLElement>(ERROR_SEL)
    }

    if (!targetEl) {
      firstErrorMessage.value = ''
      return false
    }

    // 尝试提取首个可读错误摘要供底栏 #footer-hint 展示
    const errTextEl = targetEl.matches('.oa-field-error')
      ? targetEl
      : targetEl.querySelector<HTMLElement>('.oa-field-error')
    if (errTextEl?.textContent?.trim()) {
      firstErrorMessage.value = errTextEl.textContent.trim()
    }

    if (targetSection && !targetSection.isExpanded()) {
      targetSection.expand()
      await nextTick()
    }

    targetEl.scrollIntoView?.({ block: 'nearest', behavior: 'smooth' })
    const focusable = targetEl.matches(FOCUSABLE_SEL)
      ? targetEl
      : targetEl.querySelector<HTMLElement>(FOCUSABLE_SEL)
    focusable?.focus?.()
    return true
  }

  return {
    firstErrorMessage,
    registerSection,
    focusFirstError,
    clearFirstError,
  }
}

export function provideModalValidation(ctx: ModalValidationContext): ModalValidationContext {
  provide(MODAL_VALIDATION_KEY, ctx)
  return ctx
}

export function useModalValidationContext(): ModalValidationContext | null {
  return inject(MODAL_VALIDATION_KEY, null)
}
