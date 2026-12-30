<script setup lang="ts">
// 主框架 — 对照原站 rail/topbar 结构与样式 (docs/reference/original.css)
import { computed, nextTick, onMounted, onUnmounted, ref, shallowRef, watch } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'
import { ArrowLeft, Bell, Filter } from 'lucide-vue-next'
import { filterMenuGroups, visibleMenuCount } from '@/menus'
import {
  nextRailToggleMode,
  readRailLayoutMode,
  writeRailLayoutMode,
  type RailLayoutMode,
} from '@/layouts/railCollapse'
import { resolveSubTabs } from '@/layouts/railLayout'
import DualRailNav from '@/components/DualRailNav.vue'
import FilterRail from '@/components/FilterRail.vue'
import { hasFilterRailContent, provideFilterRail } from '@/components/filterRailBridge'
import { provideDetailHeader, provideDetailRail } from '@/components/detailRailBridge'
import BellPop from '@/components/BellPop.vue'
import MenuSearch from '@/components/MenuSearch.vue'
import NotifyBadge from '@/components/NotifyBadge.vue'
import RailCollapseBtn from '@/components/RailCollapseBtn.vue'
import ToastHost from '@/components/ToastHost.vue'
import TopbarAccountMenu from '@/components/TopbarAccountMenu.vue'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideSubTabs } from '@/components/subTabsBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import Watermark from '@/components/Watermark.vue'
import { useAuthStore } from '@/stores/auth'
import { hasRoute } from '@/utils/routes'
import { layoutTabKey } from '@/utils/route-key'
import type { BellRow } from '@/biz/messages'
import { PT } from '@/permPoints'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

/** 顶栏铃铛浮层开合 (SRC App.vue:41,321,343)；取数与「最近 8 条」由组件自己按 biz 口径切，壳子只给整表 */
const bellOpen = ref(false)

/**
 * 消息数据层延迟引 (null = 还没引到, 铃铛按「无未读」画)。
 * 不能静态 import: router 静态引着本组件, 而 /login 也在这一份模块图里 —— src/data/* 各域是
 * 「模块 import 自发一次 bootstrap」的, 静态引一下就等于把整层的全量预取搬到未登录的登录页上,
 * 那一串 401 回包会把刚拿到的会话 Cookie 冲掉 (实测点登录后 /api/sysadmin/me 变 401、弹回登录页)。
 */
const feed = shallowRef<typeof import('@/data/messages') | null>(null)

/**
 * 供应商数据层同样是延迟引（同上一条的理由，契约 message.md §5-B9）。
 * 引它只为一个数：侧栏「供应商管理」后面的**数字气泡** = 有待商务确认变更单的档案家数
 * （U02 / 甲方口头①「必须进供应商主页看信息变更页签后的数字，太不明显」）。
 */
const supFeed = shallowRef<typeof import('@/data/suppliers') | null>(null)

function unread(): number {
  return feed.value?.unreadCount.value ?? 0
}

/**
 * 气泡数：只给持有 `supplier.edit` 的人看（能确认变更的那个人）。
 * 权限点从会话 `can` 读（U02 起 apiSession 接住 /sysadmin/me 的 role.can）；
 * **拿不到 can 的轨（mock、老会话、/me 回灌失败）一律放行** —— 真闸口在后端写闸，
 * 这一层只管「要不要给人看这个数字」。
 */
const supBadge = computed(() =>
  auth.hasPoint(PT['supplier.edit']) ? (supFeed.value?.pendingChangeSupplierCount() ?? 0) : 0)

/**
 * 侧边栏可见分组（U10 / 【权限闸口】L3，甲方 0925-01#1「加上权限的配置」要看得见效果）：
 * 无权访问的菜单项**不渲染**，整组空了连组标题一起收；管理员是 `['*']`、拿不到 menus 的轨全渲染。
 * 这一层只管「给不给人看」，**不给任何人预检**：按钮一律不灰化不隐藏（甲方 0923-3#4），
 * 越权动作照点、由后端 403 拦、页面回显后端那句人话（U07 先例）。
 */
const menuGroups = computed(() => filterMenuGroups(auth.account?.menus))

/** 脚注那句「可见 N 个模块」的真数（原来硬编码「全部」是明写的谎） */
const moduleCount = computed(() => visibleMenuCount(auth.account?.menus))

/** 三态布局偏好：expanded(278px) / rails(96px) / minimal(48px)，持久化并同步兼容旧 RAIL_COLLAPSED_KEY */
const layoutMode = ref<RailLayoutMode>(readRailLayoutMode())
const lastNonMinimalMode = ref<'expanded' | 'rails'>(
  layoutMode.value === 'rails' ? 'rails' : 'expanded',
)
const railCollapsed = computed(() => layoutMode.value === 'minimal')

function setLayoutMode(next: RailLayoutMode): void {
  if (next !== 'minimal') lastNonMinimalMode.value = next
  layoutMode.value = next
  writeRailLayoutMode(next)
}

