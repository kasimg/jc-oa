<script setup lang="ts">
// 双 48px 竖栏导航组件：
// - 第一条竖栏 (48px)：按授权展示两级菜单，图标 + 短名称，悬停 title 展示全称，可纵向滚动。
// - 第二条竖栏 (48px)：按需展示两级功能页签，无功能页签或已收起时不占位（不留空栏）。
import { computed, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { ChevronDown, Circle } from 'lucide-vue-next'
import type { MenuGroup, MenuItem } from '@/menus'
import { groupOpen, readRailSaved, writeRailSaved, type RailSaved } from '@/layouts/railCollapse'
import { shortGroupLabel, shortMenuLabel, type RailSubTab } from '@/layouts/railLayout'
import NotifyBadge from '@/components/NotifyBadge.vue'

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
}>()

const emit = defineEmits<{
  selectSubTab: [key: string]
}>()

/** 消息中心的菜单键 (未读红点挂这一行) */
const MSG_MENU = 'messages'

const railSaved = ref<RailSaved>(readRailSaved())

const activeGroup = computed(
  () => props.menuGroups.find((g) =>
    g.items.some((m) => props.activeMenuKey === m.name)
    || (g.children ?? []).some((c) => c.items.some((m) => props.activeMenuKey === m.name)))?.title ?? '',
)

const isOpen = (title: string): boolean => groupOpen(title, {
  saved: railSaved.value,
  groups: props.menuGroups.map((x) => x.title),
})

function toggleGroup(title: string): void {
  railSaved.value = { ...railSaved.value, [title]: !isOpen(title) }
  writeRailSaved(railSaved.value)
}

watch(activeGroup, (title) => {
  if (!title || isOpen(title)) return
  railSaved.value = { ...railSaved.value, [title]: true }
  writeRailSaved(railSaved.value)
})

interface RailEntry {
  key: string
  label?: string
  menu?: MenuItem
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

/** 第二条竖栏是否实际显示：必须有功能页签且未收起至单栏 */
const showSecondary = computed(() => props.subTabs.length > 0 && !props.secondaryCollapsed)

/** 第二条竖栏两级分组折叠状态（默认展开含当前激活项的分组） */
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
</script>

<template>
  <div class="sticky top-0 z-20 flex h-screen shrink-0">
    <!-- 第一条 48px 竖栏：主菜单（两级折叠） -->
    <aside
      data-test="primary-rail"
      aria-label="主菜单"
      class="flex h-screen w-[48px] shrink-0 flex-col items-center overflow-y-auto border-r border-line bg-bg py-2"
    >
      <div
        v-oa-tip="'嘉创 OA'"
        class="mb-2 flex h-8 w-8 shrink-0 items-center justify-center"
      >
        <img
          src="/logo-mark.png"
          alt="嘉创科技"
          class="h-6 w-6 object-contain"
        >
      </div>

      <nav class="flex w-full flex-1 flex-col items-center gap-1 px-1">
        <div
          v-for="group in menuGroups"
          :key="group.title"
          role="group"
          :aria-label="group.title"
          class="flex w-full flex-col items-center gap-0.5"
        >
          <button
            type="button"
            class="relative flex w-full cursor-pointer items-center justify-center gap-0.5 rounded-[6px] border-0 bg-transparent px-0.5 py-1 text-[10.5px] font-semibold leading-tight text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
            :aria-expanded="isOpen(group.title)"
            :title="group.title"
            data-test="rail-group-toggle"
            @click="toggleGroup(group.title)"
          >
            <span class="truncate">{{ shortGroupLabel(group.title) }}</span>
            <span class="sr-only">{{ group.title }}</span>
            <ChevronDown
              class="h-2.5 w-2.5 shrink-0 opacity-60 transition-transform duration-150"
              :class="{ '-rotate-90': !isOpen(group.title) }"
            />
            <NotifyBadge
              v-if="!isOpen(group.title) && groupHoldsUnread(group)"
              class="absolute right-0.5 top-0.5"
              aria-label="有未读消息"
              data-test="group-dot"
            />
          </button>

