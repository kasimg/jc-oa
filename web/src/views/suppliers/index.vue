<script setup lang="ts">
// 供应商管理 — 对照 docs/shots/sync/sync-ref-suppliers.png (2026-09 原站新稿, R04/F15)
// 邀约弹窗为本仓优化稿(一次性 token 链接, 不含口令), 见 AGENTS.md「供应商邀约流」
// 账号数/从未登录无服务端事实源(sys_user 无 last_login, S 线), 按演示口径: 邀约建号档 1 个账号、
// 建号后停在「待供应商完善」= 从未登录; 存量导入档(createdAt 空)未开号
// 材料到期与能力标签两处口径走 @/biz/supplier (F107: 列表与详情必须同一把钟、同一份 派生∪申请)
import { computed, ref, shallowRef } from 'vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { useFilterRail } from '@/components/filterRailBridge'
import { useTopbarActions, type TopbarActionItem } from '@/components/topbarActionsBridge'
import { Check, Copy, Plus, X } from 'lucide-vue-next'
import { useRouter } from 'vue-router'
import Banner from '@/components/Banner.vue'
import PageHeader from '@/components/PageHeader.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol } from '@/components/OaTable.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import SupplierResendModal from '@/components/SupplierResendModal.vue'
import MasterDeleteModal from '@/components/MasterDeleteModal.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import NotifyBadge from '@/components/NotifyBadge.vue'
import { INVITE_NAME_MSG, SUPPLIERS, ensureSuppliersBoot, inviteSupplier, refreshSuppliers, supStatusConfirm, toggleSupplierStatus, type Supplier } from '@/data/suppliers'
import { applyMasterDelete } from '@/data/masterDelete'
import { derivedCapTags } from '@/data/projects'
import {
  capTags,
  inviteMessage,
  matLevel,
  matText,
  materialRows,
  type SupMatRow,
} from '@/biz/supplier';
import { CHANGE_STATES, SUPPLIER_STATES } from '@/biz/state-texts.gen';
import { COPY_FAIL_MSG, copyText } from '@/utils/clipboard'
import { submitWithToast, toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F4): 页头邀请建号=supplier.edit (POST /api/supplier/invite)、行内重发口令=supplier.edit
// (/api/supplier/resend-invite); 弹窗内「生成邀请链接」提交钮不重复闸。seed 树点 act:supplier.edit 同名对齐。
const auth = useAuthStore()
const router = useRouter()

/** 整行进详情 (名称列链接退役, 页面模板统一线刀3): 点行即进供应商详情; 行内重发钮收编 actions 内建, .stop 不冒泡 */
function goDetail(r: SupViewRow): void {
  void router.push(`/supplier/${r.s.id}`)
}

const list = ref<Supplier[]>([...SUPPLIERS])

// 首屏兜一次换水 (API 轨): hydrate 整体换行后重抄一遍列表; 警示条重试同路 (L23)
function reloadList(): void {
  void ensureSuppliersBoot().then(() => { list.value = [...SUPPLIERS] })
}
// KeepAlive 刀1: 重拉挪 activated(每次露面拷最新表+滚动随签存/恢复), 首启不双请求
useKeepAliveRefresh(reloadList)

// —— 极简顶栏全局搜索与表头合并排序筛选 (ADR 0018) ——
const keyword = ref('')

/** 登录账号数(演示口径): 邀约建号档开 1 个账号, 存量导入档未开号 */
function acctCount(s: Supplier): number {
  return s.createdAt ? 1 : 0
}

/** 建了号从未登录(演示口径): 建号后仍停在「待供应商完善」= 邀请链接没被用过 */
function neverLoggedIn(s: Supplier): boolean {
  return acctCount(s) > 0 && s.status === SUPPLIER_STATES.pending
}

function matRows(s: Supplier): SupMatRow[] {
  return materialRows(s)
}

/** 能力标签 = 派生 ∪ 申请 (F107): 供列表展示与表头 multi 分面拆单值多选 */
function finalTags(s: Supplier): string[] {
  return capTags(derivedCapTags(s.id), s.tags)
}

