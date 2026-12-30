<script setup lang="ts">
// 主框架 — 对照原站 rail/topbar 结构与样式 (docs/reference/original.css)
import { computed, onMounted, onUnmounted, ref, shallowRef, watch } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { Bell, ChevronDown, LogOut } from 'lucide-vue-next'
import { filterMenuGroups, visibleMenuCount, type MenuGroup, type MenuItem } from '@/menus'
import { groupOpen, readRailCollapsed, readRailSaved, writeRailCollapsed, writeRailSaved, type RailSaved } from '@/layouts/railCollapse'
import BellPop from '@/components/BellPop.vue'
import MenuSearch from '@/components/MenuSearch.vue'
import NotifyBadge from '@/components/NotifyBadge.vue'
import RailCollapseBtn from '@/components/RailCollapseBtn.vue'
import ToastHost from '@/components/ToastHost.vue'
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

/**
 * 分组折叠（F150 / 甲方 0923-2#7）：口径在 railCollapse.groupOpen —— 主业务默认展开、
 * 其余默认折叠、当前页所在组总是展开；人手 toggle 的记 localStorage（键带本仓域前缀）。
 */
const railSaved = ref<RailSaved>(readRailSaved())

/** 整栏收起/展开（2026-12-29 UI 优化: 完全收起 0px，状态持久化） */
const railCollapsed = ref<boolean>(readRailCollapsed())

function toggleRailCollapsed(): void {
  railCollapsed.value = !railCollapsed.value
  writeRailCollapsed(railCollapsed.value)
}

/** 当前路由的菜单键: 页签容器子页带 meta.menu (容器菜单名), 其余即 route.name */
const menuKey = computed(() => String(route.meta.menu ?? route.name ?? ''))

/** 当前页所在分组名（与 RouterLink 选中态同口径 menuKey），没有命中的页面（登录跳转瞬间）为空串 */
const activeGroup = computed(
  () => menuGroups.value.find(g =>
    g.items.some(m => menuKey.value === m.name)
    || (g.children ?? []).some(c => c.items.some(m => menuKey.value === m.name)))?.title ?? '')

const isOpen = (title: string): boolean => groupOpen(title, {
  saved: railSaved.value,
  groups: menuGroups.value.map(x => x.title),
})

function toggleGroup(title: string): void {
  railSaved.value = { ...railSaved.value, [title]: !isOpen(title) }
  writeRailSaved(railSaved.value)
}

// 面包屑可点 (2026-11-07 体验统一刀): 组名 → 该组第一个可见菜单页 (权限内; 无权组照旧是死文案);
// crumb → 详情路由 meta.crumbTo 点名的列表页 (未点名不渲染点击态)。标题级不点 —— 详情页自带返回链。
const crumbGroupTo = computed(() => {
  const g = menuGroups.value.find((x) => x.title === String(route.meta.group ?? ''))
  return g?.items[0]?.path ?? g?.children?.[0]?.items[0]?.path ?? ''
})
const crumbListTo = computed(() => String(route.meta.crumbTo ?? ''))
function goCrumb(path: string): void {
  if (path && path !== route.path) void router.push(path)
}

// 跳到哪组自动展开哪组(2026-11-04 railCollapse 放开「当前组强制展开」后的兜底):
// 从消息/面包屑跳进折叠组的页面, 左边要看得见自己在哪; 手动收起当前组不触发
// (activeGroup 没变), 收了就保持收着 —— 这正是放开要的效果。
watch(activeGroup, (title) => {
  if (!title || isOpen(title)) return
  railSaved.value = { ...railSaved.value, [title]: true }
  writeRailSaved(railSaved.value)
})

/** 侧栏行: 二级分组标题 / 菜单项混排 (人事域二级树); 一级组折叠时整块收起 */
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

/** 消息中心的菜单键 (未读红点挂这一行) */
const MSG_MENU = 'messages'

