<script setup lang="ts">
// 结算单详情抽屉 — 对照 docs/shots/sync/sync-ref-settle-bill-detail*.png (0928 原站实拍) 与 diff-R13 §4 38-39
// 形态与字段序照 SRC components/settle/BillChain.vue 的 billOpen 抽屉（960 右侧抽屉 + kv 摘要 + 五节点时间线）。
// 动作按钮只往外发事件（页脚那一排 = 行尾按钮集去掉两枚下载），写动作的判据与落库都在调用方与数据层。
import { computed, shallowRef, watch } from 'vue'
import { AlertTriangle, Copy, Download, FileText, X } from 'lucide-vue-next'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import Drawer from '@/components/Drawer.vue'
import KvGrid from '@/components/KvGrid.vue'
import type { KvSectionData } from '@/components/KvGrid.vue'
import KvSection from '@/components/KvSection.vue'
import type { KvItem } from '@/components/KvSection.vue'
import OaTable from '@/components/OaTable.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import SettleProjectLink from '@/components/SettleProjectLink.vue'
import type { OaCol } from '@/components/OaTable.vue'
import {
  applyBonus,
  applyTotal,
  payNodeText,
  billContact,
  billDocRows,
  billFlow,
  billMatchLine,
  billPayNoteText,
  billRowActs,
  billTone,
  canReversePayment,
  checkBillReverse,
  diffHolderWarningText,
  isDiffAccountHolder,
  payProgress,
} from '@/biz/settle';
import { applyPortalBillLine, billPortalHint, billPortalStatus, billPortalSteps, billPortalTone, portalBillLog } from '@/biz/settlePortal';
import { BILL_KEYS } from '@/biz/state-texts.gen';
import type { BillDocRow } from '@/biz/settle';
import type { ApprovalFlowNode } from '@/biz/flowView'
import { payerFull, payerProfile, SETTLE_APPLIES, SETTLE_BILLS, projName, reverseBillPay, supOf } from '@/data/settles'
import type { BillPayment, SettleApply, SettleBill } from '@/data/settles'
import { BANK_FLOWS } from '@/data/banks'
import { loadApprovalUsers } from '@/data/approval'
import { approverPersons, supplierPersons } from '@/biz/people'
import { downloadLink, previewLink } from '@/biz/preview'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { useFormDirty } from '@/composables/useFormDirty'
import { money } from '@/utils/format'
import { moneySum } from '@/biz/money'
import { decText } from '@/biz/decimal'
import type { BillActKey } from '@/biz/settle'

const props = defineProps<{
  bill: SettleBill | null
  /** 门户复用: 门户 main.ts 未装 pinia, 不触 auth store; 页脚只留下载, 动作走门户行按钮 */
  portal?: boolean
}>()
const emit = defineEmits<{ close: []; act: [k: BillActKey]; downloadWord: []; downloadInvoices: [] }>()
// 页脚动作与行按钮同一份判据 (billRowActs holds 注入, 刀5-F1)：显隐只做 can 纯映射
const auth = props.portal ? undefined : useAuthStore()
const hasPoint = (point: string): boolean => (auth ? auth.hasPoint(point) : false)

const b = computed(() => props.bill)
// 审批人/供应商确认候选每次打开抽屉重拉；门户形态只读展示三节点进度，不拉内部候选
watch(() => (props.portal ? null : b.value), (v) => {
  if (v) void loadApprovalUsers().catch(() => {})
}, { immediate: true })
const portalStatus = computed(() => (b.value ? billPortalStatus(b.value.state) : ''))
const PORTAL_REUPLOAD = billPortalStatus(BILL_KEYS.rejected)
const PORTAL_FAIL = billPortalStatus(BILL_KEYS.fail)
const PORTAL_RETURNED = billPortalStatus(BILL_KEYS.returned)
const showRejectWarn = computed(() => (props.portal ? portalStatus.value === PORTAL_REUPLOAD : b.value?.state === BILL_KEYS.rejected))
const showFailWarn = computed(() => (props.portal ? portalStatus.value === PORTAL_FAIL : b.value?.state === BILL_KEYS.fail))
const showReturnWarn = computed(() => props.portal && portalStatus.value === PORTAL_RETURNED)
const sup = computed(() => (b.value ? supOf(b.value.sup) : undefined))
/** 主对接人电话：走 billContact 单源（先认 role=「主对接人」，再退 main 标记），与 Word 落款同一判据 */
const mainPhone = computed(() => billContact(sup.value).phone ?? '')
const periodText = computed(() => b.value?.periods.join('、') ?? '')