/** 派生/申请 双口径 tooltip */
function tagTitle(s: Supplier, t: string): string {
  return derivedCapTags(s.id).includes(t) ? '由参与项目的项目标签派生' : '供应商申请并经商务审核通过'
}

const page = shallowRef(1)
const pageSize = shallowRef(20)

/** 行级删除申请锁灰/悬停原因 (空串 = 可申请; 审核中优先于前置状态, 与详情页三态同口径) */
function supDelBlocked(s: Supplier): string {
  if (s.deletePending) return '删除审核中'
  return s.status === SUPPLIER_STATES.disabled ? '' : '供应商须先停用才能申请删除'
}

interface SupViewRow {
  s: Supplier
  level: 'expired' | 'soon' | null
  tip: string
  tags: string[]
  derived: Set<string>
  contacts: number
  accounts: number
  stranded: boolean
  pend: number
}

const baseView = computed<SupViewRow[]>(() => {
  const q = keyword.value.trim()
  const rows = q
    ? list.value.filter((s) => s.name.includes(q) || (s.legal || '').includes(q) || (s.usci || '').includes(q))
    : list.value
  return rows.map((s) => {
    const mRows = matRows(s)
    return {
      s,
      level: matLevel(mRows),
      tip: matText(mRows),
      tags: finalTags(s),
      derived: new Set(derivedCapTags(s.id)),
      contacts: s.contacts.length,
      accounts: acctCount(s),
      stranded: neverLoggedIn(s),
      pend: s.changeReqs.filter((cq) => cq.state === CHANGE_STATES.pending).length,
    }
  })
})

const supCols: OaCol<SupViewRow>[] = [
  { key: 'name', title: '供应商名称', filterType: 'text', filterValue: (r) => r.s.name, sortValue: (r) => r.s.name, width: 'w-[140px]', cellStyle: riskLeadStyle },
  { key: 'type', title: '团队类型', filterType: 'enum', filterValue: (r) => r.s.type || '', sortValue: (r) => r.s.type || '', width: 'w-[70px]', cellStyle: riskCellStyle },
  { key: 'cat', title: '团队分类', filterType: 'enum', filterValue: (r) => r.s.cat || '', sortValue: (r) => r.s.cat || '', width: 'w-[70px]', text: (r) => r.s.cat || '—', cellStyle: riskCellStyle },
  { key: 'people', title: '人数', num: true, filterType: 'num', filterValue: (r) => r.s.people || 0, sortValue: (r) => r.s.people || 0, text: (r) => String(r.s.people ?? 0), width: 'w-[40px]', cellStyle: riskCellStyle },
  { key: 'contacts', title: '联系人 / 账号', num: true, filterType: 'num', filterValue: (r) => r.contacts, sortValue: (r) => r.contacts, text: (r) => `${r.contacts} 位联系人`, width: 'w-[80px]', cellStyle: riskCellStyle },
  { key: 'tags', title: '能力标签', filterType: 'multi', filterValues: (r) => r.tags, text: (r) => (r.tags.length ? r.tags.join('、') : '—'), width: 'w-[120px]', cellStyle: riskCellStyle },
  {
    key: 'taxRate',
    title: '开票税点',
    num: true,
    filterType: 'enum',
    filterValue: (r) => r.s.taxRate || '',
    sortValue: (r) => { const n = Number.parseFloat(r.s.taxRate || ''); return Number.isNaN(n) ? '' : n },
    width: 'w-[38px]',
    text: (r) => r.s.taxRate || '—',
    cellStyle: riskCellStyle,
  },
  {
    key: 'mat',
    title: '材料状态',
    width: 'w-[134px]',
    type: 'badge',
    filterType: 'enum',
    filterValue: (r) => (r.level === 'expired' ? '已过期' : r.level === 'soon' ? '临近到期' : '正常'),
    text: (r) => (r.level === 'expired' ? '已过期' : r.level === 'soon' ? '临近到期' : '正常'),
    tone: (r) => (r.level === 'expired' ? 'plain down' : r.level === 'soon' ? 'plain warn' : 'up plain'),
    tip: (r) => (r.level === 'expired' || r.level === 'soon' ? r.tip : ''),
    cellStyle: riskCellStyle,
  },
  {
    key: 'status',
    title: '状态',
    filterType: 'enum',
    filterValue: (r) => r.s.status,
    sortValue: (r) => r.s.status,
    width: 'w-[105px]',
    cellStyle: riskCellStyle,
  },
  {
    key: 'op',
    title: '操作',
    width: 'w-[124px]',
    type: 'actions',
    acts: (r) => [
      ...(r.accounts && auth.hasPoint(PT['supplier.edit'])
        ? [{ k: 'resend', t: '重发口令', icon: 'key' as const, primary: r.stranded }]
        : []),
      ...(r.s.status !== SUPPLIER_STATES.pending && auth.hasPoint(PT['supplier.edit'])
        ? [{
            k: 'toggle',
            t: r.s.status === SUPPLIER_STATES.disabled ? '启用' : '停用',
            icon: r.s.status === SUPPLIER_STATES.disabled ? 'unlock' as const : 'lock' as const,
            disabled: r.s.deletePending,
            title: r.s.deletePending ? '删除审核中' : undefined,
          }]
        : []),
      ...(auth.hasPoint(PT['supplier.delete'])
        ? [{
            k: 'delete',
            t: '申请删除',
            icon: 'trash' as const,
            danger: true,
            disabled: supDelBlocked(r.s) !== '',
            title: supDelBlocked(r.s) || undefined,
          }]
        : []),
    ],
    cellStyle: riskCellStyle,
  },
]

