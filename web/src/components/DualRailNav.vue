<script setup lang="ts">
// 单栏层级导航组件（工单 04）：
// - 取消独立第二竖栏，展开宽 204px（图标左 + 完整中文全称右），可独立收折为 56px 仅图标窄条。
// - 三层清晰视觉区分：模块分组头（色点 + 12px 加粗 + 显性箭头，允许多组并开并持久化）→
//   一级菜单（13.5px + 正方形模块色图标 + 有子页签常驻显性箭头，手风琴单开）→
//   二级功能页签（就地缩进展开于 2px 模块色引导竖线内，12.5px + 小圆点）。
// - 彻底移除分组头、一级菜单与底部数量数字徽标；保留未读红点与供应商待确认变更角标。
// - 侧栏内零原生 title，统一走 v-oa-tip；预留 #top（搜索栏）与 #pinned（当前详情置顶区）插槽。
import { computed, getCurrentInstance, nextTick, onBeforeUnmount, onMounted, ref, shallowRef, watch } from 'vue'
import { RouterLink, type Router } from 'vue-router'
import { ArrowLeft, ChevronDown, Search, X } from 'lucide-vue-next'
import type { MenuGroup, MenuItem } from '@/menus'
import { groupOpen, readRailSaved, writeRailSaved, type RailSaved } from '@/layouts/railCollapse'
import {
  MODULE_COLOR_VARS,
  resolveGroupColorKey,
  resolveMenuSubTabs,
  type RailSubTab,
} from '@/layouts/railLayout'
import NotifyBadge from '@/components/NotifyBadge.vue'

export interface PinnedDetailInfo {
  title: string
  backTo?: string
  groupTitle?: string
  items: RailSubTab[]
  activeKey: string
}

const props = defineProps<{
  menuGroups: MenuGroup[]
  activeMenuKey: string
  activeRouteName: string
  subTabs: RailSubTab[]
  secondaryCollapsed: boolean
  unreadCount: number
  supBadge: number
  accountName?: string
  moduleCount?: number
  detailPinned?: PinnedDetailInfo | null
}>()

const emit = defineEmits<{
  selectSubTab: [key: string]
  expandRail: []
  detailBack: []
}>()

/** 消息中心的菜单键 (未读红点挂这一行) */
const MSG_MENU = 'messages'

const railSaved = ref<RailSaved>(readRailSaved())

const isCollapsed = computed(() => props.secondaryCollapsed)

/** 侧栏顶部实时菜单搜索状态与聚焦控制 */
const searchQuery = shallowRef('')
const searchInputEl = shallowRef<HTMLInputElement | null>(null)
const pendingFocusSearch = ref(false)

const normalizedQuery = computed(() => searchQuery.value.trim().toLowerCase())
const hasSearchQuery = computed(() => normalizedQuery.value.length > 0)

function clearSearch(blur = false): void {
  searchQuery.value = ''
  if (blur) searchInputEl.value?.blur()
}

async function focusSearchFromCollapsedOrHotkey(): Promise<void> {
  if (isCollapsed.value) {
    pendingFocusSearch.value = true
    emit('expandRail')
    return
  }
  await nextTick()
  searchInputEl.value?.focus()
}

watch(isCollapsed, async (collapsed) => {
  if (!collapsed && pendingFocusSearch.value) {
    pendingFocusSearch.value = false
    await nextTick()
    searchInputEl.value?.focus()
  }
})

function onGlobalKeydown(e: KeyboardEvent): void {
  if (e.isComposing) return
  if (e.key.toLowerCase() === 'k' && (e.metaKey || e.ctrlKey)) {
    e.preventDefault()
    void focusSearchFromCollapsedOrHotkey()
  }
}

function onSearchEsc(e: KeyboardEvent): void {
  if (e.isComposing) return
  e.preventDefault()
  clearSearch(true)
}

onMounted(() => {
  document.addEventListener('keydown', onGlobalKeydown)
})

onBeforeUnmount(() => {
  document.removeEventListener('keydown', onGlobalKeydown)
})

function modVars(groupTitle: string): Record<string, string> {
  const pair = MODULE_COLOR_VARS[resolveGroupColorKey(groupTitle)]
  return { '--mod-c': pair.color, '--mod-soft': pair.soft }
}

