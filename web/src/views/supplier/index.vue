<script setup lang="ts">
// 供应商详情 — 对照 docs/shots/ref-supplier-detail.png 与 docs/dom/suppliers.md「详情页」(原站 12 页签; 「合同」页签 2026-11-07 下线, 现 11 签)
// 优化稿: 待供应商完善记录有「重发邀请」; diff 表全中文标签、证件号字符串直出(规避原站缺陷 1/2)
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useKeepAliveRefresh } from '@/composables/useKeepAliveRefresh'
import { useRoute } from 'vue-router'
import { Download, Eye, Info, KeyRound, Lock, Package, TriangleAlert, Unlock } from 'lucide-vue-next'
import PageHeader from '@/components/PageHeader.vue'
import PageTabs from '@/components/PageTabs.vue'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import MasterDeleteModal from '@/components/MasterDeleteModal.vue'
import ListPane from '@/components/ListPane.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'
import { usePaneJump } from '@/composables/usePaneJump'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import SupplierOverviewTab from '@/views/supplier/SupplierOverviewTab.vue'
import SupplierChangeDrawer from '@/components/SupplierChangeDrawer.vue'
import SupplierChangeTab from '@/components/SupplierChangeTab.vue'
import SupplierSettleTab from '@/components/SupplierSettleTab.vue'
import SupplierProjLogTab from '@/components/SupplierProjLogTab.vue'
import SupplierTagsTab from '@/components/SupplierTagsTab.vue'
import SupplierResendModal from '@/components/SupplierResendModal.vue'
import { fileSizeOfKb } from '@/utils/format'
import { toast } from '@/stores/toast'
import {
  SUPPLIERS,
  accountOf,
  ensureSuppliersBoot,
  refreshSuppliers,
  supStatusConfirm,
  toggleSupplierStatus,
  type Supplier,
  type SupplierAccount,
  type SupplierContact,
  type SupplierFile,
  type SupplierLog,
} from '@/data/suppliers'
import {
  MAT_LEAD_DAYS,
  matBadge,
  materialRows,
  supStatusBadge,
  type SupMatKey,
} from '@/biz/supplier';
import { CHANGE_STATES } from '@/biz/state-texts.gen';
import { SUPPLIER_STATES } from '@/biz/state-texts.gen';
import { loadApprovalUsers } from '@/data/approval'
import { supplierPersons } from '@/biz/people'
import { downloadLink, previewLink } from '@/biz/preview'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { applyMasterDelete } from '@/data/masterDelete'

// mode=supplier 时是门户「我的资料」形态: 无商务操作钮, 编辑抽屉改为提交变更申请(供应商发起 → 我方确认)
const props = defineProps<{ id?: string, mode?: 'admin' | 'supplier', first?: boolean }>()
const isSupplier = props.mode === 'supplier'
// P2 按钮闸 (刀5-F4): admin 形态「重发门户口令」「停用/启用」=supplier.edit (resend-invite/toggle)。
// 双形态坑: 本组件被门户 profile 页 (web/portal/src/views/profile) 以 mode=supplier 复用, 而门户
// main.ts 未装 pinia —— supplier 形态 auth 恒 undefined 不触 store (门户走归属轨不闸, 门户无角色点集),
// admin 形态才取 store 判点; 模板里 auth 仅出现在非 isSupplier 分支, 可选链兜底。
const auth = isSupplier ? undefined : useAuthStore()

const route = useRoute()
const id = String(props.id || route.params.id || '')
const rec = ref<Supplier | undefined>(SUPPLIERS.find((s) => s.id === id))

/** 写成功后同步引用: mock 轨是同一对象, API 轨已被 splice 换成重读行, 统一重 find */
function syncRec(): void {
  rec.value = SUPPLIERS.find((s) => s.id === id)
}

