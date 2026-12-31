<script setup lang="ts">
// 工作汇报独立页 /reports (2026-12-24 升个人中心一级菜单):
// 二级签 我的汇报 / 我收到的汇报 / 部门汇报(权限点) / 全员汇报(权限点) 按服务端 access 旗标显隐;
// 页头动作: 填报(我的汇报签) / 白名单管理 (按管理点显隐)。
// 旧员工中心工作汇报签地址 /mine?tab=workreport 由 router 守卫折到 /reports?sub=。
import { computed, shallowRef, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Plus } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import OptionalPageTabs from '@/components/OptionalPageTabs.vue'
import { useFilterRail, type FilterRailScopeItem } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import WorkReportCompose from '@/components/WorkReportCompose.vue'
import WorkReportList from '@/components/WorkReportList.vue'
import WorkReportQueryList from '@/components/WorkReportQueryList.vue'
import WorkReportWhitelistModal from '@/components/WorkReportWhitelistModal.vue'
import {
  REPORT_ACCESS, REPORT_CONTEXT, REPORT_SUB_LABELS, REPORT_VIEWS, TODAY, loadReportList,
  loadReportToday, type ReportSubKey,
} from '@/data/report'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useSelfQueryWatch } from '@/composables/useSelfQueryWatch'

interface QueryListHandle { reload: () => void }

const ROUTE_NAME = 'workreport'
const ALL_SUBS: readonly ReportSubKey[] = [
  REPORT_VIEWS.mine, REPORT_VIEWS.received, REPORT_VIEWS.dept, REPORT_VIEWS.all,
]

function parseSub(raw: unknown): ReportSubKey | null {
  const value = Array.isArray(raw) ? raw[0] : raw
  const text = typeof value === 'string' ? value : ''
  return (ALL_SUBS as readonly string[]).includes(text) ? text as ReportSubKey : null
}

const route = useRoute()
const router = useRouter()
const sub = shallowRef<ReportSubKey>(REPORT_VIEWS.mine)
let pendingSub: ReportSubKey | null = parseSub(route.query.sub ?? route.query.tab)
const initialized = shallowRef(false)
const composeOpen = shallowRef(false)
const whitelistOpen = shallowRef(false)
const queryRef = shallowRef<QueryListHandle | null>(null)

const visibleSubs = computed(() => {
  const keys: ReportSubKey[] = [REPORT_VIEWS.mine, REPORT_VIEWS.received]
  if (REPORT_ACCESS.canViewDept) keys.push(REPORT_VIEWS.dept)
  if (REPORT_ACCESS.canViewAll) keys.push(REPORT_VIEWS.all)
  return keys.map((key) => ({ key, label: REPORT_SUB_LABELS[key] }))
})

function canShow(key: ReportSubKey): boolean {
  return visibleSubs.value.some((t) => t.key === key)
}

function resolveInitial(want: ReportSubKey | null): ReportSubKey {
  return want != null && canShow(want) ? want : REPORT_VIEWS.mine
}

function loadForSub(key: ReportSubKey): void {
  if (key === REPORT_VIEWS.mine) {
    void loadReportToday()
    void loadReportList(REPORT_VIEWS.mine)
  } else if (key === REPORT_VIEWS.received) {
    void loadReportList(REPORT_VIEWS.received)
  }
  // dept/all 面板自行在挂载时按当前筛选态拉取
}

/**
 * KeepAlive 露面激活: 先刷 today 拿最新 access, 再按地址 query 选签并拉当前签数据。
 * 首次激活消费 pendingSub/地址参数; 后续激活保留当前签并重拉 (部门/全员面板走 reload 保筛选态)。
 */
async function activate(): Promise<void> {
  await loadReportToday()
  if (!initialized.value) {
    initialized.value = true
    const want = pendingSub ?? parseSub(route.query.sub ?? route.query.tab)
    pendingSub = null
    const next = resolveInitial(want)
    sub.value = next
    loadForSub(next)
    return
  }
  if (!canShow(sub.value)) {
    sub.value = REPORT_VIEWS.mine
    loadForSub(REPORT_VIEWS.mine)
    return
  }
  if (sub.value === REPORT_VIEWS.dept || sub.value === REPORT_VIEWS.all) {
    queryRef.value?.reload()
  } else {
    loadForSub(sub.value)
  }
}

useKeepAliveRefresh(() => { void activate() })

/** 用户点二级签: 落地址 query 并拉对应数据 (部门/全员组件按 sub 键重挂后自行拉) */
function switchSub(key: ReportSubKey): void {
  if (key === sub.value || !canShow(key)) return
  sub.value = key
  if (route.name === ROUTE_NAME) {
    const query: Record<string, string | string[]> = {}
    for (const [k, v] of Object.entries(route.query)) {
      if (k === 'sub' || k === 'tab' || v == null) continue
      query[k] = Array.isArray(v) ? v.filter((x): x is string => x !== null) : v
    }
    query.sub = key
    void router.replace({ query })
  }
  loadForSub(key)
}