/** 关联申请与奖惩合计：取**当前申请的实际值**，不读生成时快照（SRC openBonus 同式）——
 *  申请退回重提后奖惩可能变过。财务退回的单 applies 已清空，原来那几张记在 released 里，
 *  照样列出来，不然看不出退回的是哪几张。 */
const linkedApplies = computed<SettleApply[]>(() => {
  const x = b.value
  if (!x) return []
  const ids = x.applies.length ? x.applies : x.released
  return ids.map((id) => SETTLE_APPLIES.find((a) => a.id === id)).filter((a): a is SettleApply => !!a)
})
const openBonus = computed(() => linkedApplies.value.length
  ? Number(moneySum(linkedApplies.value.map(applyBonus)))
  : (b.value?.bonus ?? 0))

/** kv 摘要 = KvGrid V2 分节: 行序照 SRC openKv（甲乙方 → 框架号 → 付款月份 → 金额 → 奖惩 → 账户 → 拆批 → 时机 → 付款备注）。
 *  地址电话在 SRC 是值里内嵌 `<div class="hint">`（它走 v-html），本仓拆成 hint 字段纯文本插值 —— 同 F81 裁决。 */
const detailSections = computed<KvSectionData[]>(() => {
  const x = b.value
  if (!x) return []
  const profile = payerProfile(x.payer)
  const bonus = openBonus.value
  return [
    {
      title: '合同与付款',
      items: [
        { k: '甲方（我司）', v: payerFull(x.payer), hint: profile ? `${profile.addr} · ${profile.phone}` : '', wide: true },
        { k: '乙方（供应商）', v: x.supplierName || x.sup, hint: `${sup.value?.addrDetail || '—'} · ${mainPhone.value || '—'}`, wide: true },
        { k: '框架协议号', v: x.agreementNo || '—' },
        { k: '框架协议签署日期', v: (x.agreementSignedOn || '—') + (x.agreementDateSource === 'PROFILE_AT_MIGRATION' ? '（档案补录）' : '') },
        { k: '付款月份', v: x.payMonth, hint: `结算周期 ${periodText.value || x.payMonth}`, wide: true },
        { k: '金额合计', v: `${money(x.amount)} 元（含税、含奖惩）` },
        ...(bonus !== 0 ? [{ k: '其中奖惩金额', v: `${bonus > 0 ? '+' : ''}${money(bonus)} 元` }] : []),
      ],
    },
    {
      title: '收款与时机',
      items: [
        { k: '收款银行', v: x.bank || '—' },
        { k: '银行行号', v: x.bankNo || '—' },
        { k: '收款账号', v: x.acct || '—' },
        { k: '开户名', v: x.holder || '—' },
        { k: '拆批', v: `月中 ${money(x.mid)} / 月末 ${money(x.end)}` },
        { k: '时机规则', v: x.batchNote || '—' },
        ...(props.portal ? [] : [{ k: '付款备注', v: x.payNote || '—' }]),
      ],
    },
    // 付款进度 (V319 分次付款): 登记过付款或支付中才出; 登记即滚动口径走 payProgress 单源
    ...((x.paidAmount ?? 0) > 0 || x.state === BILL_KEYS.paying ? (() => {
      const pg = payProgress(x)
      return [{
        title: '付款进度',
        items: [
          { k: '已付 / 待付', v: `${money(pg.paid)} / ${money(pg.unpaid)} 元` },
          { k: '月中批', v: `应付 ${money(x.mid)} · 已付 ${money(pg.midPaid)}` },
          { k: '月末批', v: `应付 ${money(x.end)} · 已付 ${money(pg.endPaid)}`, wide: true },
        ],
      }]
    })() : []),
  ]
})
/** 支出归集：「支付成功」只说明标了已付，真正让这笔钱进收支看板的是流水核销 —— 两件事分开讲 */
const match = computed(() => (b.value
  ? billMatchLine(b.value, BANK_FLOWS, SETTLE_APPLIES, projName, b.value.flowMatched)
  : { tone: '', badge: '', text: '' }))
