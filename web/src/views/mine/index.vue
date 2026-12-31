<script setup lang="ts">
// 员工中心 /mine — 一级 5 签 / 审批签 2 个二级签 (2026-11-15 员工中心优化 刀1;
// 签清单与地址合法化单源 data/mineNav.ts; 工作汇报 2026-12-24 升个人中心一级菜单迁出本页)。
// 旧独立路由 /my-attendance /my-payslip /my-requests 已重定向到对应签 (router/index.ts)。
// 两级签都进地址栏 (?tab=&sub=), 刷新停在原处、链接可分享: 读 query 走 resolveMineNav 纯函数
// (逐行钉 tests/mine-nav-url.test.ts), 写回走 router.replace (不污染历史栈; 照 views/payroll 范式)。
// 切签不重挂: 面板经 <KeepAlive> + <component :is> 缓存 (原 v-if 链每次切签卸载重挂 → 面板
// onMounted 重拉 → 闪现), 同会话切走再切回不重复请求; 有二级签的签每个二级签各占一格缓存位。
import { computed, onMounted, shallowRef, watch, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Plus, RefreshCw } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import Tabs from '@/components/Tabs.vue'
import ApprovalApplyModal from '@/components/ApprovalApplyModal.vue'
import MyAiKeyPanel from '@/components/MyAiKeyPanel.vue'
import MyAssetPanel from '@/components/MyAssetPanel.vue'
import MyAttendance from '@/components/MyAttendancePanel.vue'
import MyPayslip from '@/components/MyPayslipPanel.vue'
import MyRequests from '@/components/MyRequestsPanel.vue'
import MyTodo from '@/components/MyTodoPanel.vue'
import { useSubTabs } from '@/components/subTabsBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import {
  DEFAULT_NAV, MINE_APPROVAL_SUBS, MINE_TABS, resolveMineNav,
  type MineApprovalSubKey, type MineSubKey, type MineSubTabDef, type MineTabKey,
} from '@/data/mineNav'
import { ASSET_ISSUE_FORM_TYPE, ASSET_LOAN_FORM_TYPE } from '@/data/approval'
import type { MyAiKeyHandle } from '@/components/MyAiKeyPanel.vue'
import type { MyAssetHandle } from '@/components/MyAssetPanel.vue'
import type { MyAttendanceHandle } from '@/components/MyAttendancePanel.vue'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'

/** 一级签行 (key/label 直传 PageTabs, 一级签不带角标) */
const TABS = MINE_TABS.map(({ key, label }) => ({ key, label }))
function mineShortLabel(key: MineTabKey): string {
  switch (key) {
    case 'approval': return '审批'
    case 'attendance': return '考勤'
    case 'payslip': return '工资'
    case 'asset': return '资产'
    case 'aikey': return '密钥'
  }
}
/** 一级签 → 二级签清单 (从签表单源派生; 无二级签的签是空数组) */
const SUBS_OF = Object.fromEntries(MINE_TABS.map((t) => [t.key, t.subs])) as Record<MineTabKey, readonly MineSubTabDef[]>
/** 审批签二级签行词面 (Tabs 吃 string[]) */
const SUB_TITLES = MINE_APPROVAL_SUBS.map((s) => s.label)

/** 本页路由名: 写回地址栏/跟随地址只在停在本页时做 (被 KeepAlive 缓存期间别往别页 query 上写 tab) */
const ROUTE_NAME = 'mine'

/**
 * 一级签 → 面板 (审批签无单一面板, 按二级签查 APPROVAL_PANELS)
 */
const PANELS: Record<Exclude<MineTabKey, 'approval'>, Component> = {
  attendance: MyAttendance,
  payslip: MyPayslip,
  asset: MyAssetPanel,
  aikey: MyAiKeyPanel,
}

/** 审批签二级签 → 面板 (待我审批 / 我发起的) */
const APPROVAL_PANELS: Record<MineApprovalSubKey, Component> = { todo: MyTodo, mine: MyRequests }

/** 某一级签的可见二级签 (全员统计签已随 D21 下线, 工作汇报只剩我的/我收到的两签)
 *  : 权限过滤只在视图层做, resolveMineNav 纯函数不碰权限 */
function visibleSubsOf(key: MineTabKey): MineSubTabDef[] {
  return [...SUBS_OF[key]]
}
/** 当前一级签的可见二级签 (二级签行与权限回落都吃它) */
const visibleSubs = computed(() => visibleSubsOf(tab.value))

