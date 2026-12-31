<script setup lang="ts">
// 结算管理 (F64, B7 裁决) — 门户结算页重构为原站页签式, 推翻 unit⑤ 单页两区块
// 对照 docs/shots/sync/sync-ref-portal-settle.png / -settle-bills.png:
// 页签① 结算申请 = 搜索+状态/周期筛选 + 7 列表(0924-01#8 五列移明细展开行, 与主门户同一张表) + 合计行 + 旧式分页(每页 10)
// 页签② 结算单 = 合成一张表 10 列 + 状态/月份筛选 + 合计行 + 旧式分页
// 数据仍读写 src/data/settles.ts 单源, 供应商动作沿用 passApply/rejectApply/billUpload 既有签名
// 词面/筛选/动作判据一律吃 biz/settlePortal (供应商视角五态/九态), 内部链词不出现在本页
import { computed, onMounted, ref, shallowRef } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { FileUp, Info, Package, X } from 'lucide-vue-next'
import {
  applyTotal,
  billUnpaid,
  nonPdf,
  pendingGeneration,
  uploadWhy,
} from '@/biz/settle'
import { applyPortalStatus, applyPortalTone, billPortalHint, billPortalStatus, billPortalTone } from '@/biz/settlePortal'
import { APPLY_STATES } from '@/biz/state-texts.gen'
import { SETTLE_API_ON, SETTLE_APPLIES, SETTLE_BILLS, billUpload, downloadBillDoc, ensureSettlesBoot, passApply, projName, rejectApply, withdrawBill } from '@/data/settles'
import { toast } from '@/stores/toast'
import type { SettleApply, SettleBill } from '@/data/settles'
import { ensureSuppliersBoot, SUPPLIERS } from '@/data/suppliers'
import ConfirmBox from '@/components/ConfirmBox.vue'
import DataLoadBanner from '@/components/DataLoadBanner.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import { downloadLink, previewLink } from '@/biz/preview'
import BillGenModal from './BillGenModal.vue'
import Tabs from '@/components/Tabs.vue'
import ListPane from '@/components/ListPane.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { loadSession } from '../../session'
import { holdsPoint, sessionPoints } from '../../data'
import { PT } from '@/permPoints'
import { money } from '@/utils/format'
import { moneySum } from '@/biz/money'
import { uploadAttach } from '@/data/attach'

const session = loadSession()
const rec = computed(() => SUPPLIERS.find((s) => s.id === session?.sid))
/** 操作人留痕: 档案主对接人, 无则公司名(门户读不到主站 session, who 显式传给数据层) */
const who = computed(() => rec.value?.contacts.find((c) => c.main)?.name || rec.value?.name || session?.name || '')

// 首屏兜一次换水 (API 轨): 登录页阶段模块自发的 bootstrap 多半 401, 这里带会话重试
const route = useRoute()
const router = useRouter()
onMounted(() => {
  // 结算与供应商台账一起等齐：快捷成单弹窗同时吃可结算申请与供应商档案/收款账户
  const boot = Promise.all([ensureSettlesBoot(), ensureSuppliersBoot()])
  void boot.catch(() => {})
  void sessionPoints().then((p) => { points.value = p }).catch(() => {})
  // 首页「可发起结算单」待办卡直达: ?tab=bill 落结算单页签, ?gen=1 两份台账就绪后自动开发起弹窗
  // (读完即清 query, 防刷新重复弹窗; 手法与主站 ?tab=bill 老链接同款)
  const q = route.query
  if (q.tab === 'bill' || q.tab === '1') tab.value = 1
  if (q.gen === '1') {
    void boot.then(() => { genOpen.value = true }).catch(() => {})
  }
  if (q.tab || q.gen) void router.replace({ path: '/portal/settle', query: {} })
})

const tick = ref(0)
function bump(): void { tick.value += 1 }
const msg = ref('')
const actErr = ref('')

/** 会话功能点 (带 `act:` 前缀的原样点串): 门户登录响应不带, 挂载后问一次 /auth/me。
 *  越权按钮显隐吃它 —— /api/settle/reject 独占 settle.reject (供应商自 V343 起授该点), 无点不渲染。
 *  mock 轨恒放行 (与主站 hasPoint 同律: 该轨没有权限上下文, 也没有服务端闸可撞) */
const points = ref<string[]>([])
const hasPoint = (p: string): boolean => !SETTLE_API_ON || holdsPoint(points.value, p)
const tab = ref(0)

// —— 发起结算单 (2026-10-20 拍板: 发起权单源供应商, 门户是唯一入口) ——
const genOpen = ref(false)
/** 自己名下有「已审批通过且未挂单」的申请才显按钮 (分组规则 biz 单源 pendingGeneration) */
const canGen = computed(() => {
  void tick.value
  return !!session?.sid && pendingGeneration(SETTLE_APPLIES, SETTLE_BILLS, session.sid).length > 0
})
function onGenSaved(ids: string[]): void {
  bump()
  msg.value = `${ids.join('、')}：已发起，待我方受理后请你上传盖章件与发票`
}