const {
  colFilters,
  sort,
  filteredRows: view,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseView.value, () => supCols, {
  defaultCompare: (a, b) => (b.s.createdAt || '').localeCompare(a.s.createdAt || ''),
  topFilterKey: () => keyword.value,
})

const hasFilterRail = useFilterRail(() => ({
  searchEnabled: true,
  search: keyword.value,
  searchPlaceholder: '搜索供应商名称 / 法人 / 统一社会信用代码…',
  onUpdateSearch: (val: string) => { keyword.value = val; page.value = 1 },
  cols: supCols,
  colFilters: colFilters.value,
  conflictCols: conflictCols.value,
  facetLoader,
  priorityCols: ['status', 'mat', 'type', 'tags'],
  onUpdateColFilters: (next) => { colFilters.value = next; page.value = 1 },
  onClearAll: () => {
    keyword.value = ''
    clearColFilters()
    page.value = 1
  },
}))

useTopbarActions(() => {
  const items: TopbarActionItem[] = []
  if (auth.hasPoint(PT['supplier.edit'])) {
    items.push({ id: 'supplier-invite', label: '邀请供应商入驻', icon: Plus, primary: true, onClick: openInvite })
  }
  return items
})

/** 三类风险+待确认变更按**筛选后**的行现算 (含关键字与表头全部列筛选) */
const risk = computed(() => {
  const rows = view.value.map((r) => r.s)
  return {
    warned: rows.filter((s) => matLevel(matRows(s))),
    short: rows.filter((s) => s.contacts.length < 2),
    stranded: rows.filter(neverLoggedIn),
    changes: rows.filter((s) => s.changeReqs.some((q) => q.state === CHANGE_STATES.pending)),
  }
})

// —— 邀约弹窗(优化稿: 一次性 token, 7 天有效, 链接不含口令) ——
const inviteOpen = ref(false)
const inviteDone = ref(false)
const inviteName = ref('')
const inviteError = ref('')
const inviteId = ref('')
const inviteUser = ref('')
const inviteUrl = ref('')
const { isDirty: inviteDirty, capture: inviteCapture } = useFormDirty(
  () => ({ name: inviteName.value }),
  inviteOpen,
)

function openInvite(): void {
  inviteOpen.value = true
  inviteDone.value = false
  inviteName.value = ''
  inviteError.value = ''
}

