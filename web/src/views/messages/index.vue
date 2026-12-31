<script setup lang="ts">
// 消息中心 — 页面模板统一刀1 整页重写为标准列表页: PageHeader (页面级动作) +
// ListPane (类型 / 已读 / 关键字筛选, 点行开右侧 Drawer) + 两条配置展示卡 (自动触发节点 / 推送渠道)。
// 未读数不进 KpiStrip: 列表签禁列表上方统计卡 (page.banned-stat-top), 计数改由「已读」筛选选项承载。
// 数据层零改动: MSGS / unreadCount 与顶栏铃铛共用, 形状与刷新语义不动; 列表 computed 直吃 reactive 台账
// (D4 三定律: 写动作在 data 层自闭环, 视图不手动补拉)。
// OPT-04「去处理」直达保留在抽屉页脚: link 由数据层生产者写死, 视图只用 hasRoute() 认路 ——
// 认不出来就不出按钮, 不给人一个点下去白屏的钮。
// 「发布公告」= notice 点位闸 (行内点开即读 / 全部已读属本人已读动作, 无点位不闸)。
import { computed, onMounted, reactive, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import { Check, Send, X } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import PaneRow from '@/components/PaneRow.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import {
  MSG_AUDIENCE,
  messagesSorted, msgKindText, msgReadText, msgReadTone, msgTone,
} from '@/biz/messages'
import { SYS_CHANNELS, syncSystemFromApi, type SysChannel } from '@/data/system'
import { toast } from '@/stores/toast'
import { hasRoute } from '@/utils/routes'
import { shortTimeText } from '@/utils/format'
import { useAuthStore } from '@/stores/auth'
import { MSGS, ensureMsgsBoot, markAllRead, markRead, publishNotice, seedMsgsIfEmpty, unreadCount, type Msg } from '@/data/messages'
import { PT } from '@/permPoints'

const auth = useAuthStore()
const router = useRouter()

// 「已启用」= 业务动作发生时系统自己发。结算申请催促不是自动触发: 财务在催促记录手动发起, 2026-11-07 起
// 真发站内信给被催的项目负责人 (此前只落留痕, 这里却挂「已启用」) —— 如实标「手动发起」
const TRIGGER_NODES: { name: string, manual?: boolean }[] = [
  { name: '质检待确认' }, { name: '结算申请待审批' }, { name: '结算单生成许可' },
  { name: '结算申请催促', manual: true }, { name: '超期催收' },
]

/** 换水 + 演示种子补播 (mock 轨); 警示条重试同路 (L23) */
function reloadMsgs(): void {
  void ensureMsgsBoot().then(() => seedMsgsIfEmpty())
}

const noticeOpen = shallowRef(false)
const form = reactive({ title: '', body: '', audience: '全员', channel: '' })
const err = shallowRef('')
const saving = shallowRef(false)
const { isDirty: noticeDirty } = useFormDirty(form, noticeOpen)
const reading = shallowRef(false)
/** 当前打开的消息: 点开即算已读 (只写这一条 —— 整表回写会盖掉别人刚标的已读) */
const cur = shallowRef<Msg | null>(null)
/** 渠道数组是普通常量 (非响应式), API 轨回灌后要重建本地副本才会重渲染 (与 /system 同款) */
const channels = shallowRef<SysChannel[]>([...SYS_CHANNELS])

// ──── 筛选 (全局搜索 + 表头合并排序筛选与交叉分面) ────
const keyword = shallowRef('')
const page = shallowRef(1)
const pageSize = shallowRef(20)

/** 时间列: 绝对时间走 utils/format 单源 (C7), 无 createdAt 的本地行回落相对时间 at */
function timeOf(m: Msg): string {
  const t = shortTimeText(m.createdAt)
  return t === '—' ? m.at : t
}