function toggleRailCollapsed(): void {
  const { mode, lastNonMinimal } = nextRailToggleMode(layoutMode.value, lastNonMinimalMode.value)
  lastNonMinimalMode.value = lastNonMinimal
  layoutMode.value = mode
  writeRailLayoutMode(mode)
}

function collapseFilterRail(): void {
  setLayoutMode('rails')
}

function expandFilterRail(): void {
  setLayoutMode('expanded')
}

/** 当前路由的菜单键: 页签容器子页带 meta.menu (容器菜单名), 其余即 route.name */
const menuKey = computed(() => String(route.meta.menu ?? route.name ?? ''))
const routeName = computed(() => String(route.name ?? ''))

const subTabsCtx = provideSubTabs()
/** 第二条竖栏功能页签（优先页内注入，无则回落路由级；空数组不留空栏） */
const subTabs = computed(() => (subTabsCtx.items.value.length ? subTabsCtx.items.value : resolveSubTabs(routeName.value)))

const topbarCtx = provideTopbarActions()
const filterRailCtx = provideFilterRail()
const detailRailCtx = provideDetailRail()
const detailHeaderCtx = provideDetailHeader()
const filterRailHasContent = computed(() => hasFilterRailContent(filterRailCtx.config.value))
const showFilterRail = computed(() => filterRailHasContent.value && layoutMode.value === 'expanded')
const showTopbarFilterToggle = computed(() => filterRailHasContent.value && layoutMode.value !== 'expanded')

/** 第二竖栏有效页签与激活键：详情页动态注入优先，否则按中心容器路由解析 */
const effectiveSubTabs = computed(() => detailRailCtx.config.value?.items ?? subTabs.value)
const effectiveSubTabActive = computed(() => detailRailCtx.config.value?.activeKey ?? routeName.value)
function onSelectSubTab(key: string): void {
  detailRailCtx.config.value?.onSelect(key)
}

// 面包屑全段只读不可点；详情页通过独立返回按钮返回 detailHeader.backTo 或 meta.crumbTo 指向的列表页
const crumbListTo = computed(() => detailHeaderCtx.meta.value?.backTo ?? String(route.meta.crumbTo ?? ''))
const topbarTitle = computed(() => detailHeaderCtx.meta.value?.title ?? String(route.meta.title ?? ''))
const topbarBadges = computed(() => detailHeaderCtx.meta.value?.badges ?? [])
function goBack(): void {
  if (crumbListTo.value && crumbListTo.value !== route.path) {
    void router.push(crumbListTo.value)
  }
}

function logout(): void {
  auth.logout()
  router.push('/login')
}

/** 浮层里点一条：先算已读再跳它的处理页；没有 link 或认不出的（公告/死链）去消息中心。
 *  置读失败不挡跳转也不弹全局 toast（铃铛在每一页都挂着，为副产品打断人太吵）；列表刷新换水自愈。 */
function bellPick(m: BellRow): void {
  if (!m.read) void feed.value?.markRead(m.id).catch(() => undefined)
  const path = m.link && hasRoute(m.link) ? (m.link.startsWith('/') ? m.link : `/${m.link}`) : '/messages'
  void router.push(path)
}

// 铃铛在每一页都挂着，所以换水由壳子兜一次，不等人选进消息中心才发起（makeBoot 内部去重，不会多打一枪）。
// 演示种子只在 mock 轨播：API 轨的未读点要说的是后端真相，壳子提前播种子会把「后端一张空表」盖成「有货待办」。
onMounted(async () => {
  const m = await import('@/data/messages')
  feed.value = m
  void m.ensureMsgsBoot().then(() => {
    if (!m.MSG_API_ON) m.seedMsgsIfEmpty()
  })
  // 供应商域自己会换水 (模块 import 自发 + makeBoot 去重), 壳子只挂引用不重复打一枪
  supFeed.value = await import('@/data/suppliers')
  // 实时事件通道 (2026-11-15): 登录后的壳挂上 SSE, 收到通知静默换水两域 (messages/projects)。
  // 动态引同 feed 的理由 (登录页不能被数据层预取拖累); mock 轨真开与否由 realtime 自闸。
  void import('@/data/realtime').then((r) => r.ensureRealtime())
})

const mainEl = ref<HTMLElement | null>(null)
const scrollPositions = new Map<string, number>()
const stopScrollGuard = router.beforeEach((_to, from) => {
  if (mainEl.value) {
    scrollPositions.set(from.fullPath, mainEl.value.scrollTop)
  }
})
watch(
  () => route.fullPath,
  (fullPath) => {
    void nextTick(() => {
      if (mainEl.value) {
        mainEl.value.scrollTop = scrollPositions.get(fullPath) ?? 0
      }
    })
  },
)

// 卸载即停连 (登出/换壳): 不停会带着失效 Cookie 被 EventSource 一直重连打 401
onUnmounted(() => {
  stopScrollGuard()
  void import('@/data/realtime').then((r) => r.stopRealtime())
})
</script>