function fileSize(b: number): string {
  return b < 1024 ? `${b} B` : `${Math.max(1, Math.round(b / 1024))} KB`
}
// 结算单状态徽标色档单源 biz/settlePortal billPortalTone (供应商九态)
// —— 页签① 结算申请 ——
const myApplies = computed(() => {
  void tick.value
  return SETTLE_APPLIES.filter((a) => a.sup === session?.sid && a.state !== APPLY_STATES.draft)
})
const aKeyword = ref('')
const aBase = computed(() => {
  const q = aKeyword.value.trim().toLowerCase()
  if (!q) return myApplies.value
  return myApplies.value.filter((a) =>
    a.id.toLowerCase().includes(q)
    || a.pm.toLowerCase().includes(q)
    || projName(a.proj).toLowerCase().includes(q)
    || (a.supplierName || a.sup).toLowerCase().includes(q))
})
const aPage = shallowRef(1)
const aPageSize = shallowRef(10)
// 详情弹窗与主站同一组件 (SettleDetailModal): 超大居中宽弹窗 + 统一 9 列明细表 + 单节点确认条
// 门户 main.ts 未装 pinia, 组件走 portal 形态不触 auth store; 动作按供应商状态「待确认」直接给
const applyDetailId = ref('')
const applyDetail = computed(() => SETTLE_APPLIES.find((a) => a.id === applyDetailId.value) ?? null)
const applyDetailActable = computed(() => {
  const d = applyDetail.value
  return !!d && applyPortalStatus(d) === '待确认'
})
function openApplyDetail(a: SettleApply): void {
  applyDetailId.value = a.id
}
async function confirmFromDetail(note = ''): Promise<void> {
  const a = applyDetail.value
  if (a) await doConfirm(a, note)
}
async function rejectFromDetail(note = ''): Promise<void> {
  const a = applyDetail.value
  if (!a) return
  const clean = note.trim()
  if (!clean) {
    openReject(a)
    return
  }
  const raw = SETTLE_APPLIES.find((x) => x.id === a.id)
  if (!raw || rejectBusy.value) return
  rejectBusy.value = true
  actErr.value = ''
  try {
    await rejectApply(raw, clean, who.value)
    msg.value = `${raw.id}：已驳回 —— 退回我方发起人，修改后会重新发起`
    bump()
  } catch (e) {
    actErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    rejectBusy.value = false
  }
}

// —— 页签② 结算单 ——
const myBills = computed(() => {
  void tick.value
  return SETTLE_BILLS.filter((b) => b.sup === session?.sid)
})
const bKeyword = ref('')
const bBase = computed(() => {
  const q = bKeyword.value.trim().toLowerCase()
  if (!q) return myBills.value
  return myBills.value.filter((b) =>
    b.id.toLowerCase().includes(q)
    || (b.supplierName || b.sup).toLowerCase().includes(q)
    || b.payer.toLowerCase().includes(q))
})
const bPage = shallowRef(1)
const bPageSize = shallowRef(10)
const unpaidOf = (b: SettleBill): number => billUnpaid(b)

// —— 供应商动作 (unit⑤ 既有写链原样保留) ——
const confirmBusy = ref('')
async function doConfirm(a: SettleApply, note = ''): Promise<void> {
  const raw = SETTLE_APPLIES.find((x) => x.id === a.id)
  if (!raw || confirmBusy.value) return
  confirmBusy.value = raw.id
  actErr.value = ''
  try {
    const before = raw.state
    await passApply(raw, who.value, note)
    // API 轨回灌是 splice 换行: 重 find 拿推进后的状态 (mock 轨原地 mutate, 同样命中)
    const now = SETTLE_APPLIES.find((x) => x.id === raw.id)
    // 多家批只标本家确认、状态未推进时不写「当前状态 →」, 免得读成已进下一格
    msg.value = now && now.state !== before
      ? `${raw.id}：已确认，当前状态 →「${applyPortalStatus(now)}」，接下来由我方受理`
      : `${raw.id}：已确认，待同批次供应商全部确认后由我方受理`
    bump()
  } catch (e) {
    actErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    confirmBusy.value = ''
  }
}

const rejectId = ref('')
const rejectNote = ref('')
const rejectErr = ref('')
const rejectBusy = ref(false)
function openReject(a: SettleApply): void {
  rejectId.value = a.id
  rejectNote.value = ''
  rejectErr.value = ''
}
async function doReject(): Promise<void> {
  const note = rejectNote.value.trim()
  if (!note) {
    rejectErr.value = '驳回意见必填 —— 我方发起人照意见修改后重提'
    return
  }
  const raw = SETTLE_APPLIES.find((x) => x.id === rejectId.value)
  if (!raw || rejectBusy.value) return
  rejectBusy.value = true
  rejectErr.value = ''
  try {
    await rejectApply(raw, note, who.value)
    rejectId.value = ''
    msg.value = `${raw.id}：已驳回 —— 退回我方发起人，修改后会重新发起`
    bump()
  } catch (e) {
    rejectErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    rejectBusy.value = false
  }
}

// ──── 页签① 表格 (ADR 0018 表头合并排序筛选与交叉分面联动; 客户端切片不传 :total) ────
const applyCols: OaCol<SettleApply>[] = [
  { key: 'proj', title: '项目', filterType: 'enum', text: (a) => projName(a.proj), filterValue: (a) => projName(a.proj), sortValue: (a) => projName(a.proj), tdClass: 'max-w-[200px] truncate' },
  { key: 'sup', title: '供应商', filterType: 'enum', text: (a) => a.supplierName || a.sup, filterValue: (a) => a.supplierName || a.sup, sortValue: (a) => a.supplierName || a.sup },
  { key: 'month', title: '结算周期', tdClass: 'num', filterType: 'month', filterValue: (a) => a.month, sortValue: (a) => a.month },
  { key: 'payMonth', title: '付款月份', tdClass: 'num', filterType: 'month', filterValue: (a) => a.payMonth, sortValue: (a) => a.payMonth },
  { key: 'amount', title: '金额合计(元)', num: true, strong: true, filterType: 'num', text: (a) => money(applyTotal(a)), filterValue: (a) => applyTotal(a), sortValue: (a) => applyTotal(a) },
  { key: 'pm', title: '发起人', filterType: 'enum', filterValue: (a) => a.pm, sortValue: (a) => a.pm },
  { key: 'state', title: '状态', filterType: 'enum', filterValue: (a) => applyPortalStatus(a), sortValue: (a) => applyPortalStatus(a) },
  { key: 'op', title: '', type: 'actions', width: 'w-px', acts: applyActs },
]