// 列: 状态 / 类型 / 标题(副行正文) / 时间; 色档与词面一律由 biz 注入 (A3/A3b 视图不定义映射)
const cols: OaCol<Msg>[] = [
  { key: 'read', title: '状态', width: 'w-[86px]', type: 'badge', filterType: 'enum', filterValue: (r) => msgReadText(r.read), text: (r) => msgReadText(r.read), tone: (r) => msgReadTone(r.read) },
  { key: 'kind', title: '类型', width: 'w-[100px]', filterType: 'enum', filterValue: (r) => msgKindText(r.type), text: (r) => msgKindText(r.type) },
  { key: 'title', title: '标题', filterType: 'text', filterValue: (r) => r.title, tdClass: 'max-w-[520px]' },
  { key: 'at', title: '时间', width: 'w-[140px]', filterType: 'date', filterValue: timeOf, sortValue: (r) => r.createdAt || r.at, text: timeOf, tdClass: 'whitespace-nowrap text-ink-2' },
]

/** 时间倒序 (与顶栏铃铛同一份排序) + 关键字包含 (标题与正文，不分大小写) */
const shown = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return messagesSorted(MSGS).filter((m) => !kw || `${m.title}\n${m.body}`.toLowerCase().includes(kw))
})

const {
  colFilters,
  sort,
  filteredRows,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => shown.value, () => cols, {
  topFilterKey: () => keyword.value,
})

function keyOf(m: Msg): string | number {
  return m.id
}

function clearFilter(): void {
  keyword.value = ''
  clearColFilters()
}

const hasFilterRail = useFilterRail(computed(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜标题 / 正文…',
  onUpdateSearch: (v: string) => { keyword.value = v; page.value = 1 },
  cols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: clearFilter,
})))

useTopbarActions(computed<TopbarActionItem[]>(() => {
  const items: TopbarActionItem[] = [
    {
      id: 'msg-read-all',
      label: '全部已读',
      icon: Check,
      disabled: reading.value,
      onClick: () => { void readAll() },
    },
  ]
  if (auth.hasPoint(PT['notice'])) {
    items.push({
      id: 'msg-notice',
      label: '发布公告',
      icon: Send,
      primary: true,
      onClick: openNotice,
    })
  }
  return items
}))

/** 这条消息能不能就地跳 —— link 有对应实页才是按钮 */
function goable(m: Msg): boolean {
  return !!m.link && hasRoute(m.link)
}

/** 点开即已读 (只写这一条): 置读失败 toast, 抽屉照开 */
function openDetail(m: Msg): void {
  cur.value = m
  if (!m.read) void markRead(m.id).catch((e) => toast(e instanceof Error ? e.message : String(e), 'err'))
}