const activeGroup = computed(
  () => props.menuGroups.find((g) =>
    g.items.some((m) => props.activeMenuKey === m.name)
    || (g.children ?? []).some((c) => c.items.some((m) => props.activeMenuKey === m.name)))?.title ?? '',
)

const isOpen = (title: string): boolean => {
  if (hasSearchQuery.value) return true
  return groupOpen(title, {
    saved: railSaved.value,
    groups: props.menuGroups.map((x) => x.title),
  })
}

function toggleGroup(title: string): void {
  railSaved.value = { ...railSaved.value, [title]: !isOpen(title) }
  writeRailSaved(railSaved.value)
}

watch(activeGroup, (title) => {
  if (!title || groupOpen(title, { saved: railSaved.value, groups: props.menuGroups.map((x) => x.title) })) return
  railSaved.value = { ...railSaved.value, [title]: true }
  writeRailSaved(railSaved.value)
})

interface RailEntry {
  key: string
  label?: string
  menu?: MenuItem
}

/** 获取某个一级菜单的二级功能页签：当前激活菜单优先吃动态注入（页内），否则回落静态路由级中心页签 */
function subTabsForMenu(menuName: string): RailSubTab[] {
  if (props.activeMenuKey === menuName && props.subTabs.length > 0) {
    return props.subTabs
  }
  return resolveMenuSubTabs(menuName)
}

/** 搜索态下的实时过滤：仅吃已权限过滤的 menuGroups，同时匹配分组名/一级菜单全称/二级页签全称 */
const visibleGroups = computed<MenuGroup[]>(() => {
  const q = normalizedQuery.value
  if (!q) return props.menuGroups
  const out: MenuGroup[] = []
  for (const g of props.menuGroups) {
    const groupHit = g.title.toLowerCase().includes(q)
    const matchMenu = (m: MenuItem): boolean => {
      if (groupHit || m.title.toLowerCase().includes(q)) return true
      return subTabsForMenu(m.name).some((t) => t.title.toLowerCase().includes(q))
    }
    const items = g.items.filter(matchMenu)
    const children = (g.children ?? [])
      .map((c) => ({ ...c, items: c.items.filter(matchMenu) }))
      .filter((c) => c.items.length > 0)
    if (items.length > 0 || children.length > 0) {
      out.push({ ...g, items, children })
    }
  }
  return out
})

function visibleSubTabsForMenu(menu: MenuItem, groupTitle: string): RailSubTab[] {
  const tabs = subTabsForMenu(menu.name)
  const q = normalizedQuery.value
  if (!q) return tabs
  const matched = tabs.filter((t) => t.title.toLowerCase().includes(q))
  if (matched.length > 0) return matched
  if (menu.title.toLowerCase().includes(q) || groupTitle.toLowerCase().includes(q)) return tabs
  return []
}

function railEntries(group: MenuGroup): RailEntry[] {
  const out: RailEntry[] = []
  for (const child of group.children ?? []) {
    out.push({ key: `label:${child.title}`, label: child.title })
    for (const menu of child.items) out.push({ key: menu.name, menu })
  }
  for (const menu of group.items) out.push({ key: menu.name, menu })
  return out
}

function groupHoldsUnread(group: MenuGroup): boolean {
  return props.unreadCount > 0 && railEntries(group).some((e) => e.menu?.name === MSG_MENU)
}

/** 手风琴单开状态：同时最多展开一个一级菜单的二级功能页签 */
const expandedMenuKey = ref<string | null>(
  props.activeMenuKey && subTabsForMenu(props.activeMenuKey).length > 0 ? props.activeMenuKey : null,
)

watch(
  () => [props.activeMenuKey, props.subTabs.length] as const,
  ([key]) => {
    if (key && subTabsForMenu(key).length > 0) {
      expandedMenuKey.value = key
    }
  },
)

function isMenuSubExpanded(menu: MenuItem, groupTitle: string): boolean {
  if (isCollapsed.value) return false
  const tabs = visibleSubTabsForMenu(menu, groupTitle)
  if (tabs.length === 0) return false
  if (hasSearchQuery.value) {
    const q = normalizedQuery.value
    const tabHit = subTabsForMenu(menu.name).some((t) => t.title.toLowerCase().includes(q))
    return tabHit || menu.title.toLowerCase().includes(q)
  }
  return expandedMenuKey.value === menu.name
}

function navRouter(): Router | undefined {
  return getCurrentInstance()?.appContext.config.globalProperties.$router as Router | undefined
}