// 首屏兜一次换水 (API 轨): hydrate 整体换行后同步当前行; 门户首填等换水完成再兜一次开抽屉
// 警示条重试同路 (L23)
function reloadRec(): void {
  void ensureSuppliersBoot().then(() => {
    syncRec()
    if (props.first && !editOpen.value && rec.value?.status === SUPPLIER_STATES.pending) openEdit()
  })
}
// KeepAlive 露面真重拉 (进页即拉治理刀 2026-11-11): 原回调只跑已备忘 boot 形同缓存 (invoices
// 同款假接线) —— 首挂数据拉取走 onMounted 的 reloadRec 原路 (门户首填的自动展开抽屉是一次性
// 引导, 不随露面重跑; 裸 mount 测试 supplier-detail-tabs/banner 钉住该链), 这里跳过首挂,
// 再露面 refreshSuppliers 真发 GET 后同步当前行 + 确认段候选换水
let supSeen = false
useKeepAliveRefresh(() => {
  if (!supSeen) {
    supSeen = true
    return
  }
  void refreshSuppliers().then(() => syncRec())
  if (!isSupplier) void loadApprovalUsers().catch(() => {})
})
// 供应商确认段候选 = APPROVAL_USERS (2026-11-08 SYS_ACCOUNTS 退役刀): 进页即拉 (D4②); 供应商形态不拉候选
onMounted(() => {
  if (!isSupplier) void loadApprovalUsers().catch(() => {})
})
onMounted(reloadRec)

// 「合同」页签 2026-11-07 下线 (前端假台账: 发起/确认/作废只活在当前页、从不通知对方; 假入口清账), 12 → 11 签
// 样式统一刀3: 详情页概览居首 (三详情同构) —— 原「基础与资质」改名「概览」, 顶上加 KpiStrip 成看板形态
const TABS = [
  { key: 'base', label: '概览' },
  { key: 'materials', label: '材料有效期' },
  { key: 'change', label: '信息变更' },
  { key: 'contacts', label: '联系人' },
  { key: 'accounts', label: '收款账户' },
  { key: 'files', label: '资质附件' },
  { key: 'settle', label: '承接与结算' },
  { key: 'projlogs', label: '项目参与记录' },
  { key: 'tags', label: '能力标签' },
  { key: 'taxfiles', label: '完税凭证' },
  { key: 'changelogs', label: '变更日志' },
] as const
type TabKey = typeof TABS[number]['key']
/**
 * 深链页签：定向消息的 jump_url 是 `/supplier/{id}?tab=change`（U02 / 甲方口头①），
 * 点进来就该落在「信息变更」上，而不是让人自己再找页签。认不出的值退回默认页签，不白屏。
 */
const TAB_BY_QUERY: Record<string, TabKey> = { change: 'change' }
const active = shallowRef<TabKey>(TAB_BY_QUERY[String(route.query.tab ?? '')] ?? 'base')

// —— 字段字典(BASE_ROWS/QUAL_ROWS/BOOL_KEYS/fieldLabel/dispVal)在数据层, 视图只管渲染 ——

// —— 头部 ——
const subLine = computed(() => {
  const s = rec.value
  if (!s) return ''
  if (!s.type) return `编号 ${s.id} · 建档于 ${s.createdAt || '—'}`
  return [s.type, s.cat, s.regAddr, `${s.people} 人`].filter(Boolean).join(' · ')
})

const delPending = computed(() => Boolean(rec.value?.deletePending))
const deleteOpen = shallowRef(false)

/** 删除申请已提交: 重拉供应商行拿到 deletePending 锁态 */
function onDeleteSubmitted(): void {
  void refreshSuppliers().then(syncRec)
}

function submitDelete(id: string, reason: string): Promise<void> {
  return applyMasterDelete('supplier', id, reason)
}

const statusBusy = ref(false)
/**
 * 启用/停用确认 (F106): 这一格点下去改的是「这家还进不进候选」，原来是一点就翻。
 * 措辞（含取消那句「再想想」）单源在数据层 supStatusConfirm，视图只管摆。
 */
const statusOpen = ref(false)
const statusErr = ref('')
const statusAct = computed(() => (rec.value ? supStatusConfirm(rec.value.status) : null))

function openStatusConfirm(): void {
  statusErr.value = ''
  statusOpen.value = true
}

async function runStatusToggle(): Promise<void> {
  const s = rec.value
  if (!s || statusBusy.value) return
  statusBusy.value = true
  statusErr.value = ''
  const wasActive = s.status === SUPPLIER_STATES.active // toast 文案用翻转前的状态 (原地改后 s 已是新值)
  try {
    await toggleSupplierStatus(s.id)
    statusOpen.value = false
    syncRec()
    toast(wasActive ? '已停用，不再进候选' : '已启用，恢复进候选')
  } catch (e) {
    statusErr.value = e instanceof Error ? e.message : String(e)
    toast(statusErr.value, 'err')
  } finally {
    statusBusy.value = false
  }
}