/** 站内深链 /reports?sub=… 或 ?tab=… 再跳进来时 (KeepAlive 不重建本页实例) 跟随地址 */
useSelfQueryWatch(ROUTE_NAME, () => route.query, (q) => {
  const next = parseSub(q.sub ?? q.tab)
  if (!next) return
  if (!initialized.value) {
    pendingSub = next
    return
  }
  if (!canShow(next) || next === sub.value) return
  switchSub(next)
})

function retry(): void {
  void loadReportToday()
  if (sub.value === REPORT_VIEWS.dept || sub.value === REPORT_VIEWS.all) {
    queryRef.value?.reload()
  } else {
    loadForSub(sub.value)
  }
}

function onSubmitted(): void {
  composeOpen.value = false
  void loadReportToday()
  if (sub.value === REPORT_VIEWS.mine) void loadReportList(REPORT_VIEWS.mine)
  else if (sub.value === REPORT_VIEWS.received) void loadReportList(REPORT_VIEWS.received)
  else queryRef.value?.reload()
}

function shortLabelOf(key: ReportSubKey, fallback: string): string {
  if (key === REPORT_VIEWS.mine) return '我的'
  if (key === REPORT_VIEWS.received) return '收到'
  if (key === REPORT_VIEWS.dept) return '部门'
  if (key === REPORT_VIEWS.all) return '全员'
  return fallback
}

const scopeItems = computed<FilterRailScopeItem[]>(() =>
  visibleSubs.value.map((t) => ({
    key: t.key,
    label: t.label,
    shortLabel: shortLabelOf(t.key, t.label),
  })),
)

function onSelectScope(key: string): void {
  const next = parseSub(key)
  if (next) switchSub(next)
}

// 仅探测 MainLayout 筛选栏宿主；真实配置由当前活跃子列表（WorkReportList / WorkReportQueryList）统一注册，
// 避免 KeepAlive onActivated 重排 order 后父层空筛选配置覆盖子列表 searchEnabled 与列筛选。
const hasFilterRail = useFilterRail(() => null)

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = []
  if (sub.value === REPORT_VIEWS.mine) {
    items.push({
      id: 'report-compose',
      label: '填报',
      icon: Plus,
      primary: true,
      onClick: () => { composeOpen.value = true },
    })
  }
  if (REPORT_ACCESS.canManageWhitelist) {
    items.push({
      id: 'report-whitelist',
      label: '白名单管理',
      secondary: true,
      onClick: () => { whitelistOpen.value = true },
    })
  }
  return items
}))

const queryPanel = computed<Component>(() => WorkReportQueryList as Component)
const queryView = computed<'dept' | 'all'>(() =>
  (sub.value === REPORT_VIEWS.all ? REPORT_VIEWS.all : REPORT_VIEWS.dept))
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasFilterRail"
      title="工作汇报"
    >
      <button
        v-if="REPORT_ACCESS.canManageWhitelist"
        class="btn"
        type="button"
        data-test="report-whitelist-open"
        @click="whitelistOpen = true"
      >
        白名单管理
      </button>
      <template #tab-actions>
        <button
          v-if="sub === 'mine'"
          class="btn primary"
          type="button"
          data-test="report-compose-open"
          @click="composeOpen = true"
        >
          <Plus class="h-4 w-4" />填报
        </button>
      </template>
    </PageHeader>

    <DataLoadBanner
      tag="workreport"
      :retry="retry"
    />

    <OptionalPageTabs
      :enabled="!hasFilterRail"
      wrapper-class="flex min-h-0 flex-1 flex-col gap-3"
      :tabs="visibleSubs"
      :active="sub"
      bounded
      @select="switchSub"
    >
      <template v-if="sub === 'mine'">
        <div class="flex flex-none flex-wrap items-center gap-2 text-[12.5px] text-ink-3">
          <span>汇报周期</span>
          <span class="font-semibold text-ink">{{ REPORT_CONTEXT.periodRange || '—' }}</span>
          <span
            v-if="TODAY.present"
            class="badge up"
          >本周期已提交，再次提交将覆盖</span>
        </div>
        <WorkReportList
          key="mine"
          mode="mine"
          :scopes="scopeItems"
          :active-scope="sub"
          :on-select-scope="onSelectScope"
        />
      </template>
      <WorkReportList
        v-else-if="sub === 'received'"
        key="received"
        mode="received"
        :scopes="scopeItems"
        :active-scope="sub"
        :on-select-scope="onSelectScope"
      />
      <component
        :is="queryPanel"
        v-else
        :key="sub"
        :ref="(c: unknown) => { queryRef = c as QueryListHandle | null }"
        :view="queryView"
        :scopes="scopeItems"
        :active-scope="sub"
        :on-select-scope="onSelectScope"
      />
    </OptionalPageTabs>

    <WorkReportCompose
      v-model:open="composeOpen"
      @submitted="onSubmitted"
    />
    <WorkReportWhitelistModal v-model:open="whitelistOpen" />
  </div>
</template>