const inviteBusy = ref(false)
async function genInvite(): Promise<void> {
  if (!inviteName.value.trim()) {
    inviteError.value = INVITE_NAME_MSG
    toast(inviteError.value, 'err')
    return
  }
  if (inviteBusy.value) return
  inviteBusy.value = true
  inviteError.value = ''
  try {
    const res = await inviteSupplier(inviteName.value)
    list.value = [...SUPPLIERS]
    inviteId.value = res.id
    inviteUser.value = res.account
    inviteUrl.value = res.url
    inviteDone.value = true
    inviteCapture()
  } catch (e) {
    inviteError.value = e instanceof Error ? e.message : String(e)
    toast(inviteError.value, 'err')
  } finally {
    inviteBusy.value = false
  }
}

const copied = ref(false)
const linkBox = ref<HTMLInputElement | null>(null)
/**
 * 复制失败要说得出话、还要给一条能照着做的路 (F107, SRC SupplierInvite.vue:49-56)。
 * 裸 IP + http 打开时 navigator.clipboard 整个是 undefined, 原先那句 writeText 直接抛
 * TypeError、还照样把钮标成「已复制」—— 而这条链接是整套邀约唯一的产物, 复制不出来邀请就走不下去。
 */
async function copyLink(): Promise<void> {
  if (await copyText(inviteUrl.value)) {
    copied.value = true
    setTimeout(() => (copied.value = false), 1500)
    return
  }
  linkBox.value?.select()
  toast(COPY_FAIL_MSG, 'err')
}

/** 整段转发: 链接+账号+自设密码提示拼一条, 商务直接粘给对方 (只发链接对方不知道账号) */
async function copyAll(): Promise<void> {
  if (await copyText(inviteMessage(inviteName.value.trim(), inviteUser.value, inviteUrl.value))) {
    toast('已复制整段邀请消息，可直接发给对方', 'ok')
    return
  }
  toast(COPY_FAIL_MSG, 'err')
}

// —— 重发门户口令 (F16 两段式弹窗, 与详情页头部共用 SupplierResendModal) ——
const resendTarget = ref<Supplier | null>(null)

function openResend(s: Supplier): void {
  resendTarget.value = s
}

/** 行钮回抛: 重发口令 (F16, 与详情页头部共用 SupplierResendModal); 删除申请 (V327) 锁灰行不弹窗 */
function onSupAct(r: SupViewRow, k: string): void {
  if (k === 'resend') openResend(r.s)
  if (k === 'toggle') openStatusConfirm(r.s)
  if (k === 'delete' && supDelBlocked(r.s) === '') {
    delTarget.value = r.s
    delOpen.value = true
  }
}

// —— 行级删除申请 (V327 主数据删除; 弹窗/提交与详情页同款) ——
const delOpen = shallowRef(false)
const delTarget = shallowRef<Supplier | null>(null)

/** 删除申请已提交: 重拉供应商表后把 SUPPLIERS 重抄进本页 list (本页吃的是拷贝快照) */
function onDeleteSubmitted(): void {
  void refreshSuppliers().then(() => { list.value = [...SUPPLIERS] })
}

function submitDelete(id: string, reason: string): Promise<void> {
  return applyMasterDelete('supplier', id, reason)
}

/** 行级停用/启用 (与详情页同款: 措辞单源 supStatusConfirm; 待供应商完善行不出钮, 审核中置灰) */
const statusTarget = shallowRef<Supplier | null>(null)
const statusBusy = shallowRef(false)
const statusAct = computed(() => (statusTarget.value ? supStatusConfirm(statusTarget.value.status) : null))

function openStatusConfirm(s: Supplier): void {
  statusTarget.value = s
}

async function runStatusToggle(): Promise<void> {
  const s = statusTarget.value
  if (!s || statusBusy.value) return
  statusBusy.value = true
  // toast 文案用翻转前的状态 (mock 轨原地改, await 后读已是新值)
  const wasActive = s.status === SUPPLIER_STATES.active
  const ok = await submitWithToast(
    () => toggleSupplierStatus(s.id),
    wasActive ? '已停用，不再进候选' : '已启用，恢复进候选',
  )
  statusBusy.value = false
  if (!ok) return
  statusTarget.value = null
  list.value = [...SUPPLIERS]
}