<template>
  <div class="flex min-h-screen">
    <DualRailNav
      :menu-groups="menuGroups"
      :active-menu-key="menuKey"
      :active-route-name="effectiveSubTabActive"
      :sub-tabs="effectiveSubTabs"
      :secondary-collapsed="railCollapsed"
      :unread-count="unread()"
      :sup-badge="supBadge"
      :account-name="auth.account?.name"
      :module-count="moduleCount"
      @select-sub-tab="onSelectSubTab"
    />

    <FilterRail
      v-if="showFilterRail && filterRailCtx.config.value"
      :config="filterRailCtx.config.value"
      @collapse="collapseFilterRail"
    />

    <div class="flex min-w-0 flex-1 flex-col">
      <header
        class="sticky top-0 z-30 flex h-topbar flex-nowrap items-center gap-[12px] whitespace-nowrap border-b border-line bg-page/88 px-[20px] backdrop-blur-md"
      >
        <RailCollapseBtn
          :rail-hidden="railCollapsed"
          @toggle="toggleRailCollapsed"
        />
        <button
          v-if="crumbListTo"
          type="button"
          class="icon-btn shrink-0"
          aria-label="返回"
          data-test="topbar-back-btn"
          @click="goBack"
        >
          <ArrowLeft class="h-4 w-4" />
        </button>
        <div
          class="flex min-w-0 flex-1 items-center gap-[7px] overflow-hidden text-[13px] text-ink-3"
          data-test="topbar-breadcrumb"
        >
          <template v-if="route.meta.group">
            <span class="shrink-0">{{ String(route.meta.group) }}</span>
            <span class="shrink-0 opacity-50">/</span>
          </template>
          <template v-if="route.meta.crumb">
            <span class="shrink-0">{{ String(route.meta.crumb) }}</span>
            <span class="shrink-0 opacity-50">/</span>
          </template>
          <b class="truncate font-semibold text-ink">{{ topbarTitle }}</b>
          <span
            v-for="b in topbarBadges"
            :key="b.label"
            :class="['badge shrink-0', b.tone]"
            data-test="topbar-status-badge"
          >{{ b.label }}</span>
        </div>
        <div class="ml-auto flex shrink-0 items-center gap-[10px]">
          <button
            v-if="showTopbarFilterToggle"
            type="button"
            data-test="topbar-filter-toggle"
            class="inline-flex h-[30px] shrink-0 items-center gap-1.5 rounded-[7px] border border-line bg-bg px-2.5 text-[12px] text-ink-2 transition-colors hover:border-accent hover:text-accent"
            @click="expandFilterRail"
          >
            <Filter class="h-3.5 w-3.5" />
            <span v-if="filterRailCtx.scopeLabel.value">{{ filterRailCtx.scopeLabel.value }}</span>
            <span v-else>筛选</span>
            <span
              v-if="filterRailCtx.activeCount.value > 0"
              class="rounded bg-accent-soft px-1 text-[11px] font-semibold text-accent"
            >{{ filterRailCtx.activeCount.value }}</span>
          </button>
          <TopbarActionsBar
            v-if="topbarCtx.actions.value.length"
            :actions="topbarCtx.actions.value"
          />
          <!-- 全局功能搜索 (2026-11-12): 吃已按权限过滤的 menuGroups, 与侧栏同口径;
               2026-11-07 撤掉的三枚装饰钮里那颗「搜索 ⌘K」是死按钮, 这枚是真的 -->
          <MenuSearch :groups="menuGroups" />
          <button
            class="icon-btn relative shrink-0"
            :aria-label="unread() ? `消息中心，${unread()} 条未读` : '消息中心'"
            data-test="bell-btn"
            @click.stop="bellOpen = !bellOpen"
          >
            <Bell />
            <NotifyBadge
              v-if="unread()"
              class="absolute right-[7px] top-[6px] border-[1.5px] border-bg"
            />
          </button>
          <TopbarAccountMenu
            v-if="auth.account"
            :account="auth.account"
            @logout="logout"
          />
        </div>
        <!-- 浮层挂在 header 上定位（header 是 sticky，天然当 absolute 的包含块） -->
        <BellPop
          v-if="bellOpen"
          :rows="feed?.MSGS ?? []"
          all-path="/messages"
          @close="bellOpen = false"
          @pick="bellPick"
        />
      </header>
      <!-- KeepAlive 全缓存(多标签刀的缓存语义保留, 页签栏 2026-11-04 裁撤), 键吃 layoutTabKey
           —— 中心容器按容器 path 单实例(内层子页键归 TabCenter), 平级列表按 name, 详情按 fullPath 每记录一实例 -->
      <main
        ref="mainEl"
        class="flex-1 px-[16px] pb-[20px] pt-[14px]"
      >
        <div class="w-full">
          <RouterView v-slot="{ Component, route: viewRoute }">
            <KeepAlive>
              <component
                :is="Component"
                :key="layoutTabKey(viewRoute)"
              />
            </KeepAlive>
          </RouterView>
        </div>
      </main>
    </div>
    <ToastHost />
    <!-- 全局水印: 登录人姓名+账号+实时秒钟平铺盖整页, 守护防删改 (feature/web-watermark) -->
    <Watermark
      :name="auth.account?.name"
      :account="auth.account?.user"
    />
  </div>
</template>