const {
  colFilters: aColFilters,
  sort: aSort,
  filteredRows: applyFiltered,
  conflictCols: aConflictCols,
  facetLoader: aFacetLoader,
  hasActiveColFilters: aHasActiveColFilters,
  filterEpoch: aFilterEpoch,
  clearColFilters: clearApplyColFilters,
} = useTableHeaderFilter(() => aBase.value, () => applyCols, {
  topFilterKey: () => aKeyword.value,
})
const hasAnyApplyFilter = computed(() => aKeyword.value.trim() !== '' || aHasActiveColFilters.value)
const applyTotalSum = computed(() => moneySum(applyFiltered.value.map((a) => applyTotal(a))))
function resetApplyFilters(): void {
  aKeyword.value = ''
  clearApplyColFilters()
}

/** 行钮: 详情常显; 待确认行出「驳回 / 确认无误」(busy 词面与 disabled 进 acts, 形态照原);
 *  「驳回」还会过权限点: /api/settle/reject 独占 settle.reject (V343 起供应商持有) */
function applyActs(a: SettleApply): OaRowAct[] {
  const out: OaRowAct[] = [{ k: 'detail', t: '详情', icon: 'eye' }]
  const st = applyPortalStatus(a)
  if (st === '已确认') {
    out.push({ k: 'confirmed', t: '已确认', icon: 'check', disabled: true })
  } else if (st === '待确认') {
    if (hasPoint(PT['settle.reject'])) out.push({ k: 'reject', t: '驳回', icon: 'x' })
    out.push({ k: 'confirm', t: confirmBusy.value === a.id ? '确认中…' : '确认无误', icon: 'check', primary: true, disabled: confirmBusy.value === a.id })
  }
  return out
}

function onApplyAct(a: SettleApply, k: string): void {
  if (k === 'detail') openApplyDetail(a)
  else if (k === 'reject') openReject(a)
  else if (k === 'confirm') void doConfirm(a)
}

// ──── 页签② 结算单表 (ADR 0018 表头合并排序筛选与交叉分面联动; 客户端切片不传 :total;
//      10 列百分比定宽 + .tbl-wide 固定布局, 长文案省略 + v-oa-tip 悬浮; 状态词面单源 biz/settlePortal) ────
const billCols: OaCol<SettleBill>[] = [
  { key: 'id', title: '结算单号', strong: true, width: 'w-[10%]', tdClass: 'num', filterType: 'text', filterValue: (b) => b.id, sortValue: (b) => b.id },
  { key: 'sup', title: '供应商', width: 'w-[12%]', tdClass: 'truncate', tip: (b) => b.supplierName || b.sup, text: (b) => b.supplierName || b.sup, filterType: 'enum', filterValue: (b) => b.supplierName || b.sup, sortValue: (b) => b.supplierName || b.sup },
  { key: 'payer', title: '打款公司', width: 'w-[7%]', tdClass: 'truncate', tip: (b) => b.payer, filterType: 'enum' },
  { key: 'payMonth', title: '付款月份', width: 'w-[8%]', tdClass: 'truncate num', tip: (b) => b.payMonth, filterType: 'month', filterValue: (b) => b.payMonth, sortValue: (b) => b.payMonth },
  { key: 'applies', title: '关联申请', num: true, width: 'w-[5%]', tdClass: 'truncate', tip: (b) => `${b.applies.length} 张`, text: (b) => `${b.applies.length} 张`, filterType: 'num', filterValue: (b) => b.applies.length, sortValue: (b) => b.applies.length },
  { key: 'amount', title: '金额(元)', num: true, strong: true, width: 'w-[9%]', filterType: 'num', text: (b) => money(b.amount), filterValue: (b) => b.amount, sortValue: (b) => b.amount },
  { key: 'batch', title: '拆批(月中 / 月末)', num: true, width: 'w-[9%]', tdClass: 'truncate text-[12px]', tip: (b) => `${money(b.mid)} / ${money(b.end)}${b.batchNote ? ` · ${b.batchNote}` : ''}`, filterType: 'text', filterValue: (b) => `${money(b.mid)} / ${money(b.end)}${b.batchNote ? ` ${b.batchNote}` : ''}`, sortValue: (b) => b.mid + b.end },
  { key: 'files', title: '材料', width: 'w-[12%]', tdClass: 'truncate text-[12px] text-ink-2', tip: (b) => b.stampFiles.length || b.invFiles.length ? `盖章件 ${b.stampFiles.length} 份 · 发票 ${b.invFiles.length} 张` : '未上传', filterType: 'enum', filterValue: (b) => (b.stampFiles.length || b.invFiles.length ? `盖章件${b.stampFiles.length}份 · 发票${b.invFiles.length}张` : '未上传') },
  { key: 'state', title: '当前状态', width: 'w-[13%]', tdClass: 'truncate', tip: (b) => billPortalHint(b) ? `${billPortalStatus(b.state)} · ${billPortalHint(b)}` : billPortalStatus(b.state), filterType: 'enum', filterValue: (b) => billPortalStatus(b.state), sortValue: (b) => billPortalStatus(b.state) },
  { key: 'op', title: '', width: 'w-[15%]', filterable: false, sortable: false },
]