// —— 材料有效期 ——
// 提前量、三档判定、剩余天数与状态徽标一律走 @/biz/supplier (F107): 这一件事同时被列表页与本页用到,
// 两处各写一遍就会出现「同一档在列表红名、点进详情显示正常」—— 而「材料过期受限」判的是同一次到期。
// 合同行 2026-11-07 撤: 合同台账无后端表 (假台账判「合同已过期」会错锁在合作档),
// 材料过期只看真材料 —— 与后端结算/加项目两闸 OaExpiryUtils(contractExpiry=null) 同口径。
const REMIND_LEAD_DAYS = MAT_LEAD_DAYS
/** 「到期时间来源」列 (合同行 2026-11-07 撤: 材料过期只看真材料, 与后端结算/加项目闸同口径) */
const MAT_SRC: Record<SupMatKey, string> = {
  credit: '上传日 + 3 个月（可改）',
  license: '主档营业执照有效期',
  legalId: '主档法人证件有效期',
}

/** 只读页签的字段行 (2026-10-30 并轨): 与抽屉同一条 fieldShown —— 2026-11-01 巨页续拆随「基础与资质」页签
 *  抽到 SupplierProfileTab, 这里只留材料有效期三行 (MAT_ROWS 喂受限/临近到期两条横幅, 必须留父)。 */

interface MatRowView { mat: string, exp: string, left: number | null, src: string, badge: { cls: string, text: string } }
const MAT_ROWS = computed<MatRowView[]>(() => {
  const s = rec.value
  if (!s) return []
  // 三行(信用报告 / 营业执照 / 法人证件)的行名与个人类型不出营业执照, 都在 biz 那一份里
  return materialRows(s).map((r) => {
    return { mat: r.label, exp: r.exp, left: r.left, src: MAT_SRC[r.k], badge: matBadge(r.left) }
  })
})

// ──── 三张页签小表 (OaTable 刀3批2: 详情页不挂视口帽, 无分页小列表迁后带统一分页〔批2 详情子表先例〕) ────
const matPage = shallowRef(1)
const matSize = shallowRef(20)
const matCols: OaCol<MatRowView>[] = [
  { key: 'mat', title: '材料', strong: true, filterType: 'enum' },
  { key: 'exp', title: '到期日', num: true, filterType: 'date', filterValue: (r) => r.exp || '', sortValue: (r) => r.exp || '', text: (r) => r.exp || '—' },
  { key: 'left', title: '剩余天数', num: true, filterType: 'num', filterValue: (r) => r.left, sortValue: (r) => r.left, text: (r) => String(r.left ?? '—') },
  { key: 'lead', title: '提醒提前量', filterType: 'enum', text: () => `${REMIND_LEAD_DAYS} 天` },
  { key: 'badge', title: '状态', filterType: 'enum', filterValue: (r) => r.badge.text, text: (r) => r.badge.text },
  { key: 'src', title: '到期时间来源', filterType: 'enum' },
]

const ctPage = shallowRef(1)
const ctSize = shallowRef(20)
const contactCols: OaCol<SupplierContact>[] = [
  { key: 'name', title: '姓名', strong: true, filterType: 'text' },
  { key: 'title', title: '职务', filterType: 'enum', filterValue: (c) => c.title || '', text: (c) => c.title || '—' },
  { key: 'phone', title: '手机号 / 登录账号', num: true, filterType: 'text', filterValue: (c) => c.phone || '', text: (c) => c.phone || '—' },
  { key: 'email', title: '邮箱', filterType: 'text', filterValue: (c) => c.email || '', text: (c) => c.email || '—' },
  { key: 'role', title: '对接角色', strong: true, filterType: 'enum' },
  { key: 'acct', title: '系统账号', filterType: 'enum', filterValue: (c) => contactAccount(c.name) || '未开通', text: (c) => contactAccount(c.name) || '未开通' },
]

const acctPage = shallowRef(1)
const acctSize = shallowRef(20)
const acctCols: OaCol<SupplierAccount>[] = [
  { key: 'bank', title: '收款银行', strong: true, filterType: 'enum' },
  { key: 'bankNo', title: '银行行号', num: true, filterType: 'text', filterValue: (a) => a.bankNo || '', text: (a) => a.bankNo || '—' },
  { key: 'acct', title: '收款人账号', num: true, filterType: 'text' },
  { key: 'holder', title: '开户名', filterType: 'enum' },
]

