<script setup lang="ts">
// 基地门户主布局壳（ADR 0031）：
// 1. 左侧单栏层级侧边栏（三大分组按角色权限动态裁剪，OA 湖蓝主色）
// 2. 顶部栏（基地切换器：总部兼管可切、单基地锁死；全局动作槽；账号菜单与登出）
// 3. 主区（子路由视图可内嵌左侧可收起 FilterRail，取消页内悬浮/吸顶筛选条）
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Building2, ChevronDown, Lock, LogOut, PanelLeftClose, PanelLeftOpen, RefreshCw } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/auth'
import {
  activeBaseId,
  canSwitchPortalBase,
  portalContext,
  portalContextError,
  resetPortalContext,
  switchActiveBase,
} from '../context'
import { BASE_PORTAL_ROLE_LABELS, filterNavGroupsByRole, findNavItem } from '../nav'
import OaSelect from '@/components/OaSelect.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const sidebarCollapsed = ref(false)
const collapsedGroups = ref<Record<string, boolean>>({})
const switchError = ref('')
const baseSelectKey = ref(0)

const portalRole = computed(() => portalContext.value?.portalRole ?? 'employee')
const roleLabel = computed(() => BASE_PORTAL_ROLE_LABELS[portalRole.value])
const visibleGroups = computed(() => filterNavGroupsByRole(portalRole.value))
const canSwitch = computed(() => canSwitchPortalBase(portalContext.value))
const bases = computed(() => portalContext.value?.bases ?? [])
const currentBase = computed(() => bases.value.find((b) => b.id === activeBaseId.value) ?? null)

const currentNavKey = computed(() => String(route.meta.navKey ?? ''))
const currentNavItem = computed(() => findNavItem(currentNavKey.value))
const currentGroupLabel = computed(() => {
  const key = currentNavItem.value?.groupKey
  return visibleGroups.value.find((g) => g.key === key)?.label ?? '基地门户'
})

function toggleGroup(groupKey: string): void {
  collapsedGroups.value[groupKey] = !collapsedGroups.value[groupKey]
}

function goNav(path: string): void {
  if (route.path !== path) void router.push(path)
}

async function onChangeBase(targetId: string): Promise<void> {
  switchError.value = ''
  if (!targetId || targetId === activeBaseId.value) {
    if (!targetId) baseSelectKey.value += 1
    return
  }
  try {
    await switchActiveBase(targetId)
  } catch (err) {
    switchError.value = err instanceof Error ? err.message : '切换基地失败'
    baseSelectKey.value += 1
  }
}

function onRefreshPage(): void {
  window.dispatchEvent(new CustomEvent('base-portal:refresh'))
}

function onLogout(): void {
  resetPortalContext()
  auth.logout()
  void router.push('/login')
}
</script>