/** 一级签的生效二级签: 值在该签可见清单里就用它, 否则落第一个可见二级签 (无二级签的签 → 空串) */
function settleSub(key: MineTabKey, want: MineSubKey | ''): MineSubKey | '' {
  const subs = visibleSubsOf(key)
  return subs.some((s) => s.key === want) ? want : (subs[0]?.key ?? '')
}

const route = useRoute()
const router = useRouter()

/** 启动落点 = 地址 ?tab=&sub= 合法化 + 权限回落 (非法值回默认/首个可见签, 不白屏) */
const boot = resolveMineNav(route.query)
const tab = shallowRef<MineTabKey>(boot.tab)
const sub = shallowRef<MineSubKey | ''>(settleSub(boot.tab, boot.sub))
/** 无二级签的签一律视为无二级签 (地址里遗留的 sub 不跟着漂) */
const subKey = computed<MineSubKey>(() => (sub.value === '' ? DEFAULT_NAV.sub : sub.value))

/** 生效面板与缓存键: 有二级签的签每个二级签一格缓存位, 其余一级签一格 */
const activePanel = computed<Component>(() =>
  tab.value === 'approval' ? APPROVAL_PANELS[subKey.value as MineApprovalSubKey] : PANELS[tab.value])
const activeKey = computed<string>(() =>
  (SUBS_OF[tab.value].length ? `${tab.value}:${subKey.value}` : tab.value))

/** 首挂前不写地址栏: 免得把用户手打/分享进来的地址抹平 (只归一化切换后的键) */
let navSynced = false

/** 生效签写回地址栏 (显式写值: 分享出去直接可读; 无二级签的签抹掉遗留 sub); 别的 query 参数照留 */
watch([tab, sub], ([t, s]) => {
  if (!navSynced || route.name !== ROUTE_NAME) return
  const curTab = String(route.query.tab ?? '')
  const curSub = String(route.query.sub ?? '')
  if (curTab === t && curSub === s) return
  const query: Record<string, string | string[]> = {}
  for (const [k, v] of Object.entries(route.query)) {
    if (k === 'tab' || k === 'sub' || v == null) continue
    query[k] = Array.isArray(v) ? v.filter((x): x is string => x !== null) : v
  }
  query.tab = t
  if (s) query.sub = s
  void router.replace({ query })
})

/** 站内再跳进 /mine?tab=… 时跟着地址走 (MainLayout 的 KeepAlive 不重建本页实例, 只靠初始化会停在旧签) */
useSelfQueryWatch(ROUTE_NAME, () => route.query, (q) => {
  const next = resolveMineNav(q)
  const nextSub = settleSub(next.tab, next.sub)
  if (next.tab === tab.value && nextSub === sub.value) return
  tab.value = next.tab
  sub.value = nextSub
})

/** 权限快照变了 (切页软刷新收点) 时当前 sub 可能已不可见 → 回落该签首个可见二级签 */
watch(visibleSubs, (subs) => {
  if (!subs.length || subs.some((s) => s.key === sub.value)) return
  sub.value = subs[0]?.key ?? ''
})

/** 一级签切换: 落该签第一个可见二级签 (跨签不再有同名二级签) */
function selectTab(key: MineTabKey): void {
  if (key === tab.value) return
  tab.value = key
  sub.value = visibleSubsOf(key)[0]?.key ?? ''
}

/** 审批签二级签行 (Tabs 吃下标 v-model) */
const subIdx = computed({
  get: () => MINE_APPROVAL_SUBS.findIndex((s) => s.key === subKey.value),
  set: (i: number) => {
    const hit = MINE_APPROVAL_SUBS[i]
    if (hit) sub.value = hit.key
  },
})

// 发起审批直接在本页弹发起抽屉 (2026-11-05 解耦刀, 原「去发起」跳 /approval 吃审批中心菜单键闸 —
// 发起不该被审批中心权限挡): 发起清单吃服务端 launchable 行 (停发闸 APR-1134 兜底)。
// 提交成功后 data 层 refreshAfterWrite 自闭环重拉三台账, 「我发起的」面板零接线跟随。
const applyOpen = shallowRef(false)

// 面板动作把手 (ToolRow 退役后动作归页头): 面板只暴露开窗函数, 按钮由 #tab-actions 渲染
const assetRef = shallowRef<MyAssetHandle | null>(null)
const attendanceRef = shallowRef<MyAttendanceHandle | null>(null)
const aiKeyRef = shallowRef<MyAiKeyHandle | null>(null)