// —— 账号受限横幅 (F59): 与「材料有效期」页签 MAT_ROWS 同源现算, 取已过期材料 ——
// 本仓门户已裁「产量填报」(见 AGENTS), 故措辞去该字样只留「我的项目」
const blockedMats = computed(() => MAT_ROWS.value.filter((r) => r.left != null && r.left < 0))
// —— 临近到期横幅 (F60): 同源 MAT_ROWS, 取「临近到期」档(≤ 提前量且未过期) ——
const soonMats = computed(() => MAT_ROWS.value.filter((r) => r.badge.text === '临近到期'))


/** 待确认变更数: 页签角标/横幅/首填提示三处判据 (面板内展示用 reqs 另算, 同源 rec.changeReqs) */
const pendingCount = computed(() => (rec.value?.changeReqs ?? []).filter((q) => q.state === CHANGE_STATES.pending).length)
/** 页签角标: 「信息变更」那一格挂待确认数 */
const tabBadges = computed(() => TABS.map((t) => (t.key === 'change' ? pendingCount.value : undefined)))

// —— 变更日志: 两轨数组序不可靠(mock push 正序 / API 轨 id DESC), 视图按时间倒序排 ——
const logsDesc = computed(() => [...(rec.value?.logs ?? [])].sort((a, b) => b.at.localeCompare(a.at)))
const logPage = shallowRef(1)
const logSize = shallowRef(20)
const logCols: OaCol<SupplierLog>[] = [
  { key: 'field', title: '字段', type: 'badge', filterType: 'enum', tone: () => 'plain' },
  { key: 'from', title: '原值', filterType: 'text', filterValue: (l) => l.from || '', text: (l) => l.from || '—' },
  { key: 'to', title: '新值', filterType: 'text', filterValue: (l) => l.to || '', text: (l) => l.to || '—' },
  { key: 'at', title: '时间', num: true, filterType: 'date', filterValue: (l) => l.at || '', sortValue: (l) => l.at || '' },
  { key: 'who', title: '操作人', filterType: 'enum', filterValue: (l) => (isSupplier && l.who ? '我方' : l.who) || '', text: (l) => (isSupplier && l.who ? '我方' : l.who) },
]

// —— 概览签 KPI 带 (样式统一刀3, 看板形态) ——
// 数字全部取本页已有 computed (pendingCount / blockedMats / soonMats) 与行内字段, 不新造数据调用
const overviewKpi = computed<KpiStripItem[]>(() => {
  const s = rec.value
  if (!s) return []
  return [
    { label: '待确认变更', value: pendingCount.value, unit: '条', tone: pendingCount.value ? 'warn' : '', jump: { pane: 'change' } },
    { label: '已过期材料', value: blockedMats.value.length, unit: '项', tone: blockedMats.value.length ? 'down' : '', jump: { pane: 'materials' } },
    { label: '临近到期材料', value: soonMats.value.length, unit: '项', tone: soonMats.value.length ? 'warn' : '', jump: { pane: 'materials' } },
    { label: '联系人', value: s.contacts.length, unit: '位', jump: { pane: 'contacts' } },
    { label: '收款账户', value: s.accounts.length, unit: '个', jump: { pane: 'accounts' } },
  ]
})
/** KPI 下钻走 usePaneJump 单源 (与客户/项目详情同一做法); 各签无筛选字段, 补丁恒空 */
const { jump: onKpiPick } = usePaneJump({ pane: active, filters: {} })


// —— 重发门户口令 (F16 两段式弹窗 SupplierResendModal, 链接生成在组件内; 关闭时同步留痕后的行) ——
const resendOpen = ref(false)

/**
 * 这一档有没有门户账号 —— 判据与重发弹窗的账号下拉逐字同源 (createdAt ? accountOf(id) : '')。
 * 不能另起判据: 弹窗那边给不出可发的号、这边却把钮摆出来, 点进去就是一个只能选「请选择」的空抽屉。
 * SRC `SupplierDetail.vue:346`「建过号才给」：没账号那条路是「邀请建号」(在供应商列表)，不是重发。
 */
const supAcct = computed(() => (rec.value?.createdAt ? accountOf(rec.value.id) : ''))

function openResend(): void {
  resendOpen.value = true
}