const {
  colFilters: bColFilters,
  sort: bSort,
  filteredRows: billFiltered,
  conflictCols: bConflictCols,
  facetLoader: bFacetLoader,
  hasActiveColFilters: bHasActiveColFilters,
  filterEpoch: bFilterEpoch,
  clearColFilters: clearBillColFilters,
} = useTableHeaderFilter(() => bBase.value, () => billCols, {
  topFilterKey: () => bKeyword.value,
})
const hasAnyBillFilter = computed(() => bKeyword.value.trim() !== '' || bHasActiveColFilters.value)
const billTotalSum = computed(() => moneySum(billFiltered.value.map((b) => b.amount)))
function resetBillFilters(): void {
  bKeyword.value = ''
  clearBillColFilters()
}

type UpFile = { id: string, name: string, size: number, type: string, path?: string }
const upBill = ref<SettleBill | null>(null)
const stampFiles = ref<UpFile[]>([])
const invFiles = ref<UpFile[]>([])
const upErr = ref('')
function openUpload(b: SettleBill): void {
  upBill.value = b
  stampFiles.value = []
  invFiles.value = []
  upErr.value = ''
}
function addFiles(which: 'stamp' | 'inv'): void {
  document.getElementById(`portal-${which}-input`)?.click()
}
async function onFiles(e: Event, which: 'stamp' | 'inv'): Promise<void> {
  const inp = e.target as HTMLInputElement
  const picked = [...(inp.files ?? [])]
  inp.value = ''
  upErr.value = ''
  // accept 只是选择框的过滤建议（切到「所有文件」就绕过去了），按扩展名再判一次
  const bad = nonPdf(picked)
  if (bad.length) upErr.value = `盖章件与发票只收 PDF（${bad.map((f) => f.name).join('、')} 不是）`
  // 真实文件先落盘拿相对路径, 再随 bill-upload 的附件项入库 (E5; mock 轨不发请求, path 为空)
  const queue = picked.filter((x) => !bad.includes(x))
  for (const [i, f] of queue.entries()) {
    upProg.value = `${i + 1}/${queue.length}`
    try {
      const meta = await uploadAttach(SETTLE_API_ON, 'settle', f)
      const item: UpFile = { id: `f${Math.random().toString(36).slice(2, 10)}`, ...meta }
      if (which === 'stamp') stampFiles.value.push(item)
      else invFiles.value.push(item)
    } catch (err) {
      upErr.value = `文件上传失败：${err instanceof Error ? err.message : String(err)}`
    }
  }
  upProg.value = ''
}
function rmFile(which: 'stamp' | 'inv', id: string): void {
  if (which === 'stamp') stampFiles.value = stampFiles.value.filter((f) => f.id !== id)
  else invFiles.value = invFiles.value.filter((f) => f.id !== id)
}
/** 多文件顺序传进度 (FX8): 空串=闲, '2/5'=正在传第 2 个, 按钮显「上传中 2/5…」; 与 upBusy(提交)分开 */
const upProg = ref('')
const upBusy = ref(false)
async function doUpload(): Promise<void> {
  if (!upBill.value || upBusy.value || upProg.value) return
  // 差什么当场说出来（BR-BILL-1）：按钮不置灰，点了把 uploadWhy 的理由摆在弹窗里
  upErr.value = uploadWhy(stampFiles.value, invFiles.value)
  if (upErr.value) return
  const raw = SETTLE_BILLS.find((x) => x.id === upBill.value?.id)
  if (!raw) return
  upBusy.value = true
  upErr.value = ''
  try {
    await billUpload(raw, { stamps: stampFiles.value, invs: invFiles.value }, who.value)
    msg.value = `${raw.id}：已上传盖章件 ${stampFiles.value.length} 份 + 发票 ${invFiles.value.length} 份并确认，结算单 →「材料已提交」`
    upBill.value = null
    bump()
  } catch (e) {
    upErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    upBusy.value = false
  }
}
/** 下载原件: 服务端按 Word 模板现填 .docx (与主站同一接口), 业务流照旧: 下载→打印盖章→回传盖章件 */
async function downloadOriginal(b: SettleBill | null): Promise<void> {
  if (!b) return
  try {
    await downloadBillDoc(b)
    toast('已下载原件，打印盖章后作为盖章件回传')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  }
}

// —— 撤回结算单 (仅「已发起」窗口): 纯确认走 ConfirmBox, 成功后单据留档「已退回」、申请释放 ——
const withdrawTarget = shallowRef<SettleBill | null>(null)
const withdrawBusy = shallowRef(false)
function openWithdraw(b: SettleBill): void {
  withdrawTarget.value = b
}
async function doWithdraw(): Promise<void> {
  const target = withdrawTarget.value
  if (!target || withdrawBusy.value) return
  const raw = SETTLE_BILLS.find((x) => x.id === target.id)
  if (!raw) return
  withdrawBusy.value = true
  actErr.value = ''
  try {
    await withdrawBill(raw, who.value)
    withdrawTarget.value = null
    msg.value = '已撤回：单据作废，关联申请已回到可发起状态'
    bump()
  } catch (e) {
    actErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    withdrawBusy.value = false
  }
}