const router = navRouter()

/** 侧栏展开态下，带子页签的一级菜单整行与箭头执行同一套展开/收起：
 *  从收起变为展开时进入该模块默认列表（页面内子签同步切回首签）；收起时保留当前页面。 */
function toggleMenuWithDefaultNav(menu: MenuItem): void {
  if (expandedMenuKey.value === menu.name) {
    expandedMenuKey.value = null
    return
  }
  expandedMenuKey.value = menu.name
  const tabs = props.activeMenuKey === menu.name && props.subTabs.length > 0 ? props.subTabs : []
  if (router && router.currentRoute.value.path !== menu.path) {
    void router.push(menu.path)
  } else if (tabs.length > 0 && tabs[0]?.onSelect && !isTabActive(tabs[0])) {
    tabs[0].onSelect()
  }
}

function onMenuLinkClick(
  e: MouseEvent,
  menu: MenuItem,
  groupTitle: string,
  navigate: (ev?: MouseEvent) => void,
): void {
  if (e.metaKey || e.ctrlKey || e.shiftKey || e.altKey || e.button !== 0) return
  if (!isCollapsed.value && !hasSearchQuery.value && visibleSubTabsForMenu(menu, groupTitle).length > 0) {
    e.preventDefault()
    toggleMenuWithDefaultNav(menu)
    return
  }
  if (subTabsForMenu(menu.name).length > 0) {
    expandedMenuKey.value = menu.name
  }
  navigate(e)
}

function onSubTabToggle(menu: MenuItem): void {
  if (hasSearchQuery.value) {
    expandedMenuKey.value = expandedMenuKey.value === menu.name ? null : menu.name
    return
  }
  toggleMenuWithDefaultNav(menu)
}

/** 两级功能页签内部折叠状态（兼容 RailSubTab.children） */
const subGroupCollapsed = ref<Record<string, boolean>>({})

function subTabHasActiveChild(tab: RailSubTab): boolean {
  return (tab.children ?? []).some((c) => c.name === props.activeRouteName || subTabHasActiveChild(c))
}

function isSubGroupOpen(tab: RailSubTab): boolean {
  if (Object.hasOwn(subGroupCollapsed.value, tab.name)) {
    return !subGroupCollapsed.value[tab.name]
  }
  return subTabHasActiveChild(tab)
}

function toggleSubGroup(name: string, currentOpen: boolean): void {
  subGroupCollapsed.value = { ...subGroupCollapsed.value, [name]: currentOpen }
}

/** 独立挂载场景（如单测未传 menuGroups 仅传 subTabs）直接渲染二级页签 */
const standaloneSubTabs = computed(() => props.menuGroups.length === 0 && !props.detailPinned && props.subTabs.length > 0)

/** 当前详情置顶区：展开态且无搜索词时展示，收折 56px 或输入搜索词自动避让不遮挡 */
const showPinnedDetail = computed(() =>
  Boolean(props.detailPinned && props.detailPinned.items.length > 0 && !isCollapsed.value && !hasSearchQuery.value))

function isTabActive(tab: RailSubTab): boolean {
  return tab.active ?? props.activeRouteName === tab.name
}

function isDetailTabActive(tab: RailSubTab): boolean {
  return tab.active ?? props.detailPinned?.activeKey === tab.name
}

function onDetailTabClick(tab: RailSubTab): void {
  if (tab.onSelect) tab.onSelect()
  else emit('selectSubTab', tab.name)
}
</script>