/** 特殊值两行用 KvSection 具名插槽接管 (打款备注 = code + 复制钮; 支出归集 = 徽标 + 文字) */
const specialItems = computed<KvItem[]>(() => {
  const x = b.value
  if (!x || props.portal) return []
  return [
    ...(x.state === BILL_KEYS.pay || x.state === BILL_KEYS.paying ? [{ k: '网银打款备注', v: '', slot: 'payNote', wide: true }] : []),
    { k: '支出归集', v: match.value.text, slot: 'match', wide: true },
  ]
})

/** 单据行：按「项目 × 数据类型 × 计价单位 × 单价」合并，与下载的那份 Word 同一口径（F83 / SRC openRows 同式）
 *  —— 两处两个数，审单的人不知道该信哪一份。没挂申请的单（财务退回后 applies 已清空、历史档）
 *  不走合并，直接说明来路，免得表里凭空多一行「—」让人以为是条待核的明细。 */
const docRows = computed<BillDocRow[]>(() => {
  const x = b.value
  if (!x || !x.applies.length) return []
  return billDocRows(x, SETTLE_APPLIES, projName)
})

/** 时间线：主站五节点 + 留痕认人；门户三节点进度（不走 billFlow 候选） */
const flow = computed<ApprovalFlowNode[]>(() => {
  const x = b.value
  if (!x) return []
  if (props.portal) {
    return billPortalSteps(x.state).map((s) => ({
      n: s.n, kind: '业务' as const, role: '', st: s.st, act: s.act, note: s.note,
    }))
  }
  return billFlow(x, { supplier: supplierPersons(x.sup), finance: approverPersons('finance') })
})

/** 页脚动作 = 行尾按钮集去掉两枚下载（下载在页脚单独排，SRC 同式）——holds 与行按钮同源（刀5-F1） */
const footActs = computed(() => (b.value ? billRowActs(b.value, hasPoint).filter((x) => x.k !== 'download' && x.k !== 'invoices') : []))
const hasInvoices = computed(() => (b.value?.invFiles ?? []).some((f) => f.id))
/** 本仓 logs / rounds / payNoteLogs 都是时间正序落库，展示要新的在前（SRC 原生倒序，弹窗这边 reverse 补齐） */
const logsDesc = computed(() => [...(b.value?.logs ?? [])].reverse())
const shownLogs = computed(() => (props.portal ? logsDesc.value.map(portalBillLog) : logsDesc.value))
const roundsDesc = computed(() => [...(b.value?.rounds ?? [])].reverse())
const payNoteLogsDesc = computed(() => [...(b.value?.payNoteLogs ?? [])].reverse())

/** 红冲 (V345): 未付清单上每条未冲的原始登记行可冲; 窄弹窗原因必填 */
const reverseTarget = shallowRef<BillPayment | null>(null)
const reverseNote = shallowRef('')
const reverseErr = shallowRef('')
const reverseBusy = shallowRef(false)
const { isDirty: reverseDirty } = useFormDirty(
  () => ({ note: reverseNote.value }),
  () => !!reverseTarget.value,
)
function canReverse(p: BillPayment): boolean {
  return !!b.value && !props.portal && canReversePayment(b.value, p, hasPoint)
}
function openReverse(p: BillPayment): void {
  reverseTarget.value = p
  reverseNote.value = ''
  reverseErr.value = ''
}
function closeReverse(): void {
  reverseTarget.value = null
  reverseErr.value = ''
}
async function submitReverse(): Promise<void> {
  const bill = b.value
  const pay = reverseTarget.value
  if (!bill || !pay) return
  const err = checkBillReverse(reverseNote.value)
  if (err) {
    reverseErr.value = err
    return
  }
  reverseBusy.value = true
  try {
    await reverseBillPay(bill, pay, reverseNote.value)
    reverseTarget.value = null
    toast('已冲正，已付合计已回减')
  } catch (e) {
    reverseErr.value = e instanceof Error ? e.message : String(e)
  } finally {
    reverseBusy.value = false
  }
}