// 结算单详情抽屉与主门户同一组件 (SettleBillDetailModal): kv 摘要 + 材料/发票 + 单据行 + 关联申请 + 留痕 + 五节点时间轴
const billDetailId = ref('')
const billDetail = computed(() => SETTLE_BILLS.find((b) => b.id === billDetailId.value) ?? null)
function openBillDetail(b: SettleBill): void {
  billDetailId.value = b.id
}
function downloadInvoices(b: SettleBill): void {
  for (const f of b.invFiles) {
    const href = downloadLink(f)
    if (href) window.open(href, '_blank')
  }
}
function downloadDetailWord(): void {
  if (billDetail.value) void downloadOriginal(billDetail.value)
}
function downloadDetailInvoices(): void {
  if (billDetail.value) downloadInvoices(billDetail.value)
}
</script>

<template>
  <div class="page-bounded">
    <!-- L24 换水失败显式化: 真轨 boot 失败不再吞错回落种子 (suppliers 域警示条在壳上) -->
    <DataLoadBanner
      tag="settles"
      :retry="() => void ensureSettlesBoot()"
    />

    <div
      v-if="msg"
      class="rounded-[9px] bg-info-soft px-4 py-2.5 text-[12.5px] font-semibold text-accent"
    >
      {{ msg }}
    </div>
    <div
      v-if="actErr"
      class="rounded-[9px] bg-down-soft px-4 py-2.5 text-[12.5px] font-semibold text-down"
    >
      {{ actErr }}
    </div>

    <Tabs
      v-model="tab"
      :tabs="['结算申请', '结算单']"
      class="flex-none"
    />

    <!-- ① 结算申请 -->
    <div
      v-if="tab === 0"
      class="flex min-h-0 flex-1 flex-col gap-4"
    >
      <ListPane
        v-model:search="aKeyword"
        v-model:col-filters="aColFilters"
        v-model:sort="aSort"
        v-model:page="aPage"
        v-model:page-size="aPageSize"
        header-filter
        search-enabled
        search-placeholder="搜索…"
        :cols="applyCols"
        :rows="applyFiltered"
        :facet-loader="aFacetLoader"
        :conflict-cols="aConflictCols"
        :filter-epoch="aFilterEpoch"
        :row-key="(a: SettleApply) => a.id"
        empty-text="还没有结算申请"
        @act="onApplyAct"
        @reset="resetApplyFilters"
      >
        <template #cell-state="{ row }">
          <span
            class="badge"
            :class="applyPortalTone(applyPortalStatus(row))"
          >{{ applyPortalStatus(row) }}</span>
        </template>
        <template #empty>
          <div
            v-if="hasAnyApplyFilter"
            class="py-6 text-center text-[12.5px] text-ink-3"
          >
            <div>没有符合条件的结算申请</div>
            <button
              type="button"
              class="btn warn mt-2.5"
              @click="resetApplyFilters"
            >
              清空全部筛选
            </button>
          </div>
          <div
            v-else
            class="grid justify-items-center px-6 py-12 text-center"
          >
            <div class="grid h-11 w-11 place-items-center rounded-[12px] bg-accent-soft text-accent">
              <Package class="h-5 w-5" />
            </div>
            <div class="mt-3 text-[13.5px] font-semibold text-ink">
              还没有结算申请
            </div>
            <div class="mt-1 max-w-[40ch] text-[12.5px] leading-[1.7] text-ink-3">
              按「项目 + 供应商 + 月份」发起
            </div>
          </div>
        </template>
        <template #foot>
          <tr>
            <td
              colspan="4"
              class="font-bold text-ink"
            >
              合计
            </td>
            <td class="num font-bold">
              {{ money(applyTotalSum) }}
            </td>
            <td colspan="3" />
          </tr>
        </template>
      </ListPane>
    </div>

    <!-- ② 结算单 -->
    <div
      v-else
      class="flex min-h-0 flex-1 flex-col gap-3"
    >
      <div class="card flex-none px-[18px] py-3.5">
        <div class="flex flex-wrap items-start justify-between gap-2">
          <div class="text-[14px] font-bold text-ink">
            结算单
          </div>
          <button
            v-if="canGen"
            class="btn primary sm"
            @click="genOpen = true"
          >
            发起结算单
          </button>
        </div>
        <div class="mt-1.5 max-w-[70ch] text-[12.5px] leading-[1.7] text-ink-3">
          已结算的申请由你按「付款月份 × 打款公司」发起成单，交我方受理 ·
          同一张单从发起到付款合成一张表，用「当前状态」区分（已发起 → 待上传材料 → 材料已提交 → 待付款 → 支付中 → 支付成功）· 金额口径含奖惩，与结算申请同源
        </div>
      </div>

      <ListPane
        v-model:search="bKeyword"
        v-model:col-filters="bColFilters"
        v-model:sort="bSort"
        v-model:page="bPage"
        v-model:page-size="bPageSize"
        header-filter
        search-enabled
        search-placeholder="搜索…"
        :cols="billCols"
        :rows="billFiltered"
        :facet-loader="bFacetLoader"
        :conflict-cols="bConflictCols"
        :filter-epoch="bFilterEpoch"
        :row-key="(b: SettleBill) => b.id"
        min-width="tbl-wide"
        empty-text="还没有结算单"
        @reset="resetBillFilters"
      >
        <!-- 10 列百分比定宽 + .tbl-wide 固定布局: 表宽恒 100% 无横向滚动, 长文案省略 + 悬浮全量 -->
        <template #cell-id="{ row }">
          {{ row.id }}
          <span
            v-if="row.supplement"
            class="badge plain ml-1"
          >补结算</span>
        </template>
        <template #cell-payMonth="{ row }">
          <div
            v-oa-tip="row.payMonth"
            class="truncate"
          >
            {{ row.payMonth }}
          </div>
          <div
            v-if="row.periods.length && row.periods.join('、') !== row.payMonth"
            v-oa-tip="'周期 ' + row.periods.join('、')"
            class="truncate text-[11.5px] text-ink-3"
          >
            周期 {{ row.periods.join('、') }}
          </div>
        </template>
        <template #cell-amount="{ row }">
          <div class="num">
            {{ money(row.amount) }}
          </div>
          <div
            v-if="(row.paidAmount ?? 0) > 0"
            class="truncate text-[11.5px] font-normal text-ink-3"
          >
            已付 {{ money(row.paidAmount ?? 0) }}{{ unpaidOf(row) > 0 ? ` / 待付 ${money(unpaidOf(row))}` : '' }}
          </div>
        </template>
        <template #cell-batch="{ row }">
          <div
            v-oa-tip="money(row.mid) + ' / ' + money(row.end)"
            class="truncate"
          >
            {{ money(row.mid) }} / {{ money(row.end) }}
          </div>
          <div
            v-if="row.batchNote"
            v-oa-tip="row.batchNote"
            class="truncate text-[11.5px] font-normal text-ink-3"
          >
            {{ row.batchNote }}
          </div>
        </template>
        <template #cell-files="{ row }">
          <template v-if="row.stampFiles.length || row.invFiles.length">
            <div
              v-oa-tip="'盖章件 ' + row.stampFiles.length + ' 份 · 发票 ' + row.invFiles.length + ' 张'"
              class="truncate"
            >
              盖章件 {{ row.stampFiles.length }} 份 · 发票 {{ row.invFiles.length }} 张
            </div>
            <div
              v-for="f in [...row.stampFiles, ...row.invFiles]"
              :key="f.id"
              v-oa-tip="`${f.name} · ${fileSize(f.size)} · ${f.at.slice(0, 10)} ${f.by}`"
              class="flex items-center gap-1.5 text-[11.5px] text-ink-3"
            >
              <span class="truncate">{{ f.name }} · {{ fileSize(f.size) }} · {{ f.at.slice(0, 10) }} {{ f.by }}</span>
              <a
                v-if="previewLink(f)"
                class="shrink-0 text-accent hover:underline"
                :href="previewLink(f)"
                target="_blank"
                rel="noopener"
              >预览</a>
              <a
                v-if="downloadLink(f)"
                class="shrink-0 text-accent hover:underline"
                :href="downloadLink(f)"
                target="_blank"
                rel="noopener"
              >下载</a>
            </div>
          </template>
          <span v-else>未上传</span>
        </template>
        <!-- 状态徽标吃 biz/settlePortal: 供应商九态词 + 次行提示 -->
        <template #cell-state="{ row }">
          <span
            class="badge"
            :class="billPortalTone(row.state)"
          >{{ billPortalStatus(row.state) }}</span>
          <div
            v-if="billPortalHint(row)"
            v-oa-tip="billPortalHint(row)"
            class="mt-1 truncate text-[11.5px] text-ink-3"
          >
            {{ billPortalHint(row) }}
          </div>
        </template>
        <!-- 操作列: 详情钮 + 待上传行「上传材料并确认」/ 其余显生成时间词面, 竖排混排走槽 (payslip cell-op 判例) -->
        <template #cell-op="{ row }">
          <div class="flex flex-col items-end gap-1.5">
            <button
              class="btn blue sm w-full justify-center"
              @click="openBillDetail(row)"
            >
              详情
            </button>
            <button
              v-if="billPortalStatus(row.state) === '已发起'"
              class="btn danger sm w-full justify-center"
              @click="openWithdraw(row)"
            >
              撤回
            </button>
            <button
              v-if="['待上传材料', '待重新上传'].includes(billPortalStatus(row.state))"
              class="btn primary sm w-full justify-center"
              @click="openUpload(row)"
            >
              <FileUp class="h-[13px] w-[13px]" />
              {{ billPortalStatus(row.state) === '待重新上传' ? '重新上传并确认' : '上传材料并确认' }}
            </button>
            <span
              v-else
              class="num block whitespace-nowrap text-right text-[12px] text-ink-3"
            >{{ row.genAt }}</span>
          </div>
        </template>
        <template #empty>
          <div
            v-if="hasAnyBillFilter"
            class="py-6 text-center text-[12.5px] text-ink-3"
          >
            <div>没有符合条件的结算单</div>
            <button
              type="button"
              class="btn warn mt-2.5"
              @click="resetBillFilters"
            >
              清空全部筛选
            </button>
          </div>
          <div
            v-else
            class="grid justify-items-center px-6 py-12 text-center"
          >
            <div class="grid h-11 w-11 place-items-center rounded-[12px] bg-accent-soft text-accent">
              <Package class="h-5 w-5" />
            </div>
            <div class="mt-3 text-[13.5px] font-semibold text-ink">
              还没有结算单
            </div>
            <div class="mt-1 max-w-[40ch] text-[12.5px] leading-[1.7] text-ink-3">
              已结算的申请发起后才会出现在这里
            </div>
          </div>
        </template>
        <template #foot>
          <tr>
            <td
              colspan="5"
              class="font-bold text-ink"
            >
              合计
            </td>
            <td class="num font-bold">
              {{ money(billTotalSum) }}
            </td>
            <td colspan="4" />
          </tr>
        </template>
      </ListPane>

      <div class="flex items-start gap-2.5 rounded-[9px] bg-info-soft px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2">
        <Info class="mt-[2px] h-[15px] w-[15px] shrink-0 text-accent" />
        <span>你上传材料并确认后结算单进入「材料已提交」，付款由我方分次登记（日期+金额），单上可见已付/待付；付清后转「支付成功」，成本落到项目。盖章件与发票会同步出现在我方结算管理页。</span>
      </div>
      <div class="text-[12px] leading-[1.7] text-ink-3">
        收款账户在发起结算单时选择并绑定到单，我方受理前只读展示；受理前可撤回重新发起更换账户，已受理的单请联系我方对接人退回。
        <span v-if="!rec?.accounts.length">当前未维护收款账户 —— 请先在「我的资料」完善，否则无法发起结算。</span>
      </div>
    </div>

    <!-- 驳回弹窗 -->
    <div
      v-if="rejectId"
      class="fixed inset-0 z-50 flex items-center justify-center p-2 sm:p-4"
      role="dialog"
      aria-modal="true"
      aria-label="驳回结算申请"
    >
      <div class="absolute inset-0 bg-ink/35" />
      <div class="relative flex max-h-[92vh] w-[480px] max-w-[calc(100vw-2rem)] flex-col overflow-hidden rounded-[10px] bg-bg shadow-[0_20px_52px_rgba(15,35,34,.22),0_0_0_1px_rgba(15,35,34,.08)]">
        <div class="flex h-[40px] shrink-0 items-center justify-between gap-2.5 border-b border-line bg-page/70 px-[14px]">
          <div class="flex min-w-0 items-center gap-2">
            <span class="h-[7px] w-[7px] shrink-0 rounded-full bg-accent" />
            <div class="truncate text-[13.5px] font-bold text-ink">
              驳回结算申请
            </div>
          </div>
          <button
            type="button"
            class="inline-flex h-[28px] w-[28px] shrink-0 items-center justify-center rounded-[7px] text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
            aria-label="关闭"
            @click="rejectId = ''"
          >
            <X class="h-4 w-4" />
          </button>
        </div>
        <div class="min-h-0 flex-1 space-y-2.5 overflow-y-auto bg-bg px-[14px] py-[12px]">
          <div class="rounded-[10px] border border-line-2 bg-bg px-3.5 py-2.5">
            <div class="text-[12.5px] leading-[1.65] text-ink-2">
              <b class="text-ink">{{ rejectId }}</b><br>
              驳回一律退回我方发起人。需要改什么写在意见里，我方照意见修改后会重新发起。
            </div>
            <div class="mt-2.5">
              <div class="mb-1 text-[12px] font-semibold text-ink-2">
                意见 <span class="text-down">*</span>
              </div>
              <textarea
                v-model="rejectNote"
                class="inp h-[72px] w-full resize-none p-2.5 text-[13px]"
                placeholder="如：8 月质检量核对不符，扣罚金额重算"
              />
            </div>
            <div
              v-if="rejectErr"
              class="mt-1.5 text-[12px] font-semibold text-down"
            >
              {{ rejectErr }}
            </div>
          </div>
        </div>
        <div class="flex min-h-[44px] shrink-0 items-center justify-end gap-2 border-t border-line bg-page/70 px-[14px] py-1.5">
          <button
            class="btn"
            @click="rejectId = ''"
          >
            取消
          </button>
          <button
            class="btn primary"
            :disabled="rejectBusy"
            @click="doReject"
          >
            {{ rejectBusy ? '提交中…' : '确认驳回' }}
          </button>
        </div>
      </div>
    </div>

    <!-- 上传材料弹窗 -->
    <div
      v-if="upBill"
      class="fixed inset-0 z-50 flex items-center justify-center p-2 sm:p-4"
      role="dialog"
      aria-modal="true"
      aria-label="上传材料并确认"
    >
      <div class="absolute inset-0 bg-ink/35" />
      <div class="relative flex max-h-[92vh] w-[560px] max-w-[calc(100vw-2rem)] flex-col overflow-hidden rounded-[10px] bg-bg shadow-[0_20px_52px_rgba(15,35,34,.22),0_0_0_1px_rgba(15,35,34,.08)]">
        <div class="flex h-[40px] shrink-0 items-center justify-between gap-2.5 border-b border-line bg-page/70 px-[14px]">
          <div class="flex min-w-0 items-center gap-2">
            <span class="h-[7px] w-[7px] shrink-0 rounded-full bg-accent" />
            <div class="truncate text-[13.5px] font-bold text-ink">
              上传材料并确认
            </div>
          </div>
          <button
            type="button"
            class="inline-flex h-[28px] w-[28px] shrink-0 items-center justify-center rounded-[7px] text-ink-3 transition-colors hover:bg-panel-2 hover:text-ink"
            aria-label="关闭"
            @click="upBill = null"
          >
            <X class="h-4 w-4" />
          </button>
        </div>
        <div class="min-h-0 flex-1 space-y-2.5 overflow-y-auto bg-bg px-[14px] py-[12px]">
          <div class="rounded-[10px] border border-accent/25 bg-gradient-to-r from-accent/[0.055] to-up/[0.03] px-3.5 py-2.5 text-[12.5px] leading-[1.65] text-ink-2">
            <b class="text-ink">{{ upBill.id }}</b> · {{ upBill.periods.join('、') }} · 金额 <b class="num text-ink">{{ money(upBill.amount) }}</b><br>
            请先下载原件打印盖章，再回传<b class="text-ink">盖章结算单</b>与<b class="text-ink">发票</b>（只收 PDF），两份齐了才能提交我方确认。<!-- eslint-disable-line vue/max-attributes-per-line vue/singleline-html-element-content-newline -- 本行按钮不拆多行: 文件已贴 A6 千行红线, 排版豁免换零增行 --><button class="btn sm ml-2" @click="downloadOriginal(upBill)">下载原件</button>
          </div>
          <div class="space-y-3 rounded-[10px] border border-line-2 bg-bg px-3.5 py-2.5">
            <div
              v-for="g in ([['stamp', '盖章件', stampFiles], ['inv', '发票', invFiles]] as const)"
              :key="g[0]"
            >
              <div class="flex items-center justify-between">
                <div class="text-[12px] font-semibold text-ink-2">
                  {{ g[1] }} <span class="text-down">*</span>
                </div>
                <button
                  class="btn sm"
                  :disabled="!!upProg"
                  @click="addFiles(g[0])"
                >
                  <FileUp class="h-[13px] w-[13px]" />
                  {{ upProg ? `上传中 ${upProg}…` : '添加文件' }}
                </button>
              </div>
              <input
                :id="`portal-${g[0]}-input`"
                type="file"
                multiple
                accept=".pdf"
                class="hidden"
                @change="onFiles($event, g[0])"
              >
              <div
                v-for="f in g[2]"
                :key="f.id"
                class="mt-2 flex items-center justify-between rounded-[9px] border border-line-2 bg-bg px-3 py-2 text-[12.5px]"
              >
                <span class="truncate text-ink">{{ f.name }} <span class="text-ink-3">· {{ fileSize(f.size) }}</span></span>
                <span class="flex shrink-0 items-center gap-1">
                  <a v-if="previewLink(f)" class="btn sm" :href="previewLink(f)" target="_blank" rel="noopener">预览</a><!-- eslint-disable-line vue/max-attributes-per-line -->
                  <a v-if="downloadLink(f)" class="btn sm" :href="downloadLink(f)" target="_blank" rel="noopener">下载</a><!-- eslint-disable-line vue/max-attributes-per-line -->
                  <button class="inline-flex h-[26px] w-[26px] items-center justify-center rounded-[6px] text-ink-3 hover:bg-panel-2 hover:text-ink" @click="rmFile(g[0], f.id)"><X class="h-[14px] w-[14px]" /></button><!-- eslint-disable-line vue/max-attributes-per-line vue/singleline-html-element-content-newline -->
                </span>
              </div>
              <div
                v-if="!g[2].length"
                class="mt-2 rounded-[9px] border border-dashed border-line-2 px-3 py-2 text-[12px] text-ink-3"
              >
                还没有{{ g[1] }}文件
              </div>
            </div>
            <div
              v-if="upErr"
              class="text-[12px] font-semibold text-down"
            >
              {{ upErr }}
            </div>
          </div>
        </div>
        <div class="flex min-h-[44px] shrink-0 items-center justify-end gap-2 border-t border-line bg-page/70 px-[14px] py-1.5">
          <button
            class="btn"
            @click="upBill = null"
          >
            取消
          </button>
          <button
            class="btn primary"
            :disabled="upBusy || !!upProg"
            @click="doUpload"
          >
            {{ upProg ? `上传中 ${upProg}…` : upBusy ? '提交中…' : '提交并确认' }}
          </button>
        </div>
      </div>
    </div>

    <!-- 撤回确认 (仅「已发起」行可开; 后果文案含释放的申请张数) -->
    <ConfirmBox
      v-if="withdrawTarget"
      title="撤回这张结算单"
      :consequence="`撤回后本单作废，关联的 ${withdrawTarget?.applies.length ?? 0} 张申请回到可发起状态，可重新发起。`"
      ok-text="确认撤回"
      :busy="withdrawBusy"
      @close="withdrawTarget = null"
      @ok="doWithdraw"
    />

    <!-- 发起结算单 (门户唯一发起入口, 首页「可发起结算单」待办卡 ?gen=1 直达也开这里) -->
    <BillGenModal
      :open="genOpen"
      :sid="session?.sid ?? ''"
      :who="who"
      @close="genOpen = false"
      @saved="onGenSaved"
    />

    <!-- 详情抽屉与主门户同一组件: 表单展开从行内展开行换成右侧抽屉 (2026-10-20 拍板对齐) -->
    <SettleDetailModal
      :apply="applyDetail"
      portal
      :busy="!!confirmBusy || rejectBusy"
      :error="actErr"
      :can-pass="applyDetailActable"
      :can-reject="applyDetailActable && hasPoint(PT['settle.reject'])"
      @close="applyDetailId = ''; actErr = ''"
      @pass="(note) => confirmFromDetail(note)"
      @reject="(note) => rejectFromDetail(note)"
    />
    <SettleBillDetailModal
      :bill="billDetail"
      portal
      @close="billDetailId = ''"
      @download-word="downloadDetailWord"
      @download-invoices="downloadDetailInvoices"
    />
  </div>
</template>