/** 名称色: 红名**只给已过期**(SRC Suppliers.vue:164 `danger: _lv === 'expired'`) ——
 * 临近到期那一档行首已是橙条/红条, 名称再变红就把「明天不能登录」和「还有一个月」说成同一件事 */
function nameClass(level: string | null): string {
  return level === 'expired' ? 'text-down' : 'text-accent'
}

/** 行风险标示(原站 risk-mat/risk-ct 行类): 材料风险优先于联系人不足 */
function rowClass(level: string | null, contacts: number): string {
  if (level) return 'risk-mat'
  if (contacts < 2) return 'risk-ct'
  return ''
}

/** 行风险底色 (原 :deep(.risk-mat/.risk-ct td) 规则): td 级背景走 OaTable cellStyle 逃生舱 */
function riskCellStyle(r: SupViewRow): Record<string, string> | undefined {
  if (r.level) return { background: 'color-mix(in srgb, var(--color-down) 6%, transparent)' }
  if (r.contacts < 2) return { background: 'color-mix(in srgb, var(--color-warn) 7%, transparent)' }
  return undefined
}

/** 首列左条 (原 td:first-child box-shadow): 同色 inset 3px */
function riskLeadStyle(r: SupViewRow): Record<string, string> | undefined {
  const bg = riskCellStyle(r)
  if (!bg) return undefined
  return { ...bg, boxShadow: `inset 3px 0 0 0 ${r.level ? 'var(--color-down)' : 'var(--color-warn)'}` }
}

function subLine(s: Supplier): string {
  // 证件格按角色可能整键不发 (从严刀 D3②c) —— 缺键显 — 不显 undefined
  if (s.type === '个人') return `个人 · ${s.legalIdNo || '—'}`
  if (s.overseas) return `${s.usci || '—'} · 境外`
  return s.usci || '—'
}
</script>