<template>
  <div class="flex h-screen overflow-hidden bg-page text-ink">
    <!-- 单栏层级侧边栏 -->
    <aside
      class="flex h-full shrink-0 flex-col border-r border-line bg-bg transition-[width] duration-150"
      :class="sidebarCollapsed ? 'w-[56px] items-center px-1.5 py-2.5' : 'w-[204px] px-2 py-2.5'"
    >
      <div class="mb-2.5 flex h-9 items-center gap-2 px-1.5">
        <div
          class="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-accent text-[13px] font-bold text-on-accent"
        >
          基
        </div>
        <div
          v-if="!sidebarCollapsed"
          class="min-w-0"
        >
          <div class="truncate text-[14px] font-bold leading-tight text-ink">
            基地门户
          </div>
          <div class="truncate text-[10px] text-ink-3">
            嘉创科技 OA
          </div>
        </div>
      </div>

      <nav class="flex flex-1 flex-col gap-0.5 overflow-y-auto">
        <div
          v-for="group in visibleGroups"
          :key="group.key"
          class="mt-1"
        >
          <button
            v-if="!sidebarCollapsed"
            type="button"
            class="flex w-full items-center justify-between rounded-[7px] px-2 py-1.5 text-[12px] font-semibold text-ink-3 hover:bg-panel-2 hover:text-ink"
            @click="toggleGroup(group.key)"
          >
            <span>{{ group.label }}</span>
            <ChevronDown
              class="h-3.5 w-3.5 transition-transform"
              :class="collapsedGroups[group.key] ? '-rotate-90' : ''"
            />
          </button>

          <div
            v-show="sidebarCollapsed || !collapsedGroups[group.key]"
            class="flex flex-col gap-0.5"
          >
            <button
              v-for="item in group.items"
              :key="item.key"
              type="button"
              class="flex w-full items-center rounded-[7px] px-2.5 py-1.5 text-left text-[12.5px] transition-colors"
              :class="[
                currentNavKey === item.key
                  ? 'bg-accent-soft font-semibold text-accent'
                  : 'text-ink-2 hover:bg-panel-2 hover:text-ink',
                sidebarCollapsed ? 'justify-center px-1' : 'justify-between',
              ]"
              :title="sidebarCollapsed ? item.label : undefined"
              @click="goNav(item.path)"
            >
              <span
                v-if="!sidebarCollapsed"
                class="truncate"
              >{{ item.label }}</span>
              <span
                v-else
                class="text-[11px] font-semibold"
              >{{ item.label.slice(0, 1) }}</span>
            </button>
          </div>
        </div>
      </nav>

      <div class="mt-2 border-t border-line pt-2 text-[11px] text-ink-3">
        <div
          v-if="!sidebarCollapsed"
          class="flex items-center justify-between px-1.5"
        >
          <span>{{ roleLabel }}</span>
          <span class="font-mono text-[10px]">zone=2</span>
        </div>
      </div>
    </aside>

    <!-- 右侧主列 -->
    <div class="flex min-w-0 flex-1 flex-col overflow-hidden">
      <!-- 顶栏：仅放基地切换器与全局操作 -->
      <header
        class="flex h-[60px] shrink-0 items-center justify-between gap-3 border-b border-line bg-bg/90 px-4 backdrop-blur"
      >
        <div class="flex min-w-0 items-center gap-2.5">
          <button
            type="button"
            class="flex h-8 w-8 items-center justify-center rounded-lg border border-line bg-bg text-ink-2 hover:bg-panel-2 hover:text-ink"
            :title="sidebarCollapsed ? '展开菜单栏' : '收起菜单栏'"
            @click="sidebarCollapsed = !sidebarCollapsed"
          >
            <PanelLeftOpen
              v-if="sidebarCollapsed"
              class="h-4 w-4"
            />
            <PanelLeftClose
              v-else
              class="h-4 w-4"
            />
          </button>

          <div class="flex items-center gap-1.5 truncate text-[13px] text-ink-3">
            <span>{{ currentGroupLabel }}</span>
            <span>/</span>
            <b class="font-semibold text-ink">{{ currentNavItem?.label ?? '首页' }}</b>
          </div>
        </div>

        <div class="flex shrink-0 items-center gap-2.5">
          <!-- 基地切换器：总部兼管可切换，单基地锁死 -->
          <div
            v-if="canSwitch"
            class="flex items-center gap-1.5"
          >
            <Building2 class="h-3.5 w-3.5 shrink-0 text-accent" />
            <OaSelect
              :key="baseSelectKey"
              :model-value="activeBaseId"
              size="md"
              class="bp-base-select"
              :options="bases.map((b) => ({ v: b.id, t: b.baseName }))"
              placeholder="切换基地"
              aria-label="切换基地"
              @update:model-value="(v) => { void onChangeBase(v) }"
            />
          </div>
          <div
            v-else
            class="flex h-8 items-center gap-1.5 rounded-lg border border-line bg-panel-2 px-2.5 text-[12.5px] text-ink-2"
            title="当前账号数据域已锁定所属基地"
          >
            <Lock class="h-3.5 w-3.5 text-ink-3" />
            <span>{{ currentBase?.baseName || '未绑定基地' }}</span>
          </div>

          <span
            v-if="switchError"
            class="text-[11.5px] text-down"
          >{{ switchError }}</span>

          <!-- 全局动作槽 -->
          <div
            id="bp-topbar-page-actions"
            class="flex items-center gap-2"
          />
          <button
            type="button"
            class="flex h-8 items-center gap-1 rounded-lg border border-line-2 bg-bg px-2.5 text-[12px] text-ink hover:bg-panel-2"
            @click="onRefreshPage"
          >
            <RefreshCw class="h-3.5 w-3.5" />
            <span>刷新</span>
          </button>

          <div class="h-5 w-px bg-line" />

          <!-- 账号信息与退出 -->
          <div class="flex items-center gap-2">
            <div class="text-right leading-tight">
              <div class="text-[12px] font-semibold text-ink">
                {{ auth.account?.name || '员工' }}
              </div>
              <div class="text-[10.5px] text-accent">
                {{ roleLabel }}
              </div>
            </div>
            <button
              type="button"
              class="flex h-8 w-8 items-center justify-center rounded-lg border border-line bg-bg text-ink-2 hover:bg-down-soft hover:text-down"
              title="退出登录"
              @click="onLogout"
            >
              <LogOut class="h-3.5 w-3.5" />
            </button>
          </div>
        </div>
      </header>

      <div
        v-if="portalContextError"
        class="border-b border-down/30 bg-down-soft px-4 py-2 text-[12.5px] text-down"
      >
        {{ portalContextError }}
      </div>

      <!-- 主内容区（内部页面可自带左侧 FilterRail） -->
      <main class="flex min-h-0 flex-1 overflow-hidden">
        <router-view />
      </main>
    </div>
  </div>
</template>

<style scoped>
/* 基地切换必须始终有值，去掉 OaSelect 的清空钮 */
.bp-base-select :deep(.oas-x) {
  display: none;
}
</style>