/**
 * 首填 / 待确认两态 (SRC `biz/supplier.js firstFillHint` + `SupplierDetail.vue:314`)：
 * 只有「待供应商完善」这一档、且只有供应商本人看 —— 完善之前这家不进候选、不可入项目、不参与结算。
 *  'fill'   还没提交过 → 行内给「完善我的信息」钮 (SRC 同位)
 *  'review' 已提交等我方确认 → 告诉他在等谁，别让他再填一遍
 * 表单不自动弹 (SRC 2026-09-23 注释：一进页就弹、守卫又把待完善的钉在这页，刷新一次弹一次关不掉)。
 */
const fillState = computed<'fill' | 'review' | ''>(() => {
  if (!isSupplier || rec.value?.status !== SUPPLIER_STATES.pending) return ''
  return pendingCount.value ? 'review' : 'fill'
})


// —— 编辑抽屉: admin=商务直改(直接生效+留痕), supplier=提交变更申请(等我方确认) ——
// F139 抽出为独立组件 SupplierChangeDrawer.vue (门户首页「材料到期」就地打开同款)
const editOpen = ref(false)
function openEdit(): void {
  if (!rec.value) return
  editOpen.value = true
}

// 门户首填: 邀请链接落地后直接展开填写抽屉 (mock 轨 rec 同步可得; API 轨在 onMounted 换水后兜)
if (props.first && rec.value?.status === SUPPLIER_STATES.pending) openEdit()

// —— 联系人 ——
/** 这家名下的门户账号（按人）。系统账号列按联系人姓名逐个匹配用。
 *  与页头「重发门户口令」那条 `supAcct` 问的不是同一件事：那一枚问「这家有没有账号」，
 *  这一列问「这个人有没有账号」（SRC `SupplierDetail.vue:543-545` 也是两条）。 */
const supAccounts = computed(() => supplierPersons(id))

/** 这位联系人名下的登录账号；匹配不上就是没开通 */
function contactAccount(name: string): string {
  return supAccounts.value.find((a) => a.name === name)?.acct ?? ''
}

// —— 附件 ——
// 档案附件口径: 后端读写两侧统一 KB, 大小展示走 utils/format 的 fileSizeOfKb 单源

const FILE_GROUPS = [
  { key: 'licenseFiles', label: '营业执照' },
  { key: 'legalIdFrontFiles', label: '法人身份证·人像面' },
  { key: 'legalIdBackFiles', label: '法人身份证·国徽面' },
  { key: 'creditFiles', label: '信用报告' },
  { key: 'bases', label: '基地展示' },
  { key: 'otherFiles', label: '其他证件' },
] as const
const legacyFiles = computed(() => rec.value?.legacyFiles ?? [])

// 完税凭证 (刀3: 手写附件行换 OaTable; 页面模板统一刀3 下载列收编 actions 行钮 —— 原 #cell-dl
// 手写 <a> 直链在 cell 槽内触发 rowclick-policy 误咬, 历史元数据行 (path 空) 无钮同原判据)
const taxPage = shallowRef(1)
const taxSize = shallowRef(20)
const taxCols: OaCol<SupplierFile>[] = [
  { key: 'name', title: '文件名', strong: true, filterType: 'text' },
  { key: 'size', title: '大小', num: true, filterType: 'num', filterValue: (f) => f.size ?? 0, sortValue: (f) => f.size ?? 0, text: (f) => fileSizeOfKb(f.size) },
  { key: 'dl', title: '操作', type: 'actions', acts: (f) => [
    ...(previewLink(f) ? ([{ k: 'pv', t: '预览', icon: 'eye' }] as OaRowAct[]) : []),
    ...(downloadLink(f) ? ([{ k: 'dl', t: '下载', icon: 'download' }] as OaRowAct[]) : []),
  ] },
]

/** 行钮回抛: 预览/下载均走新窗直链 (settle/index.vue downloadInv 同款; 无实体件不出钮, 这里不用再判) */
function onTaxAct(f: SupplierFile, key: string): void {
  if (key === 'pv') window.open(previewLink(f), '_blank')
  else if (key === 'dl') window.open(downloadLink(f), '_blank')
}

</script>