<template>
  <div class="page-bounded">
    <div>
      <!-- 页面级动作钉页头默认槽最右 (页面模板统一线刀3: ToolRow 退役, 同钮同闸词面原样) -->
      <PageHeader
        v-if="!hasFilterRail"
        title="供应商管理"
      >
        <button
          v-if="auth.hasPoint(PT['supplier.edit'])"
          class="btn primary"
          @click="openInvite"
        >
          <Plus class="h-[15px] w-[15px]" /> 邀请供应商入驻
        </button>
      </PageHeader>

      <DataLoadBanner
        tag="suppliers"
        :retry="reloadList"
      />
    </div>

    <!-- 三类风险: 无一项要处理时整条不出现 (F107, SRC Suppliers.vue:121) ——
       满屏「0 家」的横幅等于每次进这一页先读一遍与己无关的话，台账被推到屏幕外;
       形态走展示件 Banner (手写横幅 utility 串禁绝) -->
    <Banner
      v-if="risk.warned.length || risk.short.length || risk.stranded.length || risk.changes.length"
      tone="warn"
    >
      <span v-if="risk.warned.length">
        <b>{{ risk.warned.length }}</b> 家材料临近到期或已过期（红色名称，过期不可新增结算/项目）
      </span>
      <span v-if="risk.warned.length && risk.short.length">
        ·
      </span>
      <span v-if="risk.short.length">
        <b>{{ risk.short.length }}</b> 家联系人不足 2 位（橙色标示）
      </span>
      <span v-if="(risk.warned.length || risk.short.length) && risk.stranded.length">
        ·
      </span>
      <span v-if="risk.stranded.length">
        <b>{{ risk.stranded.length }}</b> 家建了号从未登录过
      </span>
      <span v-if="(risk.warned.length || risk.short.length || risk.stranded.length) && risk.changes.length">
        ·
      </span>
      <!-- 待确认变更不是风险是待办: 用 accent 色与前三类分开; 行内「变更 N」红标同口径 -->
      <span
        v-if="risk.changes.length"
        class="text-accent"
      >
        <b>{{ risk.changes.length }}</b> 家信息变更等你确认（红色「变更 N」标示）
      </span>
    </Banner>

    <ListPane
      v-model:search="keyword"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="page"
      v-model:page-size="pageSize"
      header-filter
      :hide-top-bar="hasFilterRail"
      search-enabled
      search-placeholder="搜索…"
      :cols="supCols"
      :rows="view"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: SupViewRow) => r.s.id"
      :row-class="(r: SupViewRow) => rowClass(r.level, r.contacts)"
      :row-click="goDetail"
      min-width="min-w-[921px]"
      empty-text="没有符合条件的供应商"
      @act="onSupAct"
    >
      <template #cell-name="{ row }">
        <!-- 名称不做链接 (名称列链接退役, 页面模板统一线刀3): 整行点击进详情, 红名/蓝名色档照旧 -->
        <strong
          class="font-semibold"
          :class="nameClass(row.level)"
        >{{ row.s.name }}</strong>
        <!-- 待确认变更单数 (侧栏气泡/警示条同口径, 粒度=单): 点行进详情「信息变更」页签逐单处理 -->
        <NotifyBadge
          v-if="row.pend"
          class="ml-1 align-[2px]"
          :title="`${row.pend} 张信息变更单待商务确认`"
        >
          变更 {{ row.pend }}
        </NotifyBadge>
        <div class="mt-0.5 text-[11.5px] text-ink-3">
          {{ subLine(row.s) }}
        </div>
      </template>
      <template #cell-type="{ row }">
        <span
          v-if="row.s.type"
          class="tag-chip"
        >{{ row.s.type }}</span>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #cell-status="{ row }">
        <span
          class="badge"
          :class="row.s.status === SUPPLIER_STATES.active ? 'up' : 'mute'"
        >{{ row.s.status }}</span>
        <span
          v-if="row.s.deletePending"
          class="badge warn plain ml-1.5"
        >删除审核中</span>
      </template>
      <template #cell-contacts="{ row }">
        <div :class="row.contacts < 2 ? 'font-semibold text-down' : ''">
          {{ row.contacts }} 位联系人
        </div>
        <div
          class="mt-0.5 text-[11.5px]"
          :class="row.stranded ? 'text-down' : 'text-ink-3'"
        >
          {{ row.accounts }} 个账号<template v-if="row.stranded">
            · 从未登录
          </template>
        </div>
      </template>
      <template #cell-tags="{ row }">
        <!-- 派生 ∪ 申请 (F107); 只铺前 4 枚 —— 一家供应商十几个标签会把整行撑烂 -->
        <div
          v-if="row.tags.length"
          class="flex max-w-full flex-wrap gap-1.5"
        >
          <span
            v-for="t in row.tags.slice(0, 4)"
            :key="t"
            class="tag-chip"
            :class="{ derived: row.derived.has(t) }"
            :title="tagTitle(row.s, t)"
          >{{ t }}</span>
          <span
            v-if="row.tags.length > 4"
            class="text-[11.5px] text-ink-3"
          >+{{ row.tags.length - 4 }}</span>
        </div>
        <span
          v-else
          class="text-ink-3"
        >—</span>
      </template>
      <template #empty>
        <div class="text-[13px] font-semibold text-ink-2">
          没有符合条件的供应商
        </div>
        <div class="mt-1 text-[12px] text-ink-3">
          换个标签筛选试试
        </div>
      </template>
    </ListPane>

    <!-- 重发门户口令两段式弹窗 (F16, 照原站结构; 措辞按一次性 token 语义适配) -->
    <SupplierResendModal
      v-if="resendTarget"
      :sup="resendTarget"
      @close="resendTarget = null"
    />

    <MasterDeleteModal
      v-if="delTarget"
      v-model:open="delOpen"
      kind-label="供应商"
      :target-id="delTarget.id"
      :target-name="delTarget.name"
      :submit-fn="submitDelete"
      @submitted="onDeleteSubmitted"
    />

    <!-- 启用/停用确认 (与详情页同款: 标题/后果/钮词单源 supStatusConfirm; 取消钮走「再想想」) -->
    <ConfirmBox
      v-if="statusTarget && statusAct"
      :title="`${statusAct.word}供应商「${statusTarget.name}」？`"
      :consequence="statusAct.consequence"
      :ok-text="statusAct.word"
      cancel-text="再想想"
      :busy="statusBusy"
      @close="statusTarget = null"
      @ok="runStatusToggle"
    />

    <!-- 邀约抽屉(优化稿) — 壳收编通用 Drawer (Z3): 宽 560 / z-50 缺省 / 面板级滚动随壳原样 / 紧凑头 16px 统一进壳 20px 系 -->
    <Drawer
      v-if="inviteOpen"
      :open="inviteOpen"
      :title="inviteDone ? '邀请链接已生成' : '邀请供应商入驻'"
      size="sm"
      :dirty="inviteDirty"
      :busy="inviteBusy"
      @close="inviteOpen = false"
    >
      <template #subtitle>
        <template v-if="inviteDone">
          链接 7 天内有效、仅可使用一次
        </template>
      </template>

      <OaModalCard v-if="!inviteDone">
        <OaFormField
          label="供应商名称"
          required
          :error="inviteError"
        >
          <input
            v-model="inviteName"
            class="inp h-9 w-full rounded-[9px] px-3 text-[13px]"
            placeholder="如 杭州某某数据服务有限公司"
            @input="inviteError = ''"
            @keyup.enter="genInvite"
          >
        </OaFormField>
        <div class="mt-4 rounded-sm bg-accent-soft px-4 py-3 text-[12.5px] leading-[1.8] text-ink-2">
          供应商打开<b>一次性邀请链接</b>（7 天有效，链接不含口令），自行设置密码后填报全部信息。
        </div>
      </OaModalCard>

      <OaModalCard v-else>
        <div class="flex items-start gap-2.5 rounded-sm bg-up-soft px-4 py-3 text-[12.5px] leading-[1.8] text-up">
          <Check class="mt-[3px] h-4 w-4 shrink-0" />
          <span>主档 {{ inviteId }} 已建，登录账号已开通。把下面这条链接发给对方，对方打开后<b>自设密码</b>并填写自己的信息。</span>
        </div>
        <div class="mt-4">
          <div class="text-[12.5px] font-semibold text-ink-2">
            邀请链接 <span class="font-normal text-ink-3">（一次性 · 7 天有效 · 不含口令）</span>
          </div>
          <div class="mt-1.5 flex gap-2">
            <input
              ref="linkBox"
              :value="inviteUrl"
              readonly
              class="inp h-9 flex-1 rounded-[9px] bg-panel-2 px-3 font-mono text-[12px]"
            >
            <button
              class="btn"
              @click="copyLink"
            >
              <Copy class="h-[14px] w-[14px]" /> {{ copied ? '已复制' : '复制' }}
            </button>
            <button
              class="btn primary"
              @click="copyAll"
            >
              <Copy class="h-[14px] w-[14px]" /> 复制整段
            </button>
          </div>
        </div>
        <OaFormField
          class="mt-4"
          label="登录账号"
        >
          <input
            :value="inviteUser"
            readonly
            class="inp h-9 w-full rounded-[9px] bg-panel-2 px-3 font-mono text-[12.5px]"
          >
        </OaFormField>
      </OaModalCard>

      <template #footer-hint>
        <span
          v-if="inviteError && !inviteDone"
          class="text-[12.5px] font-semibold text-down"
        >{{ inviteError }}</span>
        <span
          v-else
          class="text-[12px] text-ink-3"
        >
          {{ inviteDone ? '关掉窗口后这条链接不再显示' : '名称不能与已有供应商重复' }}
        </span>
      </template>

      <template #footer>
        <div class="flex items-center justify-end gap-2">
          <button
            v-if="!inviteDone"
            class="btn"
            @click="inviteOpen = false"
          >
            <X class="h-[15px] w-[15px]" /> 取消
          </button>
          <button
            v-if="!inviteDone"
            class="btn primary"
            :disabled="inviteBusy"
            @click="genInvite"
          >
            {{ inviteBusy ? '建号中…' : '生成邀请链接' }}
          </button>
          <button
            v-else
            class="btn primary"
            @click="inviteOpen = false"
          >
            <X class="h-[15px] w-[15px]" /> 我已复制，关闭
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