/** 抽屉页脚的「去处理」: 先关窗再跳 (cur 先取出来, 置 null 之后读不到那一行); 置读失败不挡跳转 */
async function jump(m: Msg): Promise<void> {
  try {
    await markRead(m.id)
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
  void router.push(m.link.startsWith('/') ? m.link : `/${m.link}`)
}

function goFromDrawer(): void {
  const m = cur.value
  if (!m) return
  cur.value = null
  void jump(m)
}

// 渠道卡一次性取系统配置的单源 (与 /sysadmin 渠道管理同键); 列表重拉挪 useKeepAliveRefresh
onMounted(async () => {
  try {
    await syncSystemFromApi()
  } catch {
    // 接口未就绪时渠道卡仍显 mock 快照, 不打断消息列表本页
  }
  channels.value = [...SYS_CHANNELS]
})
useKeepAliveRefresh(reloadMsgs)

// 发布公告下拉换装 OaSelect: 受众是固定枚举; 渠道空值槽照原 option 词面「不叠加」(value 仍 ''),
// 只列启用项 (停用渠道不该出现在「本次往哪儿叠加发」的候选里)
const audienceOpts = Object.keys(MSG_AUDIENCE)
const liveChannels = computed(() => channels.value.filter((c) => c.enabled))
const channelOpts = computed(() => [{ v: '', t: '不叠加' }, ...liveChannels.value.map((c) => ({ v: c.name, t: c.name }))])

function openNotice(): void {
  Object.assign(form, { title: '', body: '', audience: '全员', channel: '' })
  err.value = ''
  noticeOpen.value = true
}

async function saveNotice(): Promise<void> {
  if (saving.value) return
  saving.value = true
  err.value = ''
  try {
    await publishNotice(form.title, form.body, form.audience)
    noticeOpen.value = false
    toast('公告已发布')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  } finally {
    saving.value = false
  }
}

async function readAll(): Promise<void> {
  if (reading.value) return
  if (!unreadCount.value) {
    toast('没有未读消息')
    return
  }
  reading.value = true
  try {
    await markAllRead()
    toast('已全部标记为已读')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  } finally {
    reading.value = false
  }
}
</script>

<template>
  <div class="page-bounded">
    <PageHeader
      v-if="!hasFilterRail"
      title="消息中心"
    >
      <button
        class="btn"
        :disabled="reading"
        @click="readAll"
      >
        <Check class="h-[15px] w-[15px]" /> 全部已读
      </button>
      <button
        v-if="auth.hasPoint(PT['notice'])"
        class="btn primary"
        @click="openNotice"
      >
        <Send class="h-[15px] w-[15px]" /> 发布公告
      </button>
    </PageHeader>

    <DataLoadBanner
      class="flex-none"
      tag="msg"
      :retry="reloadMsgs"
    />

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :hide-top-bar="hasFilterRail"
      search-enabled
      search-placeholder="搜标题 / 正文…"
      :cols="cols"
      :rows="filteredRows"
      :conflict-cols="conflictCols"
      :facet-loader="facetLoader"
      :filter-epoch="filterEpoch"
      :row-key="keyOf"
      :row-click="openDetail"
      empty-text="没有符合条件的消息"
      @reset="clearFilter"
    >
      <template #cell-kind="{ row }">
        <!-- 类型徽标配色吃 biz MSG_TONE 单源: 坏消息/需人动手的一屏扫过去分得出来 -->
        <span
          class="badge plain"
          :class="msgTone(msgKindText(row.type))"
        >{{ msgKindText(row.type) }}</span>
      </template>
      <template #cell-title="{ row }">
        <!-- e2e / 单测行锚 (每行恰好一个, 勿删): tests/messages-*.test.ts 与 e2e base-task-chain B7
             按 [data-test="msg-row"] 取整行 (含标题与正文词面) -->
        <div data-test="msg-row">
          <div
            v-oa-tip="row.title"
            class="truncate font-semibold text-ink"
          >
            {{ row.title }}
          </div>
          <div
            v-if="row.body"
            v-oa-tip="row.body"
            class="mt-0.5 truncate text-[12px] text-ink-3"
          >
            {{ row.body }}
          </div>
        </div>
      </template>
    </ListPane>

    <!-- 两条配置展示卡 (非消息列表, 迁自原三卡手写流; 数据源与 /sysadmin 渠道管理同键):
         自动触发节点 = 系统自动发消息的业务场合; 推送渠道 = 站内信可叠加的外部渠道 -->
    <PaneRow template="half">
      <section class="card flex min-h-0 flex-col">
        <div class="border-b border-line px-list-pad py-2.5 text-[13px] font-bold">
          自动触发节点
        </div>
        <div class="min-h-0 flex-1 overflow-y-auto">
          <div
            v-for="node in TRIGGER_NODES"
            :key="node.name"
            class="flex items-center justify-between border-b border-line px-list-pad py-[7px] last:border-0"
          >
            <span class="text-[12.5px]">{{ node.name }}</span>
            <span
              v-if="node.manual"
              v-oa-tip="'催促记录手动发起，站内消息发给被催的项目负责人'"
              class="badge plain"
            >手动发起</span>
            <span
              v-else
              class="badge up"
            >已启用</span>
          </div>
        </div>
      </section>

      <section class="card flex min-h-0 flex-col">
        <div class="border-b border-line px-list-pad py-2.5 text-[13px] font-bold">
          推送渠道
        </div>
        <div class="min-h-0 flex-1 overflow-y-auto">
          <div
            v-for="ch in channels"
            :key="ch.name"
            class="flex items-center justify-between gap-3 border-b border-line px-list-pad py-[7px] last:border-0"
          >
            <span class="min-w-0">
              <span class="block text-[12.5px] font-semibold">{{ ch.name }}</span>
              <span class="mt-0.5 block text-[11.5px] text-ink-3">{{ ch.note }}</span>
            </span>
            <span
              class="badge plain shrink-0"
              :class="ch.enabled ? 'up' : ''"
            >{{ ch.enabled ? '启用' : '停用' }}</span>
          </div>
          <div
            v-if="!channels.length"
            class="px-list-pad py-3 text-[12px] text-ink-3"
          >
            还没有配置外部渠道
          </div>
        </div>
      </section>
    </PaneRow>

    <!-- 消息详情抽屉 (壳收编通用 Drawer, Z3): 宽 560 / 内容区自滚 (max-h-full 内滚, header·footer 定住) -->
    <Drawer
      v-if="cur"
      :open="true"
      module="personal"
      :title="cur.title"
      size="sm"
      @close="cur = null"
    >
      <template #subtitle>
        {{ cur.type }} · {{ cur.at }}
      </template>

      <OaModalCard>
        <p class="text-[13px] leading-[1.8] text-ink-2">
          {{ cur.body }}
        </p>
      </OaModalCard>

      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <!-- 「去处理」只在目标路由真存在时才是按钮: 一个点下去白屏的 primary 钮比没有钮糟 -->
          <button
            class="btn"
            @click="cur = null"
          >
            <X class="h-[15px] w-[15px]" /> 关闭
          </button>
          <button
            v-if="goable(cur)"
            class="btn primary"
            @click="goFromDrawer"
          >
            去处理
          </button>
        </div>
      </template>
    </Drawer>

    <!-- 发布公告 (K5: 自绘居中壳收编 Drawer, 四字段带说明走缺省 md) -->
    <Drawer
      v-if="noticeOpen"
      :open="true"
      module="personal"
      title="发布公告"
      :dirty="noticeDirty"
      :busy="saving"
      @close="noticeOpen = false"
    >
      <OaModalCard body-class="flex flex-col gap-3">
        <OaFormField
          label="标题"
          required
          span="full"
        >
          <input
            v-model="form.title"
            class="inp h-9 w-full text-[13px]"
            placeholder="公告标题"
            @keyup.enter="saveNotice"
          >
        </OaFormField>
        <div class="grid grid-cols-2 gap-3">
          <OaFormField
            label="受众"
            required
          >
            <OaSelect
              v-model="form.audience"
              class="w-full"
              size="md"
              :options="audienceOpts"
            />
          </OaFormField>
          <OaFormField label="外部渠道">
            <OaSelect
              v-model="form.channel"
              class="w-full"
              size="md"
              :options="channelOpts"
            />
          </OaFormField>
        </div>
        <OaFormField
          label="内容"
          required
          span="full"
        >
          <OaTextarea
            v-model="form.body"
            placeholder="公告正文"
          />
        </OaFormField>
      </OaModalCard>
      <template
        v-if="err"
        #footer-hint
      >
        <span class="text-[12px] font-semibold text-down">{{ err }}</span>
      </template>

      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            class="btn"
            @click="noticeOpen = false"
          >
            <X class="h-[15px] w-[15px]" /> 取消
          </button>
          <button
            class="btn primary"
            :disabled="saving"
            @click="saveNotice"
          >
            {{ saving ? '发布中…' : '发布' }}
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
