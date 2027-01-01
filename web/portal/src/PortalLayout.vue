<script setup lang="ts">
// 门户主框架 — 对照 docs/shots/sync/sync-ref-portal-messages.png: 侧边栏品牌 + 分组导航 + 底部供应商名/编号
// 顶栏铃铛与主站共用 src/components/BellPop.vue (SRC PortalShell.vue:105 挂的是同一个组件)
// 可见性 (F141, SRC PortalShell.vue): 导航灰项+锁图标+title 写明原因、待完善钉在资料页 (守卫管)、
// 壳上两条状态横幅 (受限/待完善, 挂壳上因他点到哪页都得先解决这件事)、rail-foot 与用户 chip 显公司名
// —— 一家供应商可有多个账号, 这几个人看到的是同一批单据, 不写明是哪家出了事说不清。
import { computed, onMounted, onUnmounted, ref } from 'vue'
import type { Component } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { Bell, BookOpen, FolderOpen, Info, LayoutGrid, Lock, LogOut, ReceiptText, TriangleAlert } from 'lucide-vue-next'
import BellPop from '@/components/BellPop.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import NotifyBadge from '@/components/NotifyBadge.vue'
import RailCollapseBtn from '@/components/RailCollapseBtn.vue'
import ToastHost from '@/components/ToastHost.vue'
import Watermark from '@/components/Watermark.vue'
import type { BellRow } from '@/biz/messages'
import { portalBlockedText, portalNav, portalNavOn, portalState } from '@/biz/portal'
import { PORTAL_RAIL_COLLAPSED_KEY, readRailCollapsed, writeRailCollapsed } from '@/layouts/railCollapse'
import { SUPPLIERS, ensureSuppliersBoot } from '@/data/suppliers'
import { clearSession, loadSession } from './session'
import { MSGS, ensureMsgsBoot, markRead, unreadCount } from '@/data/messages'
import { ensureRealtime, stopRealtime } from '@/data/realtime'

const route = useRoute()
const router = useRouter()
const session = computed(() => loadSession())
/** 未读数: data 层已是 computed (MSGS 变更自动跟随), 直接交出给模板解包 */
const unread = unreadCount
const bellOpen = ref(false)
/** 门户侧边栏整栏收起/展开（独立键持久化，与主站共用工具模块） */
const railCollapsed = ref<boolean>(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY))

function toggleRailCollapsed(): void {
  railCollapsed.value = !railCollapsed.value
  writeRailCollapsed(railCollapsed.value, PORTAL_RAIL_COLLAPSED_KEY)
}

/** 登录档的供应商主档: rail-foot / 用户 chip 的公司名与受限、待完善判定都从这行来 */
const sup = computed(() => SUPPLIERS.find((s) => s.id === session.value?.sid) ?? null)
const state = computed(() => portalState(sup.value))
const groups = computed(() => portalNav(state.value))
const blockedText = computed(() => (sup.value ? portalBlockedText(sup.value) : ''))

/** 浮层里点一条：先算已读再跳它那条消息的门户内页 (后端路由行直出 /portal/* 绝对路径) */
async function bellPick(m: BellRow): Promise<void> {
  try {
    await markRead(m.id)
  } catch {
    // 置读失败不挡跳转, 下次换水仍按未读显示
  }
  const link = m.link.startsWith('/portal') ? m.link
    : m.link.includes('settle') ? '/portal/settle' : '/portal/messages'
  void router.push(link)
}

// 图标按 path 映射 (PORTAL_NAV 口径单源不带组件, biz 层不引 vue 依赖)
const ICONS: Record<string, Component> = {
  '/portal': LayoutGrid,
  '/portal/messages': Bell,
  '/portal/projects': FolderOpen,
  '/portal/settle': ReceiptText,
  '/portal/profile': BookOpen,
}