          <template v-if="isOpen(group.title)">
            <template
              v-for="entry in railEntries(group)"
              :key="entry.key"
            >
              <div
                v-if="entry.label"
                class="w-full truncate px-0.5 pt-1 text-center text-[10.5px] leading-tight text-ink-3/80"
                :title="entry.label"
              >
                {{ entry.label.slice(0, 2) }}
              </div>
              <RouterLink
                v-else-if="entry.menu"
                :to="entry.menu.path"
                :title="entry.menu.title"
                :aria-label="entry.menu.title"
                :aria-current="activeMenuKey === entry.menu.name ? 'page' : undefined"
                class="relative flex w-full flex-col items-center justify-center gap-0.5 rounded-[7px] px-0.5 py-1.5 text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
                :class="{
                  'bg-accent-soft font-semibold text-accent hover:bg-accent-soft hover:text-accent':
                    activeMenuKey === entry.menu.name,
                }"
              >
                <span
                  v-if="activeMenuKey === entry.menu.name"
                  class="absolute -left-[4px] top-1/2 h-4 w-[2.5px] -translate-y-1/2 rounded-r-[2px] bg-gradient-to-b from-accent-2 to-accent"
                />
                <component
                  :is="entry.menu.icon"
                  class="h-[16px] w-[16px] shrink-0"
                  :class="activeMenuKey === entry.menu.name ? 'opacity-100' : 'opacity-75'"
                />
                <span class="w-full truncate text-center text-[10.5px] leading-[1.15]">
                  {{ shortMenuLabel(entry.menu.title, entry.menu.name) }}
                </span>
                <NotifyBadge
                  v-if="entry.menu.name === 'suppliers' && supBadge"
                  class="absolute right-0.5 top-0.5"
                  :count="supBadge"
                  :aria-label="`${supBadge} 家供应商的信息变更等你确认`"
                  data-test="sup-badge"
                />
                <NotifyBadge
                  v-else-if="entry.menu.name === MSG_MENU && unreadCount"
                  class="absolute right-0.5 top-0.5"
                  aria-label="有未读消息"
                  data-test="msg-dot"
                />
              </RouterLink>
            </template>
          </template>
        </div>
      </nav>

      <div
        v-if="moduleCount !== undefined"
        class="mt-2 w-full shrink-0 border-t border-line pt-1.5 text-center text-[10.5px] leading-tight text-ink-3"
        :title="`${accountName ?? ''} · 可见 ${moduleCount} 个模块`"
        data-test="visible-modules"
      >
        {{ moduleCount }}
      </div>
    </aside>

    <!-- 第二条 48px 竖栏：功能页签（两级，按需显示，无页签不留空栏） -->
    <aside
      v-if="showSecondary"
      data-test="secondary-rail"
      aria-label="功能页签"
      class="flex h-screen w-[48px] shrink-0 flex-col items-center overflow-y-auto border-r border-line bg-page/60 py-2"
    >
      <nav class="flex w-full flex-1 flex-col items-center gap-1 px-1">
        <template
          v-for="tab in subTabs"
          :key="tab.name"
        >
          <div
            v-if="tab.children?.length"
            class="flex w-full flex-col items-center gap-0.5"
          >
            <button
              type="button"
              class="flex w-full cursor-pointer items-center justify-center gap-0.5 rounded-[6px] border-0 bg-transparent px-0.5 py-1 text-[10.5px] font-semibold leading-tight text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
              :title="tab.title"
              :aria-expanded="isSubGroupOpen(tab)"
              data-test="subtab-group-toggle"
              @click="toggleSubGroup(tab.name, isSubGroupOpen(tab))"
            >
              <span class="truncate">{{ tab.shortLabel }}</span>
              <ChevronDown
                class="h-2.5 w-2.5 shrink-0 opacity-60 transition-transform duration-150"
                :class="{ '-rotate-90': !isSubGroupOpen(tab) }"
              />
            </button>
            <template v-if="isSubGroupOpen(tab)">
              <RouterLink
                v-for="child in tab.children"
                :key="child.name"
                :to="child.path ?? '/'"
                :title="child.title"
                :aria-label="child.title"
                :aria-current="activeRouteName === child.name ? 'page' : undefined"
                class="relative flex w-full flex-col items-center justify-center gap-0.5 rounded-[7px] px-0.5 py-1.5 text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
                :class="{
                  'bg-accent-soft font-semibold text-accent hover:bg-accent-soft hover:text-accent':
                    activeRouteName === child.name,
                }"
              >
                <span
                  v-if="activeRouteName === child.name"
                  class="absolute -left-[4px] top-1/2 h-4 w-[2.5px] -translate-y-1/2 rounded-r-[2px] bg-gradient-to-b from-accent-2 to-accent"
                />
                <component
                  :is="child.icon ?? Circle"
                  class="h-[15px] w-[15px] shrink-0"
                  :class="activeRouteName === child.name ? 'opacity-100' : 'opacity-70'"
                />
                <span class="w-full truncate text-center text-[10.5px] leading-[1.15]">
                  {{ child.shortLabel }}
                </span>
              </RouterLink>
            </template>
          </div>
          <button
            v-else-if="tab.onSelect || !tab.path"
            type="button"
            :title="tab.title"
            :aria-label="tab.title"
            :aria-current="(tab.active ?? activeRouteName === tab.name) ? 'page' : undefined"
            data-test="subtab-action-btn"
            class="relative flex w-full cursor-pointer flex-col items-center justify-center gap-0.5 rounded-[7px] border-0 bg-transparent px-0.5 py-1.5 text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
            :class="{
              'bg-accent-soft font-semibold text-accent hover:bg-accent-soft hover:text-accent':
                tab.active ?? activeRouteName === tab.name,
            }"
            @click="tab.onSelect ? tab.onSelect() : emit('selectSubTab', tab.name)"
          >
            <span
              v-if="tab.active ?? activeRouteName === tab.name"
              class="absolute -left-[4px] top-1/2 h-4 w-[2.5px] -translate-y-1/2 rounded-r-[2px] bg-gradient-to-b from-accent-2 to-accent"
            />
            <component
              :is="tab.icon ?? Circle"
              class="h-[15px] w-[15px] shrink-0"
              :class="(tab.active ?? activeRouteName === tab.name) ? 'opacity-100' : 'opacity-70'"
            />
            <span class="w-full truncate text-center text-[10.5px] leading-[1.15]">
              {{ tab.shortLabel }}
            </span>
          </button>
          <RouterLink
            v-else
            :to="tab.path ?? '/'"
            :title="tab.title"
            :aria-label="tab.title"
            :aria-current="(tab.active ?? activeRouteName === tab.name) ? 'page' : undefined"
            class="relative flex w-full flex-col items-center justify-center gap-0.5 rounded-[7px] px-0.5 py-1.5 text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
            :class="{
              'bg-accent-soft font-semibold text-accent hover:bg-accent-soft hover:text-accent':
                tab.active ?? activeRouteName === tab.name,
            }"
          >
            <span
              v-if="tab.active ?? activeRouteName === tab.name"
              class="absolute -left-[4px] top-1/2 h-4 w-[2.5px] -translate-y-1/2 rounded-r-[2px] bg-gradient-to-b from-accent-2 to-accent"
            />
            <component
              :is="tab.icon ?? Circle"
              class="h-[15px] w-[15px] shrink-0"
              :class="(tab.active ?? activeRouteName === tab.name) ? 'opacity-100' : 'opacity-70'"
            />
            <span class="w-full truncate text-center text-[10.5px] leading-[1.15]">
              {{ tab.shortLabel }}
            </span>
          </RouterLink>
        </template>
      </nav>
    </aside>
  </div>
</template>