<template>
  <aside
    data-test="primary-rail"
    aria-label="主菜单"
    class="sticky top-0 z-[var(--z-chrome)] flex h-screen shrink-0 flex-col overflow-y-auto overflow-x-hidden border-r border-line bg-bg py-2.5 transition-[width] duration-150"
    :class="isCollapsed ? 'w-[56px] items-center px-1.5' : 'w-[204px] px-2'"
  >
    <!-- 品牌头 -->
    <div
      v-oa-tip="'嘉创 OA'"
      class="mb-2 flex h-8 shrink-0 items-center"
      :class="isCollapsed ? 'w-8 justify-center' : 'gap-2 px-1.5'"
    >
      <img
        src="/logo-mark.png"
        alt="嘉创科技"
        class="h-6 w-6 shrink-0 object-contain"
      >
      <span
        v-if="!isCollapsed"
        class="truncate text-[13.5px] font-bold tracking-tight text-ink"
      >嘉创 OA</span>
    </div>

    <!-- 侧栏实时菜单搜索栏（展开态输入框；56px 收折态搜索图标钮） -->
    <div
      v-if="!isCollapsed"
      class="mb-2 flex h-8 w-full shrink-0 items-center gap-1.5 rounded-[7px] border border-line bg-panel px-2 focus-within:border-accent"
    >
      <Search class="h-3.5 w-3.5 shrink-0 text-ink-3" />
      <input
        ref="searchInputEl"
        v-model="searchQuery"
        type="text"
        placeholder="搜索菜单"
        aria-label="搜索菜单"
        data-test="sidebar-search-input"
        class="min-w-0 flex-1 border-0 bg-transparent text-[12.5px] text-ink outline-none placeholder:text-ink-3"
        @keydown.escape="onSearchEsc"
      >
      <button
        v-if="hasSearchQuery"
        v-oa-tip="'清空搜索'"
        type="button"
        aria-label="清空搜索"
        data-test="sidebar-search-clear"
        class="flex h-4 w-4 shrink-0 cursor-pointer items-center justify-center rounded border-0 bg-transparent p-0 text-ink-3 hover:text-ink"
        @click="clearSearch(false)"
      >
        <X class="h-3 w-3" />
      </button>
      <kbd
        v-else
        class="shrink-0 rounded-[4px] border border-line bg-bg px-1 text-[10.5px] font-medium leading-[1.4] text-ink-3"
      >⌘K</kbd>
    </div>
    <button
      v-else
      v-oa-tip="'搜索菜单 (⌘K)'"
      type="button"
      aria-label="搜索菜单"
      data-test="sidebar-search-trigger"
      class="mb-2 flex h-8 w-8 shrink-0 cursor-pointer items-center justify-center rounded-[7px] border border-line bg-panel text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
      @click="focusSearchFromCollapsedOrHotkey"
    >
      <Search class="h-4 w-4 shrink-0" />
    </button>

    <slot
      name="top"
      :collapsed="isCollapsed"
    />

    <!-- 当前详情置顶区（收折为 56px 或输入搜索词时自动避让不遮挡） -->
    <section
      v-if="showPinnedDetail && detailPinned"
      data-test="pinned-detail"
      :aria-label="`当前详情：${detailPinned.title}`"
      :style="modVars(detailPinned.groupTitle ?? '')"
      class="mb-2 w-full shrink-0 rounded-[9px] border p-1.5"
      style="border-color: color-mix(in srgb, var(--mod-c) 32%, transparent); background-color: var(--mod-soft);"
    >
      <div class="mb-1 flex items-center gap-1.5 px-1">
        <button
          v-oa-tip="'返回列表'"
          type="button"
          aria-label="返回列表"
          data-test="pinned-detail-back"
          class="flex h-6 w-6 shrink-0 cursor-pointer items-center justify-center rounded-[5px] border-0 bg-transparent text-ink-2 transition-colors hover:bg-bg/80 hover:text-ink"
          @click="emit('detailBack')"
        >
          <ArrowLeft class="h-3.5 w-3.5 shrink-0" />
        </button>
        <span
          v-oa-tip="detailPinned.title"
          data-test="pinned-detail-title"
          class="min-w-0 flex-1 truncate text-[12.5px] font-semibold leading-tight"
          style="color: var(--mod-c);"
        >{{ detailPinned.title }}</span>
      </div>
      <div
        data-test="pinned-detail-tabs"
        class="flex flex-col gap-0.5"
      >
        <button
          v-for="tab in detailPinned.items"
          :key="tab.name"
          v-oa-tip="tab.title"
          type="button"
          :aria-label="tab.title"
          :aria-current="isDetailTabActive(tab) ? 'page' : undefined"
          data-test="pinned-detail-tab"
          :data-tab-key="tab.name"
          class="flex w-full cursor-pointer items-center gap-2 rounded-[6px] border-0 px-2 py-1 text-left text-[12.5px] leading-[1.3] transition-colors"
          :class="isDetailTabActive(tab) ? 'bg-bg font-semibold shadow-[0_1px_2px_rgba(0,0,0,0.04)]' : 'bg-transparent text-ink-2 hover:bg-bg/60 hover:text-ink'"
          :style="isDetailTabActive(tab) ? { color: 'var(--mod-c)' } : undefined"
          @click="onDetailTabClick(tab)"
        >
          <span
            class="h-[5px] w-[5px] shrink-0 rounded-full"
            :style="isDetailTabActive(tab) ? { backgroundColor: 'var(--mod-c)' } : { backgroundColor: 'currentColor', opacity: 0.45 }"
          />
          <span class="truncate">{{ tab.title }}</span>
        </button>
      </div>
    </section>

    <slot
      name="pinned"
      :collapsed="isCollapsed"
    />

    <nav class="flex w-full flex-1 flex-col gap-0.5">
      <!-- 独立挂载兜底（无 menuGroups 时直接展示传入的 subTabs） -->
      <div
        v-if="standaloneSubTabs"
        data-test="menu-subtabs"
        class="flex flex-col gap-0.5 border-l-2 border-accent pl-2"
      >
        <template
          v-for="tab in subTabs"
          :key="tab.name"
        >
          <div
            v-if="tab.children?.length"
            class="flex flex-col gap-0.5"
          >
            <button
              v-oa-tip="tab.title"
              type="button"
              :aria-expanded="isSubGroupOpen(tab)"
              data-test="subtab-group-toggle"
              class="flex w-full cursor-pointer items-center justify-between rounded-[6px] border-0 bg-transparent px-2 py-1 text-left text-[12.5px] font-semibold text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
              @click="toggleSubGroup(tab.name, isSubGroupOpen(tab))"
            >
              <span class="truncate">{{ tab.title }}</span>
              <ChevronDown
                class="h-3.5 w-3.5 shrink-0 opacity-60 transition-transform duration-150"
                :class="{ '-rotate-90': !isSubGroupOpen(tab) }"
              />
            </button>
            <template v-if="isSubGroupOpen(tab)">
              <RouterLink
                v-for="child in tab.children"
                :key="child.name"
                v-oa-tip="child.title"
                :to="child.path ?? '/'"
                :aria-label="child.title"
                :aria-current="activeRouteName === child.name ? 'page' : undefined"
                class="flex items-center gap-2 rounded-[6px] px-2 py-1 text-[12.5px] text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
                :class="{ 'bg-accent-soft font-semibold text-accent': activeRouteName === child.name }"
              >
                <span class="h-[5px] w-[5px] shrink-0 rounded-full bg-current opacity-60" />
                <span class="truncate">{{ child.title }}</span>
              </RouterLink>
            </template>
          </div>
          <button
            v-else-if="tab.onSelect || !tab.path"
            v-oa-tip="tab.title"
            type="button"
            :aria-label="tab.title"
            :aria-current="isTabActive(tab) ? 'page' : undefined"
            data-test="subtab-action-btn"
            class="flex w-full cursor-pointer items-center gap-2 rounded-[6px] border-0 bg-transparent px-2 py-1 text-left text-[12.5px] text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
            :class="{ 'bg-accent-soft font-semibold text-accent': isTabActive(tab) }"
            @click="tab.onSelect ? tab.onSelect() : emit('selectSubTab', tab.name)"
          >
            <span class="h-[5px] w-[5px] shrink-0 rounded-full bg-current opacity-60" />
            <span class="truncate">{{ tab.title }}</span>
          </button>
          <RouterLink
            v-else
            v-oa-tip="tab.title"
            :to="tab.path"
            :aria-label="tab.title"
            :aria-current="isTabActive(tab) ? 'page' : undefined"
            class="flex items-center gap-2 rounded-[6px] px-2 py-1 text-[12.5px] text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
            :class="{ 'bg-accent-soft font-semibold text-accent': isTabActive(tab) }"
          >
            <span class="h-[5px] w-[5px] shrink-0 rounded-full bg-current opacity-60" />
            <span class="truncate">{{ tab.title }}</span>
          </RouterLink>
        </template>
      </div>

      <!-- 搜索无匹配项空态 -->
      <div
        v-if="hasSearchQuery && !standaloneSubTabs && visibleGroups.length === 0"
        data-test="sidebar-search-empty"
        class="px-2 py-6 text-center text-[12.5px] text-ink-3"
      >
        没有匹配的菜单
      </div>

      <!-- 标准三层单栏层级导航 -->
      <div
        v-for="(group, gIdx) in visibleGroups"
        :key="group.title"
        role="group"
        :aria-label="group.title"
        :style="modVars(group.title)"
        class="flex w-full flex-col gap-0.5"
        :class="gIdx > 0 ? 'mt-1.5 border-t border-line pt-1.5' : ''"
      >
        <!-- 第 1 层：模块分组头 -->
        <button
          v-oa-tip="isCollapsed ? group.title : ''"
          type="button"
          :aria-expanded="isOpen(group.title)"
          :aria-label="group.title"
          data-test="rail-group-toggle"
          class="relative flex w-full cursor-pointer items-center rounded-[7px] border-0 bg-transparent transition-colors hover:bg-panel-2"
          :class="isCollapsed ? 'h-7 justify-center px-0' : 'gap-2 px-2 py-1.5 text-left'"
          @click="toggleGroup(group.title)"
        >
          <span
            data-test="group-color-dot"
            class="h-[7px] w-[7px] shrink-0 rounded-full"
            style="background-color: var(--mod-c);"
          />
          <template v-if="!isCollapsed">
            <span
              class="min-w-0 flex-1 truncate text-[12px] font-bold leading-tight"
              style="color: var(--mod-c);"
            >{{ group.title }}</span>
            <ChevronDown
              class="h-3.5 w-3.5 shrink-0 opacity-60 transition-transform duration-150"
              :class="{ '-rotate-90': !isOpen(group.title) }"
              style="color: var(--mod-c);"
            />
          </template>
          <NotifyBadge
            v-if="!isOpen(group.title) && groupHoldsUnread(group)"
            :class="isCollapsed ? 'absolute right-1.5 top-1' : 'shrink-0'"
            aria-label="有未读消息"
            data-test="group-dot"
          />
        </button>

        <!-- 组内菜单项 -->
        <template v-if="isOpen(group.title)">
          <template
            v-for="entry in railEntries(group)"
            :key="entry.key"
          >
            <div
              v-if="entry.label && !isCollapsed"
              class="truncate px-2 pt-1 text-[11.5px] font-medium text-ink-3"
            >
              {{ entry.label }}
            </div>
            <div
              v-else-if="entry.menu"
              class="flex w-full flex-col"
            >
              <!-- 第 2 层：一级菜单 -->
              <div class="relative flex w-full items-center">
                <RouterLink
                  v-slot="{ href, navigate }"
                  :to="entry.menu.path"
                  custom
                >
                  <a
                    v-oa-tip="isCollapsed ? entry.menu.title : ''"
                    :href="href"
                    :aria-label="entry.menu.title"
                    :aria-current="activeMenuKey === entry.menu.name ? 'page' : undefined"
                    :aria-expanded="!isCollapsed && visibleSubTabsForMenu(entry.menu, group.title).length > 0 ? isMenuSubExpanded(entry.menu, group.title) : undefined"
                    data-test="rail-menu-link"
                    class="relative flex w-full items-center rounded-[7px] transition-colors hover:bg-panel-2 hover:text-ink"
                    :class="[
                      isCollapsed ? 'h-[36px] justify-center px-0' : 'gap-2.5 py-1.5 pl-2.5 text-[13.5px]',
                      !isCollapsed && subTabsForMenu(entry.menu.name).length > 0 ? 'pr-7' : !isCollapsed ? 'pr-2' : '',
                      activeMenuKey === entry.menu.name ? 'font-semibold text-ink' : 'text-ink-2',
                    ]"
                    :style="activeMenuKey === entry.menu.name ? { backgroundColor: 'var(--mod-soft)', color: 'var(--mod-c)' } : undefined"
                    @click="onMenuLinkClick($event, entry.menu, group.title, navigate)"
                  >
                    <span
                      v-if="activeMenuKey === entry.menu.name"
                      class="absolute left-0 top-1/2 h-4 w-[3px] -translate-y-1/2 rounded-r-[2px]"
                      style="background-color: var(--mod-c);"
                    />
                    <component
                      :is="entry.menu.icon"
                      class="h-[16px] w-[16px] shrink-0"
                      :style="{ color: 'var(--mod-c)' }"
                    />
                    <span
                      v-if="!isCollapsed"
                      class="min-w-0 flex-1 truncate leading-[1.3]"
                    >{{ entry.menu.title }}</span>
                    <NotifyBadge
                      v-if="entry.menu.name === 'suppliers' && supBadge"
                      :class="isCollapsed ? 'absolute right-1 top-1' : 'shrink-0'"
                      :count="supBadge"
                      :aria-label="`${supBadge} 家供应商的信息变更等你确认`"
                      data-test="sup-badge"
                    />
                    <NotifyBadge
                      v-else-if="entry.menu.name === MSG_MENU && unreadCount"
                      :class="isCollapsed ? 'absolute right-1.5 top-1.5' : 'shrink-0'"
                      aria-label="有未读消息"
                      data-test="msg-dot"
                    />
                  </a>
                </RouterLink>

                <!-- 显性常驻折叠箭头（仅带二级功能页签的一级菜单渲染） -->
                <button
                  v-if="!isCollapsed && visibleSubTabsForMenu(entry.menu, group.title).length > 0"
                  v-oa-tip="isMenuSubExpanded(entry.menu, group.title) ? '收起子页签' : '展开子页签'"
                  type="button"
                  :aria-label="`${isMenuSubExpanded(entry.menu, group.title) ? '收起' : '展开'}${entry.menu.title}子页签`"
                  :aria-expanded="isMenuSubExpanded(entry.menu, group.title)"
                  data-test="menu-subtab-toggle"
                  :data-menu-key="entry.menu.name"
                  class="absolute right-1 flex h-6 w-6 cursor-pointer items-center justify-center rounded-[5px] border-0 bg-transparent text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
                  @click.prevent.stop="onSubTabToggle(entry.menu)"
                >
                  <ChevronDown
                    class="h-3.5 w-3.5 shrink-0 transition-transform duration-150"
                    :class="{ '-rotate-90': !isMenuSubExpanded(entry.menu, group.title) }"
                  />
                </button>
              </div>

              <!-- 第 3 层：二级功能页签（就地缩进于 2px 模块色引导竖线内） -->
              <div
                v-if="isMenuSubExpanded(entry.menu, group.title)"
                data-test="menu-subtabs"
                :data-menu-key="entry.menu.name"
                class="my-0.5 ml-[19px] flex flex-col gap-0.5 border-l-2 pl-2"
                style="border-color: var(--mod-c);"
              >
                <template
                  v-for="tab in visibleSubTabsForMenu(entry.menu, group.title)"
                  :key="tab.name"
                >
                  <button
                    v-if="tab.onSelect || !tab.path"
                    v-oa-tip="tab.title"
                    type="button"
                    :aria-label="tab.title"
                    :aria-current="isTabActive(tab) ? 'page' : undefined"
                    data-test="subtab-action-btn"
                    class="flex w-full cursor-pointer items-center gap-2 rounded-[6px] border-0 bg-transparent px-2 py-1 text-left text-[12.5px] leading-[1.3] text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
                    :class="{ 'font-semibold': isTabActive(tab) }"
                    :style="isTabActive(tab) ? { backgroundColor: 'var(--mod-soft)', color: 'var(--mod-c)' } : undefined"
                    @click="tab.onSelect ? tab.onSelect() : emit('selectSubTab', tab.name)"
                  >
                    <span
                      class="h-[5px] w-[5px] shrink-0 rounded-full"
                      :style="isTabActive(tab) ? { backgroundColor: 'var(--mod-c)' } : { backgroundColor: 'currentColor', opacity: 0.45 }"
                    />
                    <span class="truncate">{{ tab.title }}</span>
                  </button>
                  <RouterLink
                    v-else
                    v-oa-tip="tab.title"
                    :to="tab.path"
                    :aria-label="tab.title"
                    :aria-current="isTabActive(tab) ? 'page' : undefined"
                    class="flex items-center gap-2 rounded-[6px] px-2 py-1 text-[12.5px] leading-[1.3] text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
                    :class="{ 'font-semibold': isTabActive(tab) }"
                    :style="isTabActive(tab) ? { backgroundColor: 'var(--mod-soft)', color: 'var(--mod-c)' } : undefined"
                  >
                    <span
                      class="h-[5px] w-[5px] shrink-0 rounded-full"
                      :style="isTabActive(tab) ? { backgroundColor: 'var(--mod-c)' } : { backgroundColor: 'currentColor', opacity: 0.45 }"
                    />
                    <span class="truncate">{{ tab.title }}</span>
                  </RouterLink>
                </template>
              </div>
            </div>
          </template>
        </template>
      </div>
    </nav>
  </aside>
</template>