// API 轨: 换水后 SUPPLIERS 原位落库, sup/state/groups 响应式跟随 (mock 轨直连无感)
// 实时事件通道 (2026-11-15): 门户自建一条 SSE (与主站各一条, 共享同一份 data 层);
// 本布局已静态引数据层, realtime 同静态引 —— 收到通知静默换水, 不打断在填的表单
onMounted(() => {
  void ensureSuppliersBoot()
  void ensureMsgsBoot()
  ensureRealtime()
})

// 卸载即停连 (登出回登录页时): 不停会带着失效会话一直被 EventSource 重连打 401
onUnmounted(() => {
  stopRealtime()
})

function logout(): void {
  clearSession()
  router.push('/login')
}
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
          <div class="text-[14.5px] font-bold leading-[1.2] tracking-[-.01em] text-ink">
            供应商门户
          </div>
          <div class="text-[10.5px] uppercase tracking-[.06em] text-ink-3">
            Gatron Partner
          </div>
        </div>
      </div>
      <nav class="flex-1">
        <div
          v-for="group in groups"
          :key="group.label"
          class="mb-1"
        >
          <div class="px-[10px] pb-1 pt-3 text-[11px] font-medium tracking-[.04em] text-ink-3">
            {{ group.label }}
          </div>
          <template
            v-for="item in group.items"
            :key="item.path"
          >
            <!-- 不开的也照样列出来: 灰掉+锁图标+title 写明原因 (点了会被守卫弹回去的入口不能留成可点的) -->
            <span
              v-if="item.off"
              class="relative mb-1 flex h-[38px] cursor-not-allowed items-center gap-[10px] rounded-sm px-[10px] text-[13.5px] text-ink-2 opacity-50"
              :title="item.off"
              aria-disabled="true"
              :data-test="`nav-off-${item.path}`"
            >
              <component
                :is="ICONS[item.path]"
                class="h-[17px] w-[17px] shrink-0 opacity-75"
              />
              <span class="whitespace-nowrap">{{ item.title }}</span>
              <Lock class="ml-auto h-[13px] w-[13px] shrink-0" />
            </span>
            <RouterLink
              v-else
              :to="item.path"
              class="relative mb-1 flex h-[38px] items-center gap-[10px] rounded-sm px-[10px] text-[13.5px] text-ink-2 transition-colors hover:bg-panel-2 hover:text-ink"
              :class="{
                'bg-accent-soft font-semibold text-accent hover:bg-accent-soft hover:text-accent':
                  portalNavOn(item, route.path),
              }"
            >
              <span
                v-if="portalNavOn(item, route.path)"
                class="absolute -left-[14px] top-1/2 h-4 w-[3px] -translate-y-1/2 rounded-r-[3px] bg-gradient-to-b from-accent-2 to-accent"
              />
              <component
                :is="ICONS[item.path]"
                class="h-[17px] w-[17px] shrink-0 opacity-75"
              />
              <span class="whitespace-nowrap">{{ item.title }}</span>
            </RouterLink>
          </template>
        </div>
      </nav>
      <div class="mt-auto border-t border-line pt-[14px] text-[12px] leading-[1.8] text-ink-3">
        {{ sup?.name || session?.sid || '—' }} · 编号 {{ session?.sid || '—' }}
      </div>
    </aside>

    <div class="flex min-w-0 flex-1 flex-col">
      <header class="sticky top-0 z-[var(--z-chrome)] flex h-topbar items-center gap-[14px] border-b border-line bg-page/88 px-[26px] backdrop-blur-md">
        <RailCollapseBtn
          :rail-hidden="railCollapsed"
          @toggle="toggleRailCollapsed"
        />
        <div class="flex min-w-0 items-center gap-[7px] text-[13px] text-ink-3">
          <span>供应商门户</span>
          <span class="opacity-50">/</span>
          <b class="truncate font-semibold text-ink">{{ String(route.meta.title ?? '') }}</b>
        </div>
        <div class="ml-auto flex items-center gap-[10px]">
          <button
            class="icon-btn relative"
            :aria-label="unread ? `消息，${unread} 条未读` : '消息'"
            data-test="bell-btn"
            @click.stop="bellOpen = !bellOpen"
          >
            <Bell />
            <NotifyBadge
              v-if="unread"
              class="absolute right-[7px] top-[6px] border-[1.5px] border-bg"
            />
          </button>
          <div
            v-if="session"
            class="flex items-center gap-2 rounded-[10px] border border-line bg-bg py-1 pl-3 shadow-card"
          >
            <div class="text-right leading-tight">
              <div class="max-w-[220px] truncate text-[12px] font-semibold text-ink">
                {{ session.name }}
              </div>
              <div class="max-w-[220px] truncate text-[10.5px] text-ink-3">
                {{ sup?.name || '供应商' }}
              </div>
            </div>
            <div class="grid h-[34px] w-[34px] place-items-center rounded-full bg-gradient-to-br from-accent-2 to-accent text-[12.5px] font-semibold text-white">
              {{ session.name.slice(0, 1) }}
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
        <BellPop
          v-if="bellOpen"
          :rows="MSGS"
          all-path="/portal/messages"
          @close="bellOpen = false"
          @pick="bellPick"
        />
      </header>
      <main class="flex-1 px-[16px] pb-[20px] pt-[14px]">
        <div class="w-full">
          <!-- 状态横幅挂在壳上而不是某一页: 他不管点到哪, 都得先解决这件事 (SRC PortalShell.vue:111-124)。
               受限是降级不是踢出: 不能被添加进新项目、不能发起新的结算, 但在途的单照常走完
               (把在途单也停了, 走到「待供应商确认」的单永远卡住)。文案对齐实际受限范围 (B4, 原「暂停我的项目」系 SRC 遗留)。 -->
          <div
            v-if="state.blocked"
            class="mb-[14px] flex gap-[10px] rounded-[10px] border border-warn/30 bg-warn-soft px-[18px] py-2.5 text-[12.5px] leading-[1.7] text-warn"
            data-test="portal-banner-blocked"
          >
            <TriangleAlert class="mt-[2px] h-4 w-4 shrink-0" />
            <div>
              <b class="font-semibold">账号已受限</b>：{{ blockedText }}。
              <div class="mt-0.5">
                受限期间<b class="font-semibold">不能被添加进新项目、不能发起新的结算申请</b>（已在途的结算照常走完 ——
                确认结算单、上传盖章件与发票不受影响）；
                在「我的资料」里上传续期材料、提交变更申请即可恢复。
              </div>
            </div>
          </div>
          <div
            v-else-if="state.pending"
            class="mb-[14px] flex gap-[10px] rounded-[10px] border border-accent/25 bg-accent-soft px-[18px] py-2.5 text-[12.5px] leading-[1.7] text-accent"
            data-test="portal-banner-pending"
          >
            <Info class="mt-[2px] h-4 w-4 shrink-0" />
            <div>
              <b class="font-semibold">先完善你的资料</b>：我方确认之后，左边「我的项目」「结算与对账」才会开放。
              <div class="mt-0.5">
                填好下面的基础信息与资质材料提交，由我方确认 ——
                确认前你还不会被加进任何项目。
              </div>
            </div>
          </div>
          <!-- L24 换水失败显式化: suppliers 换水失败时 sup=null、上面两条状态横幅静默消失
               (受限了不知道受限是最危险的假空态), 警示条挂壳上 —— 他点到哪页都能看见并重试。 -->
          <DataLoadBanner
            tag="suppliers"
            :retry="() => void ensureSuppliersBoot()"
          />
          <RouterView />
        </div>
      </main>
    </div>
    <!-- 全局气泡宿主: 门户 toast() 只推进 stores/toast 的数组, 不挂这个组件就永不渲染 (主站 MainLayout 同款) -->
    <ToastHost />
    <!-- 全局水印: 门户登录人姓名+账号+实时秒钟 (主站 MainLayout 同款, feature/web-watermark) -->
    <Watermark
      :name="session?.name"
      :account="session?.user"
    />
  </div>
</template>