/** 分组收起时红点上移到分组标题: 「消息中心」所在组默认收起, 只挂菜单行等于看不见 */
function groupHoldsUnread(group: MenuGroup): boolean {
  return unread() > 0 && railEntries(group).some((e) => e.menu?.name === MSG_MENU)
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

// 卸载即停连 (登出/换壳): 不停会带着失效 Cookie 被 EventSource 一直重连打 401
onUnmounted(() => {
  void import('@/data/realtime').then((r) => r.stopRealtime())
})
</script>

<template>
  <div class="flex min-h-screen">
    <aside
      v-show="!railCollapsed"
      class="sticky top-0 flex h-screen w-rail shrink-0 flex-col overflow-y-auto border-r border-line bg-bg px-[14px] pb-[26px] pt-5"
    >
      <div class="flex items-center gap-[10px] px-2 pb-5">
        <img
          src="/logo-mark.png"
          alt="嘉创科技"
          class="h-[30px] w-8 object-contain"
        >
        <div>
          <div class="text-[15px] font-bold leading-[1.2] tracking-[-.01em] text-ink">
            嘉创 OA
          </div>
          <div class="text-[10.5px] uppercase tracking-[.06em] text-ink-3">
            Gatron Data
          </div>
        </div>
      </div>
      <nav class="flex-1">
        <div
          v-for="group in menuGroups"
          :key="group.title"
          role="group"
          :aria-label="group.title"
        >
          <button
            type="button"
            class="mt-[14px] flex w-full cursor-pointer items-center justify-between border-0 bg-transparent p-0 text-left text-[13px] font-medium tracking-[.2px] text-ink-2 transition-colors hover:text-ink"
            :class="isOpen(group.title) ? 'mb-[6px]' : 'pb-[4px]'"
            :aria-expanded="isOpen(group.title)"
            data-test="rail-group-toggle"
            @click="toggleGroup(group.title)"
          >
            <span class="flex items-center gap-[6px]">
              <span>{{ group.title }}</span>
              <NotifyBadge
                v-if="!isOpen(group.title) && groupHoldsUnread(group)"
                aria-label="有未读消息"
                data-test="group-dot"
              />
            </span>
            <ChevronDown
              class="h-3 w-3 shrink-0 opacity-70 transition-transform duration-150"
              :class="{ '-rotate-90': !isOpen(group.title) }"
            />
          </button>
          <template v-if="isOpen(group.title)">
            <template
              v-for="entry in railEntries(group)"
              :key="entry.key"
            >
              <div
                v-if="entry.label"
                class="mb-[2px] mt-[10px] px-[10px] text-[12px] tracking-[.3px] text-ink-3/80"
              >
                {{ entry.label }}
              </div>
              <RouterLink
                v-else-if="entry.menu"
                :to="entry.menu.path"
                class="relative flex h-[38px] items-center gap-[10px] rounded-sm px-[10px] text-[13.5px] text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
                :class="{
                  'bg-accent-soft font-semibold text-accent hover:bg-accent-soft hover:text-accent':
                    menuKey === entry.menu.name,
                }"
              >
                <span
                  v-if="menuKey === entry.menu.name"
                  class="absolute -left-[14px] top-1/2 h-4 w-[3px] -translate-y-1/2 rounded-r-[3px] bg-gradient-to-b from-accent-2 to-accent"
                />
                <component
                  :is="entry.menu.icon"
                  class="h-[17px] w-[17px] shrink-0 opacity-75"
                />
                <span class="whitespace-nowrap">{{ entry.menu.title }}</span>
                <!-- U02 / 甲方口头①: 有待商务确认变更单的档案家数（气泡只给持有 supplier.edit 的人画） -->
                <NotifyBadge
                  v-if="entry.menu.name === 'suppliers' && supBadge"
                  class="ml-auto"
                  :count="supBadge"
                  :aria-label="`${supBadge} 家供应商的信息变更等你确认`"
                  data-test="sup-badge"
                />
                <NotifyBadge
                  v-else-if="entry.menu.name === MSG_MENU && unread()"
                  class="ml-auto"
                  aria-label="有未读消息"
                  data-test="msg-dot"
                />
              </RouterLink>
            </template>
          </template>
        </div>
      </nav>
      <div
        class="mt-auto border-t border-line pt-[14px] text-[12px] leading-[1.8] text-ink-3"
        data-test="visible-modules"
      >
        {{ auth.account?.name }} · 可见 {{ moduleCount }} 个模块
      </div>
    </aside>

    <div class="flex min-w-0 flex-1 flex-col">
      <header
        class="sticky top-0 z-30 flex h-topbar items-center gap-[14px] border-b border-line bg-page/88 px-[26px] backdrop-blur-md"
      >
        <RailCollapseBtn
          :rail-hidden="railCollapsed"
          @toggle="toggleRailCollapsed"
        />
        <div class="flex min-w-0 items-center gap-[7px] text-[13px] text-ink-3">
          <template v-if="route.meta.group">
            <span
              :class="crumbGroupTo && 'cursor-pointer transition-colors hover:text-accent'"
              @click="goCrumb(crumbGroupTo)"
            >{{ String(route.meta.group) }}</span>
            <span class="opacity-50">/</span>
          </template>
          <template v-if="route.meta.crumb">
            <span
              :class="crumbListTo && 'cursor-pointer transition-colors hover:text-accent'"
              @click="goCrumb(crumbListTo)"
            >{{ String(route.meta.crumb) }}</span>
            <span class="opacity-50">/</span>
          </template>
          <b class="truncate font-semibold text-ink">{{ String(route.meta.title ?? '') }}</b>
        </div>
        <div class="ml-auto flex items-center gap-[10px]">
          <!-- 全局功能搜索 (2026-11-12): 吃已按权限过滤的 menuGroups, 与侧栏同口径;
               2026-11-07 撤掉的三枚装饰钮里那颗「搜索 ⌘K」是死按钮, 这枚是真的 -->
          <MenuSearch :groups="menuGroups" />
          <button
            class="icon-btn relative"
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
          <div
            v-if="auth.account"
            class="flex items-center gap-2 rounded-[10px] border border-line bg-bg py-1 pl-3 shadow-card"
          >
            <div class="text-right leading-tight">
              <div class="text-[12px] font-semibold text-ink">
                {{ auth.account.name }}
              </div>
              <div class="text-[10.5px] text-ink-3">
                {{ auth.account.role }}
              </div>
            </div>
            <div
              class="grid h-[34px] w-[34px] place-items-center rounded-[30%] bg-gradient-to-br from-accent-2 to-accent text-[12.5px] font-semibold text-white"
            >
              {{ auth.account.name.slice(0, 1) }}
            </div>
          </div>
          <button
            class="icon-btn rounded-full"
            aria-label="退出登录"
            @click="logout"
          >
            <LogOut />
          </button>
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
      <main class="flex-1 px-[16px] pb-[20px] pt-[14px]">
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