<template>
  <div v-if="!rec">
    <div class="card card-pad text-center text-[13px] text-ink-3">
      未找到供应商
      <RouterLink
        class="ml-1 text-accent"
        to="/suppliers"
      >
        返回列表
      </RouterLink>
    </div>
  </div>

  <div v-else>
    <!-- 头部 (PageHeader 收编 2026-11-05; 返回链改小链接 2026-11-07): 按身份分流落 /portal 或 /suppliers, 状态徽标挂标题行 -->
    <!-- 页面级动作迁页头默认槽钉最右 (页面模板统一线刀3: ToolRow 退役, 显隐条件与词面原样) -->
    <PageHeader
      :title="rec.name"
      :back="isSupplier ? '/portal' : '/suppliers'"
      :back-text="isSupplier ? '返回门户' : '返回列表'"
      :subtitle="subLine"
    >
      <template #title-side>
        <span :class="supStatusBadge(rec)">{{ rec.status }}</span>
        <span
          v-if="delPending && !isSupplier"
          class="badge warn"
        >删除审核中</span>
      </template>
      <button
        v-if="isSupplier"
        class="btn primary"
        @click="openEdit"
      >
        {{ rec.status === SUPPLIER_STATES.pending ? '完善我的信息' : '提交变更申请' }}
      </button>
      <template v-else>
        <!-- F16: 停用/启用仅正式档; 「编辑」「发起合同」按原站新稿移除
             F103: 重发门户口令按「建过号才给」(SRC :346)，没号的人显灰字指回「邀请建号」那条路 -->
        <button
          v-if="supAcct && auth?.hasPoint(PT['supplier.edit'])"
          class="btn border-transparent bg-accent-soft text-accent hover:bg-accent-soft/70"
          :disabled="delPending"
          @click="openResend"
        >
          <KeyRound class="h-[14px] w-[14px]" /> 重发门户口令
        </button>
        <button
          v-if="rec.status !== SUPPLIER_STATES.pending && auth?.hasPoint(PT['supplier.edit'])"
          class="btn"
          :disabled="delPending"
          @click="openStatusConfirm"
        >
          <Unlock
            v-if="rec.status === SUPPLIER_STATES.disabled"
            class="h-[14px] w-[14px]"
          />
          <Lock
            v-else
            class="h-[14px] w-[14px]"
          />
          {{ rec.status === SUPPLIER_STATES.disabled ? '启用' : '停用' }}
        </button>
        <button
          v-if="auth?.hasPoint(PT['supplier.delete']) && !delPending"
          v-oa-tip="rec.status !== SUPPLIER_STATES.disabled ? '供应商须先停用才能申请删除' : ''"
          class="btn danger"
          :disabled="rec.status !== SUPPLIER_STATES.disabled"
          @click="deleteOpen = true"
        >
          申请删除
        </button>
      </template>
    </PageHeader>

    <Banner
      v-if="delPending && !isSupplier"
      tone="warn"
      class="mt-4"
    >
      删除审核中：该供应商及联系人/账户/附件等子表已锁定，暂不可修改
    </Banner>

    <!-- 横幅 (样式统一刀3: 横幅不进卡片, 浅底条直接铺) -->
    <div
      v-if="pendingCount && !isSupplier"
      class="mt-4 rounded-[10px] border border-warn/30 bg-warn-soft px-[18px] py-3 text-[13px] font-semibold text-warn"
    >
      有 {{ pendingCount }} 条供应商发起的信息变更申请待你确认，见「信息变更」页签
    </div>
    <!-- 首填/待确认两态 (F103, SRC :354-363)：待完善那一档的供应商本人才有，我方侧不出这两条 -->
    <div
      v-if="fillState === 'fill'"
      class="mt-4 flex gap-[10px] rounded-[10px] border border-warn/30 bg-warn-soft px-[18px] py-2.5 text-[12.5px] leading-[1.7] text-warn"
    >
      <TriangleAlert class="mt-[2px] h-4 w-4 shrink-0" />
      <div>
        你的资料<b class="font-semibold">还没有完善</b>，完善并经我方确认之后才能参与项目与结算。
        <button
          class="btn sm primary ml-2"
          @click="openEdit"
        >
          完善我的信息
        </button>
      </div>
    </div>
    <div
      v-else-if="fillState === 'review'"
      class="mt-4 flex gap-[10px] rounded-[10px] bg-accent-soft px-[18px] py-2.5 text-[12.5px] leading-[1.7] text-ink-2"
    >
      <Info class="mt-[2px] h-4 w-4 shrink-0 text-accent" />
      <div>你提交的资料<b class="font-semibold">正在等待我方确认</b>，确认后自动生效，不需要重复提交。</div>
    </div>
    <div
      v-if="blockedMats.length"
      class="mt-4 rounded-[10px] border border-warn/30 bg-warn-soft px-[18px] py-3 text-[12.5px] leading-[1.7] text-warn"
    >
      <b class="font-semibold">该供应商账号已受限</b>：{{ blockedMats.map((r) => `${r.mat}（${r.exp} 已过期）`).join('、') }}。 受限期间<b class="font-semibold">不能被添加进新项目、不能发起新的结算申请</b>（已在途的结算照常走完）， 「我的资料」可上传续期材料。续签 / 补交材料并更新到期日后自动恢复。
    </div>
    <div
      v-if="soonMats.length"
      class="mt-2 flex gap-[10px] rounded-[10px] border border-warn/30 bg-warn-soft px-[18px] py-2.5 text-[12.5px] leading-[1.7] text-warn"
    >
      <TriangleAlert class="mt-[2px] h-4 w-4 shrink-0" />
      <div>{{ soonMats.map((r) => `${r.mat} ${r.exp}，还有 ${r.left} 天到期`).join('；') }}。</div>
    </div>
    <div
      v-if="rec.contacts.length < 2"
      class="mt-2 rounded-[10px] border border-warn/30 bg-warn-soft px-[18px] py-2.5 text-[12.5px] text-warn"
    >
      <template v-if="isSupplier">
        联系人不足 2 位，请补充联系人 —— 每位联系人一个系统账号。
      </template>
      <template v-else>
        联系人只有 {{ rec.contacts.length }} 位，不足 2 位。 不阻断现有流程，请商务补录后为每位联系人开通账号。
      </template>
    </div>

    <div class="mt-4">
      <PageTabs
        :tabs="TABS"
        :active="active"
        :badges="tabBadges"
        @select="active = $event"
      >
        <!-- 域加载失败警示 (banner-pos §14 归位 2026-11-16): 默认槽第一子, 签行下、工具行之上 -->
        <DataLoadBanner
          tag="suppliers"
          :retry="reloadRec"
        />
        <!-- 0 概览 (看板形态: 子件 SupplierOverviewTab, 抽出后本页不再 KpiStrip 与表格壳共现) -->
        <SupplierOverviewTab
          v-if="active === 'base'"
          :kpis="overviewKpi"
          :rec="rec"
          @pick="onKpiPick"
        />

        <!-- 1 材料有效期 -->
        <ListPane
          v-else-if="active === 'materials'"
          v-model:page="matPage"
          v-model:page-size="matSize"
          header-filter
          :cols="matCols"
          :rows="MAT_ROWS"
          :row-key="(r: MatRowView) => r.mat"
        >
          <template #cell-badge="{ row }">
            <span :class="row.badge.cls">{{ row.badge.text }}</span>
          </template>
        </ListPane>

        <SupplierChangeTab
          v-else-if="active === 'change'"
          :rec="rec"
          :is-supplier="isSupplier"
          @changed="syncRec"
        />
        <!-- 3 联系人 -->
        <ListPane
          v-else-if="active === 'contacts'"
          v-model:page="ctPage"
          v-model:page-size="ctSize"
          header-filter
          :cols="contactCols"
          :rows="rec?.contacts ?? []"
          empty-text="暂无联系人"
        >
          <template #cell-acct="{ row }">
            <span
              v-if="contactAccount(row.name)"
              class="num"
            >{{ contactAccount(row.name) }}</span>
            <span
              v-else
              class="text-ink-3"
            >未开通</span>
          </template>
        </ListPane>

        <!-- 4 收款账户 -->
        <ListPane
          v-else-if="active === 'accounts'"
          v-model:page="acctPage"
          v-model:page-size="acctSize"
          header-filter
          :cols="acctCols"
          :rows="rec?.accounts ?? []"
          empty-text="还没有收款账户"
        />

        <!-- 5 资质附件 (内容签: 附件清单, 不接筛选不接 OaTable) -->
        <div
          v-else-if="active === 'files'"
          class="mt-4 flex flex-col gap-4"
        >
          <div
            v-for="g in FILE_GROUPS"
            :key="g.key"
            class="card card-pad"
          >
            <div class="text-[15px] font-bold">
              {{ g.label }}（{{ rec[g.key].length }}）
            </div>
            <div
              v-if="!rec[g.key].length"
              class="mt-2 text-[12.5px] text-ink-3"
            >
              还没有上传
            </div>
            <div
              v-for="(file, i) in rec[g.key]"
              :key="i"
              class="mt-2 flex items-center gap-3 rounded-[9px] bg-panel-2 px-3 py-2.5 text-[12.5px]"
            >
              <span class="min-w-0 flex-1 truncate">{{ file.name }}</span>
              <span class="shrink-0 text-ink-3">{{ fileSizeOfKb(file.size) }}</span>
              <!-- 双钮 (2026-12-22 预览单源): 可预览「预览」+「下载」(预览排前), 不可预览仅「下载」; 无实体件不出钮 -->
              <template v-if="downloadLink(file)">
                <a
                  v-if="previewLink(file)"
                  class="btn sm shrink-0"
                  :href="previewLink(file)"
                  target="_blank"
                  rel="noopener"
                >
                  <Eye class="h-[13px] w-[13px]" /> 预览
                </a>
                <a
                  class="btn sm shrink-0"
                  :href="downloadLink(file)"
                  target="_blank"
                  rel="noopener"
                >
                  <Download class="h-[13px] w-[13px]" /> 下载
                </a>
              </template>
            </div>
          </div>
          <div
            v-if="legacyFiles.length"
            class="card card-pad"
          >
            <div class="text-[15px] font-bold">
              历史登记附件
            </div>
            <div
              v-for="(file, i) in legacyFiles"
              :key="i"
              class="mt-2 text-[12.5px] text-ink-2"
            >
              {{ file.name }}
            </div>
          </div>
        </div>

        <SupplierSettleTab
          v-else-if="active === 'settle'"
          :id="id"
          :is-supplier="isSupplier"
        />
        <!-- 7 项目参与记录 (F20: 系统自动汇总表, 参与期间/累计现算 + 合计行) -->
        <SupplierProjLogTab
          v-else-if="active === 'projlogs'"
          :id="id"
        />

        <SupplierTagsTab
          v-else-if="active === 'tags'"
          :id="id"
          :rec="rec"
        />

        <!-- 9 完税凭证 -->
        <ListPane
          v-else-if="active === 'taxfiles'"
          v-model:page="taxPage"
          v-model:page-size="taxSize"
          header-filter
          :cols="taxCols"
          :rows="rec.taxFiles"
          empty-text="还没有上传完税凭证"
          @act="onTaxAct"
        >
          <template #empty>
            <div class="mx-auto grid h-12 w-12 place-items-center rounded-[12px] bg-accent-soft">
              <Package class="h-6 w-6 text-accent" />
            </div>
            <div class="mt-3 text-[13.5px] font-bold">
              还没有上传完税凭证
            </div>
            <div class="mt-1.5 text-[12.5px] text-ink-3">
              需要时由供应商在门户上传
            </div>
          </template>
        </ListPane>

        <!-- 10 变更日志 -->
        <ListPane
          v-else-if="active === 'changelogs'"
          v-model:page="logPage"
          v-model:page-size="logSize"
          header-filter
          :cols="logCols"
          :rows="logsDesc"
          empty-text="暂无留痕"
        />
      </PageTabs>
    </div>


    <!-- 启用/停用确认 (F106, K2: 自绘居中壳收编 ConfirmBox; 取消钮走「再想想」缺省文案) -->
    <ConfirmBox
      v-if="statusOpen && statusAct"
      :title="`${statusAct.word}供应商「${rec?.name}」？`"
      :consequence="statusAct.consequence"
      :ok-text="statusAct.word"
      cancel-text="再想想"
      :busy="statusBusy"
      @close="statusOpen = false"
      @ok="runStatusToggle"
    >
      <div
        v-if="statusErr"
        class="mt-3 text-[12.5px] font-semibold text-down"
      >
        {{ statusErr }}
      </div>
    </ConfirmBox>

    <!-- 重发门户口令两段式弹窗 (F16, 与列表页行尾钮共用; 措辞按一次性 token 语义适配) -->
    <SupplierResendModal
      v-if="resendOpen && rec"
      :sup="rec"
      @close="resendOpen = false; syncRec()"
    />

    <!-- 供应商主档编辑抽屉 (F139 抽出为独立组件: 门户首页「材料到期」就地打开同款) -->
    <SupplierChangeDrawer
      v-if="editOpen && rec"
      :s="rec"
      :for-supplier="isSupplier"
      @close="editOpen = false"
      @saved="syncRec"
    />

    <MasterDeleteModal
      v-if="rec && !isSupplier"
      v-model:open="deleteOpen"
      kind-label="供应商"
      :target-id="rec.id"
      :target-name="rec.name"
      :submit-fn="submitDelete"
      @submitted="onDeleteSubmitted"
    />
  </div>
</template>