async function copyPayNote(): Promise<void> {
  if (!b.value) return
  try {
    await navigator.clipboard.writeText(billPayNoteText(b.value))
    toast('打款备注已复制')
  } catch {
    toast('浏览器不允许自动复制，请选中备注文本按 Ctrl+C', 'err')
  }
}

// ──── 两表 (OaTable 刀4): 弹窗抽屉内表不挂视口帽, 滚动归抽屉壳 (max-h-full 自滚照原); 原无分页
// 迁后带统一分页 (批2 详情子表先例), 换单回第一页; 原表外置空态分支照原保留 (批3 customer 先例);
// 单据行序号列 = 展平带 idx (OaCol.text 只吃 row); 奖惩负红走 cell 槽 span (刀3批4 判例);
// 合计行 (出单据金额快照非行加总) 迁 foot 插槽照原恒显 ────
type DocRow = BillDocRow & { idx: number, key: string }
const docPage = shallowRef(1)
const docPageSize = shallowRef(20)
const apPage = shallowRef(1)
const apPageSize = shallowRef(20)
watch(b, () => { docPage.value = 1; apPage.value = 1 })

const docRowList = computed<DocRow[]>(() =>
  docRows.value.map((r, i) => ({ ...r, idx: i + 1, key: `${r.projId || r.proj}|${r.stage}|${r.type}|${r.unit}|${r.price}` })))

const docCols: OaCol<DocRow>[] = [
  { key: 'idx', title: '序号', width: 'w-[56px]', text: (r) => String(r.idx) },
  { key: 'proj', title: '项目名称', strong: true, text: (r) => r.proj },
  { key: 'stage', title: '执行环节', width: 'w-[100px]', tdClass: 'whitespace-nowrap', text: (r) => r.stage || '—' },
  { key: 'type', title: '数据类型', text: (r) => r.type },
  { key: 'unit', title: '计价单位', text: (r) => r.unit },
  { key: 'queue', title: '队列', text: (r) => r.queue || '—' },
  { key: 'pricingRemark', title: '计价备注', tdClass: 'max-w-[160px] truncate', tip: (r) => r.pricingRemark, text: (r) => r.pricingRemark || '—' },
  { key: 'qty', title: '合格数据量', num: true, text: (r) => (r.price == null ? '—' : decText(r.qty)) },
  { key: 'price', title: '定价（含税）', num: true, text: (r) => (r.price == null ? '—' : decText(r.price)) },
  { key: 'amount', title: '结算金额（元）', num: true, text: (r) => money(r.amount) },
  { key: 'coef', title: '系数', num: true, text: (r) => `${r.coef}%` },
  { key: 'bonus', title: '奖惩（元）', num: true },
  { key: 'total', title: '小计（元）', num: true, strong: true, text: (r) => money(r.total) },
  { key: 'note', title: '备注', tdClass: 'max-w-[180px] truncate text-[12px] text-ink-3', tip: (r) => r.note, text: (r) => r.note || '' },
]

const linkCols = computed<OaCol<SettleApply>[]>(() => [
  { key: 'id', title: '申请单号', strong: true, text: (x) => x.id },
  { key: 'proj', title: '项目', tdClass: 'max-w-[200px] truncate', tip: (x) => projName(x.proj), text: (x) => projName(x.proj) },
  { key: 'pm', title: '发起人', text: (x) => x.pm },
  { key: 'amount', title: '金额', num: true, text: (x) => money(applyTotal(x)) },
  {
    key: 'node', title: '付款节点', type: 'badge',
    text: (x) => (props.portal ? applyPortalBillLine(x, SETTLE_BILLS) : payNodeText(SETTLE_BILLS, x)),
    tone: () => `plain ${props.portal ? billPortalTone(b.value?.state ?? '') : billTone(b.value?.state ?? '')}`,
  },
])
</script>