const hasSubTabsRail = useSubTabs(computed(() =>
  MINE_TABS.map((t) => ({
    name: `mine:${t.key}`,
    title: t.label,
    shortLabel: mineShortLabel(t.key),
    active: tab.value === t.key,
    onSelect: () => selectTab(t.key),
  })),
))

const topbarActions = computed<TopbarActionItem[]>(() => {
  if (tab.value === 'approval') {
    return [{ id: 'mine-apply', label: '发起审批', icon: Plus, primary: true, onClick: () => { applyOpen.value = true } }]
  }
  if (tab.value === 'attendance') {
    return [{ id: 'mine-att-reload', label: '刷新', icon: RefreshCw, onClick: () => { attendanceRef.value?.reload() } }]
  }
  if (tab.value === 'asset') {
    return [
      { id: 'mine-asset-issue', label: '领用', primary: true, onClick: () => { assetRef.value?.openApply(ASSET_ISSUE_FORM_TYPE) } },
      { id: 'mine-asset-loan', label: '租借', onClick: () => { assetRef.value?.openApply(ASSET_LOAN_FORM_TYPE) } },
    ]
  }
  if (tab.value === 'aikey') {
    return [{ id: 'mine-aikey-create', label: '新建密钥', icon: Plus, primary: true, onClick: () => { aiKeyRef.value?.openCreate() } }]
  }
  return []
})

useTopbarActions(topbarActions)

onMounted(() => { navSynced = true })
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasSubTabsRail"
      title="员工中心"
    >
      <!-- 签级动作 (ToolRow 退役): 仅审批签出「发起审批」; 面板级动作 (资产领用/租借、汇报填报) 由
           各面板经 defineExpose 把手暴露, 由本槽按签渲染 —— 页头是唯一动作位, 面板不渲染页头 -->
      <template #tab-actions>
        <button
          v-if="tab === 'approval'"
          class="btn primary"
          @click="applyOpen = true"
        >
          <Plus class="h-4 w-4" />发起审批
        </button>
        <button
          v-if="tab === 'attendance'"
          class="btn"
          :aria-label="'刷新考勤'"
          @click="attendanceRef?.reload()"
        >
          刷新
        </button>
        <template v-if="tab === 'asset'">
          <button
            class="btn primary"
            data-test="apply-issue"
            @click="assetRef?.openApply(ASSET_ISSUE_FORM_TYPE)"
          >
            领用
          </button>
          <button
            class="btn"
            data-test="apply-loan"
            @click="assetRef?.openApply(ASSET_LOAN_FORM_TYPE)"
          >
            租借
          </button>
        </template>
        <button
          v-if="tab === 'aikey'"
          class="btn primary"
          data-test="ai-key-create"
          @click="aiKeyRef?.openCreate()"
        >
          <Plus class="h-4 w-4" />新建密钥
        </button>
      </template>
    </PageHeader>

    <OptionalPageTabs
      :enabled="!hasSubTabsRail"
      wrapper-class="flex min-h-0 flex-1 flex-col"
      :tabs="TABS"
      :active="tab"
      bounded
      @select="selectTab"
    >
      <!-- 审批签二级签行: 仅独立挂载回退显示；主框架下已收归左侧筛选域数据视角 -->
      <Tabs
        v-if="tab === 'approval' && !hasSubTabsRail"
        v-model="subIdx"
        class="mb-3 flex-none"
        :tabs="SUB_TITLES"
      />

      <!-- 面板槽: KeepAlive 常驻不 v-if (卸载它会把已缓存的面板一起丢掉), 只缓存挂载过的面板 -->
      <KeepAlive>
        <component
          :is="activePanel"
          :key="activeKey"
          v-bind="tab === 'approval' && hasSubTabsRail ? {
            scopes: MINE_APPROVAL_SUBS.map((s) => ({ key: s.key, label: s.label })),
            activeScope: subKey,
            onSelectScope: (k: string) => {
              const hit = MINE_APPROVAL_SUBS.find((s) => s.key === k)
              if (hit) sub = hit.key
            },
          } : {}"
          :ref="(c: unknown) => {
            if (tab === 'asset') assetRef = c as MyAssetHandle | null
            else if (tab === 'attendance') attendanceRef = c as MyAttendanceHandle | null
            else if (tab === 'aikey') aiKeyRef = c as MyAiKeyHandle | null
          }"
        />
      </KeepAlive>
    </OptionalPageTabs>

    <!-- 发起审批抽屉 (直接内嵌, 不经审批中心路由) -->
    <ApprovalApplyModal v-model:open="applyOpen" />
  </div>
</template>