<template>
  <!-- 壳收编通用 Drawer (Z2c): 宽 960 / z-50 缺省 / 内容区自滚 (max-h-full 内滚, header·footer 定住) -->
  <Drawer
    v-if="b"
    :open="true"
    :title="`结算单 ${b.id}`"
    size="lg"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ b.supplierName || b.sup }} · {{ b.payer }} · 付款月 {{ b.payMonth }} · <b class="text-ink-2">{{ portal ? billPortalStatus(b.state) : b.state }}</b>{{ b.supplement ? ' · 补结算' : '' }}
    </template>

    <div class="max-h-full space-y-4 overflow-y-auto">
      <KvGrid :sections="detailSections" />
      <div
        v-if="!portal && isDiffAccountHolder(b)"
        class="flex items-start gap-2 rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12.5px] leading-[1.6] text-down"
      >
        <AlertTriangle class="mt-[2px] h-[14px] w-[14px] shrink-0" />
        <span><b>异名收款账户：</b>{{ diffHolderWarningText(b) }}</span>
      </div>

      <!-- 网银打款备注与支出归集：SRC 放在 kv 之后的第二块，只有内部角色看得到 -->
      <KvSection
        v-if="specialItems.length"
        :items="specialItems"
      >
        <template #payNote>
          <code class="mr-2 select-all rounded-[6px] bg-panel-2 px-[9px] py-1.5 text-[12.5px]">{{ billPayNoteText(b) }}</code>
          <button
            class="btn sm"
            @click="copyPayNote()"
          >
            <Copy class="mr-1 h-[13px] w-[13px]" />复制
          </button>
        </template>
        <template #match>
          <template v-if="match.tone">
            <span
              class="badge plain"
              :class="match.tone"
            >{{ match.badge }}</span>
            <span class="ml-1 text-[12.5px] font-normal">{{ match.text }}</span>
          </template>
          <span
            v-else
            class="text-[12px] font-normal text-ink-3"
          >{{ match.text }}</span>
        </template>
      </KvSection>

      <!-- 付款登记台账 (V319 分次付款; 主站/门户共用只读) -->
      <div v-if="(b.payments ?? []).length">
        <div class="text-[13.5px] font-bold text-ink">
          付款记录（{{ (b.payments ?? []).length }}）
        </div>
        <div class="mt-3 space-y-2">
          <div
            v-for="(p, i) in b.payments ?? []"
            :key="i"
            class="flex items-center justify-between gap-2 rounded-[10px] bg-panel-2 px-4 py-3 text-[13px]"
          >
            <span class="text-ink">{{ p.date }} · <b
              class="num"
              :class="p.amount < 0 ? 'text-down' : ''"
            >{{ money(p.amount) }}</b> 元<span
              v-if="p.amount < 0"
              class="badge down plain ml-1.5"
            >红冲</span><span
              v-else-if="p.reversed"
              class="badge warn plain ml-1.5"
            >已冲正</span><span
              v-if="!portal && p.note"
              class="ml-2 text-[12px] text-ink-3"
            >{{ p.note }}</span></span>
            <span class="flex shrink-0 items-center gap-2 text-[12px] text-ink-3">
              {{ portal ? '我方' : `${p.who} · ${p.at}` }}
              <button
                v-if="canReverse(p)"
                class="btn sm"
                @click="openReverse(p)"
              >冲正</button>
            </span>
          </div>
        </div>
      </div>

      <!-- 盖章件 -->
      <div>
        <div class="text-[13.5px] font-bold text-ink">
          盖章件（{{ b.stampFiles.length }}）
        </div>
        <div
          v-if="!b.stampFiles.length"
          class="mt-2 text-[12.5px] text-ink-3"
        >
          还没有上传盖章件
        </div>
        <div
          v-else
          class="mt-3 space-y-2"
        >
          <div
            v-for="f in b.stampFiles"
            :key="f.id"
            class="flex items-center justify-between rounded-[10px] bg-panel-2 px-4 py-3"
          >
            <span class="flex items-center gap-2 text-[13px] text-ink"><FileText class="h-[15px] w-[15px] text-ink-3" />{{ f.name }} <span class="text-[12px] text-ink-3">{{ Math.round(f.size / 1024) }} KB</span></span>
            <span class="flex shrink-0 items-center gap-1">
              <!-- 双钮 (2026-12-22): 可预览「预览」+「下载」, 无实体件均不渲染 -->
              <a
                v-if="previewLink(f)"
                :href="previewLink(f)"
                target="_blank"
                rel="noopener"
                class="btn sm"
              >预览</a>
              <a
                v-if="downloadLink(f)"
                :href="downloadLink(f)"
                target="_blank"
                rel="noopener"
                class="btn sm"
              >下载</a>
            </span>
          </div>
        </div>
      </div>

      <!-- 发票 -->
      <div>
        <div class="text-[13.5px] font-bold text-ink">
          发票（{{ b.invFiles.length }}）
        </div>
        <div
          v-if="!b.invFiles.length"
          class="mt-2 text-[12.5px] text-ink-3"
        >
          还没有上传发票
        </div>
        <div
          v-else
          class="mt-3 space-y-2"
        >
          <div
            v-for="f in b.invFiles"
            :key="f.id"
            class="flex items-center justify-between rounded-[10px] bg-panel-2 px-4 py-3"
          >
            <span class="flex items-center gap-2 text-[13px] text-ink"><FileText class="h-[15px] w-[15px] text-ink-3" />{{ f.name }} <span class="text-[12px] text-ink-3">{{ Math.round(f.size / 1024) }} KB</span></span>
            <span class="flex shrink-0 items-center gap-1">
              <a
                v-if="previewLink(f)"
                :href="previewLink(f)"
                target="_blank"
                rel="noopener"
                class="btn sm"
              >预览</a>
              <a
                v-if="downloadLink(f)"
                :href="downloadLink(f)"
                target="_blank"
                rel="noopener"
                class="btn sm"
              >下载</a>
            </span>
          </div>
        </div>
      </div>

      <!-- 单据行 -->
      <div>
        <div class="text-[13.5px] font-bold text-ink">
          单据行
        </div>
        <div
          v-if="!docRows.length"
          class="mt-2 text-[12.5px] text-ink-3"
        >
          历史单据，未关联申请明细
        </div>
        <OaTable
          v-else
          v-model:page="docPage"
          v-model:page-size="docPageSize"
          :cap="false"
          class="mt-3"
          :cols="docCols"
          :rows="docRowList"
          :row-key="(r: DocRow) => r.key"
        >
          <template #cell-proj="{ row }">
            <SettleProjectLink
              :proj-id="row.projId"
              :label="row.proj"
              :portal="portal"
            />
          </template>
          <template #cell-bonus="{ row }">
            <span :class="row.bonus < 0 ? 'text-down' : ''">{{ row.bonus ? `${row.bonus > 0 ? '+' : ''}${money(row.bonus)}` : '—' }}</span>
          </template>
          <!-- 合计那一格出的是**单据金额**（成单快照），不是把行再加一遍：
                 行小计与它对不上就是数据有问题，写个自算的数反而把问题抹平 -->
          <template #foot>
            <tr class="border-t-2 border-line">
              <td
                colspan="12"
                class="font-bold text-ink"
              >
                合计（结算金额 × 系数 + 奖惩）
              </td>
              <td class="num font-semibold text-ink">
                {{ money(b.amount) }}
              </td>
              <td />
            </tr>
          </template>
        </OaTable>
      </div>

      <!-- 关联结算申请 -->
      <div>
        <div class="text-[13.5px] font-bold text-ink">
          关联结算申请（{{ linkedApplies.length }}）
        </div>
        <div
          v-if="!linkedApplies.length"
          class="mt-2 text-[12.5px] text-ink-3"
        >
          历史单据，未关联申请明细
        </div>
        <OaTable
          v-else
          v-model:page="apPage"
          v-model:page-size="apPageSize"
          :cap="false"
          class="mt-3"
          :cols="linkCols"
          :rows="linkedApplies"
          :row-key="(a: SettleApply) => a.id"
        >
          <template #cell-proj="{ row }">
            <SettleProjectLink
              :proj-id="row.proj"
              :label="projName(row.proj) || row.proj"
              :portal="portal"
            />
          </template>
        </OaTable>
      </div>

      <!-- 材料提交历史：每轮驳回时的材料原样归档，被下一轮覆盖之后才看得出财务当时看的是哪一份 -->
      <div v-if="!portal && roundsDesc.length">
        <div class="text-[13.5px] font-bold text-ink">
          材料提交历史（{{ roundsDesc.length }} 轮被驳回）
        </div>
        <div class="mt-3 space-y-3">
          <div
            v-for="r in roundsDesc"
            :key="`${r.ver}-${r.at}`"
            class="rounded-[10px] bg-panel-2 p-4"
          >
            <div class="flex items-center justify-between gap-3 text-[13px]">
              <div>
                <b>第 {{ r.ver }} 轮</b> · <span class="badge down plain">{{ portal ? billPortalStatus(r.result) : r.result }}</span>
              </div>
              <div class="text-[12px] text-ink-3">
                {{ portal ? '我方' : r.by }} · {{ r.at }}
              </div>
            </div>
            <div class="mt-1.5 text-[12.5px] text-ink-2">
              驳回意见：{{ r.note || '—' }}
            </div>
            <div class="mt-2 text-[12px] text-ink-3">
              盖章件 {{ r.stampFiles.length }} 份 · 发票 {{ r.invFiles.length }} 张
            </div>
          </div>
        </div>
      </div>

      <!-- 付款备注留痕 -->
      <div v-if="!portal && payNoteLogsDesc.length">
        <div class="text-[13.5px] font-bold text-ink">
          付款备注留痕
        </div>
        <div class="mt-3">
          <div
            v-for="(l, i) in payNoteLogsDesc"
            :key="`${l.at}-${i}`"
            class="relative min-h-[22px] pl-[26px]"
            :class="i < payNoteLogsDesc.length - 1 ? 'pb-[16px]' : ''"
          >
            <span
              v-if="i < payNoteLogsDesc.length - 1"
              class="absolute bottom-[-3px] left-[5px] top-[19px] w-[2px] rounded-[1px] bg-line"
            />
            <span
              class="absolute left-0 top-[5px] h-3 w-3 rounded-full border-2 bg-panel"
              :class="i === 0 ? 'border-accent' : 'border-up'"
            />
            <div class="text-[13px] font-semibold text-ink">
              {{ l.from }} → {{ l.to }}
            </div>
            <div class="mt-px text-[12px] text-ink-3">
              {{ l.who }} · {{ l.at }}
            </div>
          </div>
        </div>
      </div>

      <!-- 操作留痕 -->
      <div>
        <div class="text-[13.5px] font-bold text-ink">
          操作留痕
        </div>
        <div
          v-if="!shownLogs.length"
          class="mt-2 text-[12.5px] text-ink-3"
        >
          暂无记录
        </div>
        <div
          v-else
          class="mt-3"
        >
          <div
            v-for="(l, i) in shownLogs"
            :key="`${l.at}-${i}`"
            class="relative min-h-[22px] pl-[26px]"
            :class="i < shownLogs.length - 1 ? 'pb-[16px]' : ''"
          >
            <span
              v-if="i < shownLogs.length - 1"
              class="absolute bottom-[-3px] left-[5px] top-[19px] w-[2px] rounded-[1px] bg-line"
            />
            <span
              class="absolute left-0 top-[5px] h-3 w-3 rounded-full border-2 bg-panel"
              :class="i === 0 ? 'border-accent' : 'border-up'"
            />
            <div class="text-[13px] font-semibold text-ink">
              {{ l.act }}<template v-if="l.detail">
                · {{ l.detail }}
              </template>
            </div>
            <div class="mt-px text-[12px] text-ink-3">
              {{ l.who }} · {{ l.at }}
            </div>
          </div>
        </div>
      </div>

      <!-- 流程节点统一放在抽屉最下方 -->
      <div>
        <div class="mb-3 text-[13.5px] font-bold text-ink">
          {{ portal ? '结算进度' : '结算单申请节点' }}
        </div>
        <ApprovalFlow :flow="flow" />
        <div
          v-if="showRejectWarn"
          class="mt-3 flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2"
        >
          <AlertTriangle class="mt-[2px] h-[15px] w-[15px] shrink-0 text-warn" />
          <span v-if="portal">{{ billPortalHint(b) }}</span>
          <span v-else>财务已驳回：{{ b.rejectNote || '—' }}。等待供应商重新上传材料并再次确认。</span>
        </div>
        <div
          v-if="showReturnWarn"
          class="mt-3 flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2"
        >
          <AlertTriangle class="mt-[2px] h-[15px] w-[15px] shrink-0 text-warn" />
          <span>{{ billPortalHint(b) }}</span>
        </div>
        <div
          v-if="showFailWarn"
          class="mt-3 flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2"
        >
          <AlertTriangle class="mt-[2px] h-[15px] w-[15px] shrink-0 text-warn" />
          <span v-if="portal">{{ billPortalHint(b) }}</span>
          <span v-else>付款失败，财务可重新发起付款。</span>
        </div>
        <div class="mt-3 text-[12px] leading-[1.7] text-ink-3">
          当前版本 v{{ b.ver || 1 }}
        </div>
      </div>
    </div>

    <template #footer>
      <div class="flex flex-wrap items-center justify-end gap-2">
        <button
          class="btn"
          @click="emit('downloadWord')"
        >
          <Download class="mr-1 h-[14px] w-[14px]" />下载结算单（Word）
        </button>
        <button
          v-if="hasInvoices"
          class="btn"
          @click="emit('downloadInvoices')"
        >
          <Download class="mr-1 h-[14px] w-[14px]" />下载全部发票
        </button>
        <button
          v-for="x in footActs"
          :key="x.k"
          class="btn"
          :class="{ primary: x.primary }"
          @click="emit('act', x.k)"
        >
          {{ x.t }}
        </button>
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-[14px] w-[14px]" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>

  <!-- 红冲付款登记窄弹窗 (V345): 原因必填, 原行保留 + 追加负数行 -->
  <Drawer
    :open="!!reverseTarget"
    size="sm"
    :dirty="reverseDirty"
    :busy="reverseBusy"
    title="冲正付款登记"
    @close="closeReverse()"
  >
    <template v-if="reverseTarget">
      <div class="text-[12.5px] text-ink-3">
        {{ b?.id }} · {{ reverseTarget.date }} · {{ money(reverseTarget.amount) }} 元
      </div>
      <div class="mt-3 flex items-start gap-2.5 rounded-[10px] bg-info-soft px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2">
        <span>原登记行保留不动，追加一笔等额负数红冲行，已付合计相应回减。</span>
      </div>
      <div class="mt-4">
        <div class="mb-1 text-[13px] font-semibold text-ink">
          冲正原因 <span class="text-down">*</span>
        </div>
        <OaTextarea
          v-model="reverseNote"
          placeholder="如：银行退汇；财务登记金额/日期记错"
        />
        <div
          v-if="reverseErr"
          class="mt-2 text-[12.5px] font-semibold text-down"
        >
          {{ reverseErr }}
        </div>
      </div>
    </template>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="closeReverse()"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="reverseBusy"
          @click="submitReverse()"
        >
          确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
