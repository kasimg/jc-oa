<script setup lang="ts">
// 结算单动作弹窗组 — 对照 docs/sync/diff-R13-settle.md §4 28/31/32/33 与 SRC components/settle/BillChain.vue:688-831
// 一枚组件收七种动作（财务审批通过/退回、上传材料并确认、财务确认/驳回、登记付款、标记支付失败、重新发起付款）：
// 前五种是「过一关」的抽屉，后三种是付款侧的窄弹窗 —— 分开两个文件的话，视图里就得记七套开关。
// V319 分次付款: 登记付款 = 日期+金额 (部分→支付中、付清→支付成功), 失败是独立动作 (已付保留)。
// 写动作一律走 src/data/settles.ts 的落库函数，这里只出判据与表单。
import { computed, ref, watch } from 'vue'
import { AlertTriangle, Ban, Check, FileText, FileUp, Info, Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import KvGrid from '@/components/KvGrid.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  checkBillApprove,
  checkFinConfirm,
  checkPayRegister,
  checkRepay,
  checkVoid,
  diffHolderWarningText,
  isDiffAccountHolder,
  nonPdf,
  payProgress,
  repayTargetState,
  uploadWhy,
} from '@/biz/settle';
import { BILL_KEYS } from '@/biz/state-texts.gen';
import type { BillActKey } from '@/biz/settle'
import { SETTLE_API_ON, approveBill, billFinanceConfirm, billUpload, markBillFailed, registerBillPay, repayBill, voidBill } from '@/data/settles'
import type { SettleBill, UploadFileMeta } from '@/data/settles'
import { uploadAttach } from '@/data/attach'
import { downloadLink, previewLink } from '@/biz/preview'
import { money, nowStr } from '@/utils/format'
import { toast } from '@/stores/toast'

const props = defineProps<{ act: BillActKey | '', bill: SettleBill | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const isDrawer = computed(() => props.act === 'aprOk' || props.act === 'aprNo' || props.act === 'upload' || props.act === 'finOk' || props.act === 'finNo' || props.act === 'void')
const title = computed(() => {
  const b = props.bill
  switch (props.act) {
    case 'aprOk': return '财务审批结算单'
    case 'aprNo': return '退回结算单'
    case 'upload': return b?.state === BILL_KEYS.rejected ? '重新上传材料并确认' : '上传盖章件与发票并确认'
    case 'finOk': return '财务确认结算单材料'
    case 'finNo': return '驳回结算单材料'
    case 'void': return '作废结算单'
    case 'mark': return '登记付款'
    case 'fail': return '标记支付失败'
    case 'repay': return '重新发起付款'
    default: return ''
  }
})
const sub = computed(() => {
  const b = props.bill
  if (!b) return ''
  switch (props.act) {
    case 'aprOk':
    case 'aprNo': return `${b.id} · ${b.supplierName || b.sup} · 付款月 ${b.payMonth}`
    // 本仓不做角色闸：原站这一格只有供应商本人点得到，主站是代供应商演示，语义写在副标题里
    case 'upload': return `${b.id} · 主站代供应商上传`
    case 'finOk':
    case 'finNo': return `${b.id} · ${b.supplierName || b.sup} · ${b.month}`
    case 'void': return `${b.id} · ${b.supplierName || b.sup} · 当前「${b.state}」`
    case 'mark':
    case 'fail': return `${b.id} · 当前「${b.state}」`
    case 'repay': return `${b.id} · 当前「支付失败」`
    default: return ''
  }
})

const note = ref('')
const err = ref('')
/** 多文件顺序传进度 (FX8): 空串=闲, '2/5'=正在传第 2 个, 按钮显「上传中 2/5…」 */
const upProg = ref('')
// 收款账户发起时已绑到单上（2026-12-11 绑定时点从审批挪回发起），审批这一格只读展示，不再选账户
/** 登记付款 (V319): 日期默认今天可补录; 金额超额/非正当堂红字 + 禁确定 (checkPayRegister 单源) */
const payDate = ref(nowStr().slice(0, 10))
const payAmount = ref('')
const payProgressV = computed(() => (props.bill ? payProgress(props.bill) : null))
const billAccountItems = computed(() => {
  const b = props.bill
  if (!b) return []
  return [
    { k: '收款银行', v: b.bank || '—' },
    { k: '银行行号', v: b.bankNo || '—' },
    { k: '收款账号', v: b.acct || '—' },
    { k: '开户名', v: b.holder || '—' },
  ]
})
const payErr = computed(() => (props.act === 'mark' && props.bill ? checkPayRegister(props.bill, payDate.value, payAmount.value) : ''))
/** 重付目标态：与 repayPatch 共用 repayTargetState，提示文案不再另算 */
const repayTo = computed(() => (props.bill ? repayTargetState(props.bill) : BILL_KEYS.pay))
/** 上传材料：代传必须带真实文件 (V345 起无演示件缺省) */
const stamps = ref<UploadFileMeta[]>([])
const invs = ref<UploadFileMeta[]>([])
const why = computed(() => uploadWhy(stamps.value, invs.value))

watch(() => [props.act, props.bill], () => {
  note.value = ''
  err.value = ''
  stamps.value = []
  invs.value = []
  payDate.value = nowStr().slice(0, 10)
  payAmount.value = ''
}, { immediate: true })
const { isDirty: actDirty } = useFormDirty(
  () => ({ note: note.value, stamps: stamps.value, invs: invs.value }),
  () => !!props.bill && !!props.act && isDrawer.value,
)
const { isDirty: payDirty } = useFormDirty(
  () => ({ payDate: payDate.value, payAmount: payAmount.value, note: note.value }),
  () => !!props.bill && !!props.act && !isDrawer.value,
)

function pick(kind: 'stamp' | 'inv'): void {
  document.getElementById(`bill-act-${kind}-input`)?.click()
}
/** 选文件即上传 (L10): 真实体走 /file/upload 拿落盘 path, 失败的写 err 当堂可重选; mock 轨回元数据 path 空 */
async function onFiles(ev: Event, kind: 'stamp' | 'inv'): Promise<void> {
  const input = ev.target as HTMLInputElement
  const picked = [...(input.files ?? [])]
  input.value = ''
  err.value = ''
  // accept 只是选择框的过滤建议（切到「所有文件」就绕过去了），按扩展名再判一次
  const bad = nonPdf(picked)
  if (bad.length) err.value = `盖章件与发票只收 PDF（${bad.map((f) => f.name).join('、')} 不是）`
  const queue = picked.filter((x) => !bad.includes(x))
  for (const [i, f] of queue.entries()) {
    upProg.value = `${i + 1}/${queue.length}`
    try {
      const meta = await uploadAttach(SETTLE_API_ON, 'settle', f)
      if (kind === 'stamp') stamps.value = [...stamps.value, meta]
      else invs.value = [...invs.value, meta]
    } catch (e) {
      err.value = e instanceof Error ? e.message : `「${f.name}」上传失败，请重试`
    }
  }
  upProg.value = ''
}
function done(msg: string): void {
  toast(msg)
  emit('saved')
  emit('close')
}

async function run(): Promise<void> {
  const b = props.bill
  if (!b) return
  const n = note.value.trim()
  if (props.act === 'aprOk' || props.act === 'aprNo') {
    err.value = checkBillApprove(props.act === 'aprOk', n, b.acct)
    if (err.value) return
    await approveBill(b, props.act === 'aprOk', n)
    done(props.act === 'aprOk' ? '已审批通过，等待供应商上传材料' : '已退回，申请已释放')
    return
  }
  if (props.act === 'upload') {
    // 不齐**不置灰**：置灰的按钮点了没反应也没解释，差什么要当场写出来（BR-BILL-1）
    if (why.value) {
      err.value = `${why.value}：盖章件与发票必须都上传（PDF）后才能确认`
      return
    }
    await billUpload(b, { stamps: stamps.value, invs: invs.value })
    done('已提交，等待财务确认')
    return
  }
  if (props.act === 'void') {
    err.value = checkVoid(n)
    if (err.value) return
    await voidBill(b, n)
    done('已作废，申请已释放')
    return
  }
  if (props.act === 'finOk' || props.act === 'finNo') {
    err.value = checkFinConfirm(props.act === 'finOk', n)
    if (err.value) return
    await billFinanceConfirm(b, props.act === 'finOk', n)
    done(props.act === 'finOk' ? '已确认，已生成待付款项' : '已驳回，等待供应商重传')
    return
  }
  if (props.act === 'mark') {
    err.value = checkPayRegister(b, payDate.value, payAmount.value)
    if (err.value) return
    await registerBillPay(b, payDate.value, Number(payAmount.value), n)
    const after = payProgress(b)
    done(after.unpaid > 0 ? `已登记付款，当前待付 ${money(after.unpaid)} 元` : '已付清，结算单转「支付成功」')
    return
  }
  if (props.act === 'fail') {
    await markBillFailed(b, n)
    done('已置为支付失败，可重新发起付款')
    return
  }
  if (props.act === 'repay') {
    err.value = checkRepay(n)
    if (err.value) return
    await repayBill(b, n)
    done(repayTo.value === BILL_KEYS.paying ? '已回到支付中' : '已退回待付款，重新排入批次')
  }
}

/** 只读材料列表（财务确认那一关要核的就是供应商传上来的东西） */
const viewStamps = computed(() => props.bill?.stampFiles ?? [])
const viewInvs = computed(() => props.bill?.invFiles ?? [])
/** 待上传的两摞（list 取 .value，模板里嵌套 ref 不会自动解包） */
const uploadGroups = computed(() => [
  { k: 'stamp' as const, label: '盖章件', list: stamps.value },
  { k: 'inv' as const, label: '发票', list: invs.value },
])
function removeFile(kind: 'stamp' | 'inv', i: number): void {
  if (kind === 'stamp') stamps.value = stamps.value.filter((_, j) => j !== i)
  else invs.value = invs.value.filter((_, j) => j !== i)
}
const viewGroups = computed(() => [
  { label: '盖章件', list: viewStamps.value },
  { label: '发票', list: viewInvs.value },
])
</script>

<template>
  <!-- 过一关的四种：右侧抽屉（K7 收编通用 Drawer, zIndex z-[60] 叠层盖住结算单详情抽屉; 760/820 宽按档归 md） -->
  <Drawer
    :open="!!bill && !!act && isDrawer"
    size="md"
    :title="title"
    :dirty="actDirty"
    z-index="z-[60]"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ sub }}
    </template>

    <template v-if="bill">
      <div class="space-y-4">
        <KvGrid
          v-if="act === 'aprOk' || act === 'aprNo'"
          :sections="[{
            items: [
              { k: '金额合计', v: `${money(bill.amount)} 元（含奖惩）` },
              { k: '打款公司', v: bill.payer || '—' },
              { k: '关联申请', v: `${bill.applies.length} 张` },
              { k: '拆批', v: `月中 ${money(bill.mid)} / 月末 ${money(bill.end)}`, wide: true },
            ],
          }]"
        />
        <KvGrid
          v-if="act === 'finOk' || act === 'finNo'"
          :sections="[{
            items: [
              { k: '金额合计', v: `${money(bill.amount)} 元` },
              ...billAccountItems,
              { k: '拆批', v: `月中 ${money(bill.mid)} / 月末 ${money(bill.end)}`, wide: true },
              { k: '时机规则', v: bill.batchNote || '—', wide: true },
            ],
          }]"
        />

        <KvGrid
          v-if="act === 'void'"
          :sections="[{
            items: [
              { k: '金额合计', v: `${money(bill.amount)} 元` },
              { k: '关联申请', v: `${bill.applies.length} 张`, wide: true },
              { k: '当前状态', v: bill.state, wide: true },
            ],
          }]"
        />
        <div
          v-if="act === 'void'"
          class="flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[13px] leading-[1.7] text-ink-2"
        >
          <AlertTriangle class="mt-[2px] h-[15px] w-[15px] shrink-0 text-warn" />
          <span>作废<b>不可恢复</b>：单子留档「已退回」，里面的 {{ bill.applies.length }} 张申请<b>释放</b>，供应商可以用新账户或更正后的申请重新发起。</span>
        </div>

        <!-- 收款账户（仅审批通过；发起时绑定，只读展示四要素，改账户走退回重发） -->
        <div v-if="act === 'aprOk'">
          <div class="mb-1 text-[13px] font-semibold text-ink">
            收款账户（供应商发起时绑定）
          </div>
          <div class="space-y-1 rounded-[10px] border border-line bg-panel-2 px-4 py-3 text-[13px] text-ink">
            <div><span class="text-ink-3">收款银行：</span><b>{{ bill.bank || '—' }}</b></div>
            <div><span class="text-ink-3">银行行号：</span><span class="num">{{ bill.bankNo || '—' }}</span></div>
            <div><span class="text-ink-3">收款账号：</span><span class="num font-semibold">{{ bill.acct || '—' }}</span></div>
            <div><span class="text-ink-3">开户名：</span><b>{{ bill.holder || '—' }}</b></div>
          </div>
        </div>
        <div
          v-if="(act === 'aprOk' || act === 'finOk') && isDiffAccountHolder(bill)"
          class="flex items-start gap-2.5 rounded-[10px] border border-down/30 bg-down-soft px-4 py-3 text-[12.5px] leading-[1.7] text-down"
        >
          <AlertTriangle class="mt-[2px] h-[15px] w-[15px] shrink-0" />
          <span><b>异名收款账户：</b>{{ diffHolderWarningText(bill) }}</span>
        </div>

        <!-- 通过后/退回后的下一步 -->
        <div
          v-if="act === 'aprNo'"
          class="flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[13px] leading-[1.7] text-ink-2"
        >
          <AlertTriangle class="mt-[2px] h-[15px] w-[15px] shrink-0 text-warn" />
          <span>退回后这张结算单作废，里面的 {{ bill.applies.length }} 张申请<b>释放</b>，供应商改好后可以重新发起。</span>
        </div>

        <!-- 上传材料 -->
        <template v-if="act === 'upload'">
          <div
            v-if="bill.state === BILL_KEYS.rejected"
            class="flex items-start gap-2.5 rounded-[10px] bg-warn-soft px-4 py-3 text-[13px] leading-[1.7] text-ink-2"
          >
            <AlertTriangle class="mt-[2px] h-[15px] w-[15px] shrink-0 text-warn" />
            <span>财务驳回意见：{{ bill.rejectNote || '—' }}。</span>
          </div>
          <div
            v-for="g in uploadGroups"
            :key="g.k"
          >
            <div class="flex items-center justify-between">
              <div class="text-[13px] font-semibold text-ink">
                {{ g.label }} <span class="text-down">*</span>
              </div>
              <button
                class="btn sm"
                :disabled="!!upProg"
                @click="pick(g.k)"
              >
                <FileUp class="mr-1 h-[13px] w-[13px]" />{{ upProg ? `上传中 ${upProg}…` : '添加文件' }}
              </button>
            </div>
            <input
              :id="`bill-act-${g.k}-input`"
              type="file"
              multiple
              accept=".pdf"
              class="hidden"
              @change="onFiles($event, g.k)"
            >
            <div
              v-for="(f, i) in g.list"
              :key="`${f.name}-${i}`"
              class="mt-2 flex items-center justify-between rounded-[9px] border border-line px-3 py-2 text-[12.5px]"
            >
              <span class="flex items-center gap-2 truncate text-ink"><FileText class="h-[14px] w-[14px] text-ink-3" />{{ f.name }} <span class="text-ink-3">· {{ Math.round(f.size / 1024) }} KB</span></span>
              <span class="flex shrink-0 items-center gap-1">
                <!-- 暂存行双钮 (2026-12-22): 有 path 可预览「预览」+「下载」, mock 轨/演示件无 path 不出钮；移除钮照旧 -->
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
                <button
                  class="icon-btn"
                  @click="removeFile(g.k, i)"
                >
                  <X class="h-[14px] w-[14px]" />
                </button>
              </span>
            </div>
            <div
              v-if="!g.list.length"
              class="mt-2 rounded-[9px] border border-dashed border-line px-3 py-2.5 text-[12.5px] text-ink-3"
            >
              还没有{{ g.label }}文件
            </div>
          </div>
          <div
            class="flex items-start gap-2.5 rounded-[10px]"
            :class="why ? 'bg-warn-soft' : 'bg-info-soft'"
          >
            <AlertTriangle
              class="mt-[2px] h-[15px] w-[15px] shrink-0"
              :class="why ? 'text-warn' : 'text-accent'"
            />
            <div class="text-[12.5px] leading-[1.7] text-ink-2">
              <b v-if="why">{{ why }}，</b>盖章件与发票<b>都上传之后</b>才能提交确认，两者都<b>只收 PDF</b>。
            </div>
          </div>
        </template>

        <!-- 财务确认/驳回：核的就是这两摞材料 -->
        <template v-if="act === 'finOk' || act === 'finNo'">
          <div
            v-for="g in viewGroups"
            :key="g.label"
          >
            <div class="text-[13px] font-semibold text-ink">
              {{ g.label }}（{{ g.list.length }}）
            </div>
            <div
              v-if="!g.list.length"
              class="mt-2 rounded-[9px] border border-dashed border-line px-3 py-2.5 text-[12.5px] text-ink-3"
            >
              这张单还没有{{ g.label }}
            </div>
            <div
              v-for="f in g.list"
              :key="f.id"
              class="mt-2 flex items-center justify-between rounded-[9px] bg-panel-2 px-3 py-2 text-[12.5px] text-ink"
            >
              <span class="flex items-center gap-2"><FileText class="h-[14px] w-[14px] text-ink-3" />{{ f.name }}</span>
              <span class="flex shrink-0 items-center gap-2">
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
                <span class="text-[12px] text-ink-3">{{ f.by }} · {{ f.at }}</span>
              </span>
            </div>
          </div>
          <div
            v-if="act === 'finOk'"
            class="flex items-start gap-2.5 rounded-[10px] bg-info-soft px-4 py-3 text-[13px] leading-[1.7] text-ink-2"
          >
            <Info class="mt-[2px] h-[16px] w-[16px] shrink-0 text-accent" />
            <span>确认通过后生成<b>待付款项</b>，按付款时机规则拆成月中 / 月末两批。</span>
          </div>
        </template>

        <!-- 意见 / 备注（上传那一关没有意见格，材料齐不齐由上面的警示条说） -->
        <div v-if="act !== 'upload'">
          <div class="mb-1 text-[13px] font-semibold text-ink">
            <template v-if="act === 'aprOk'">
              备注（可选）
            </template>
            <template v-else-if="act === 'aprNo'">
              退回意见 <span class="text-down">*</span>
            </template>
            <template v-else-if="act === 'finOk'">
              备注（可选）
            </template>
            <template v-else-if="act === 'void'">
              作废意见 <span class="text-down">*</span>
            </template>
            <template v-else>
              驳回意见 <span class="text-down">*</span>
            </template>
          </div>
          <OaTextarea
            v-model="note"
            :placeholder="act === 'aprNo' ? '如：打款公司选错了，应为镇江嘉创' : act === 'finOk' ? '如：8 月 15 日批次' : act === 'finNo' ? '如：发票抬头与打款公司不一致' : act === 'void' ? '如：供应商账户变更，需重新发起' : ''"
          />
          <div
            v-if="err"
            class="mt-2 text-[12.5px] font-semibold text-down"
          >
            {{ err }}
          </div>
        </div>
      </div>
    </template>

    <template #footer>
      <div class="flex items-center justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          v-if="act === 'aprOk'"
          class="btn primary"
          @click="run()"
        >
          <Check class="h-3.5 w-3.5" /> 审批通过
        </button>
        <button
          v-else-if="act === 'aprNo'"
          class="btn danger"
          @click="run()"
        >
          <Ban class="h-3.5 w-3.5" /> 退回
        </button>
        <button
          v-else-if="act === 'upload'"
          class="btn primary"
          @click="run()"
        >
          <Send class="h-3.5 w-3.5" /> 提交确认
        </button>
        <button
          v-else-if="act === 'finOk'"
          class="btn primary"
          @click="run()"
        >
          <Check class="h-3.5 w-3.5" /> 确认并生成待付款
        </button>
        <button
          v-else-if="act === 'finNo'"
          class="btn danger"
          @click="run()"
        >
          <Ban class="h-3.5 w-3.5" /> 驳回
        </button>
        <button
          v-else-if="act === 'void'"
          class="btn danger"
          @click="run()"
        >
          <Ban class="h-3.5 w-3.5" /> 作废
        </button>
      </div>
    </template>
  </Drawer>

  <!-- 付款侧两枚（K7: 随收编脱离旧 v-if=isDrawer 外壳 —— 旧结构把它包在 isDrawer 条件里, mark/repay 实际弹不出来; 现 zIndex z-[60] 盖住详情抽屉正常出场） -->
  <Drawer
    :open="!!bill && !!act && !isDrawer"
    size="sm"
    :title="title"
    :dirty="payDirty"
    z-index="z-[60]"
    @close="emit('close')"
  >
    <template v-if="bill">
      <div class="text-[12.5px] text-ink-3">
        {{ sub }}
      </div>

      <div class="mt-4">
        <KvGrid
          v-if="act === 'mark' && payProgressV"
          :sections="[{
            items: [
              { k: '金额合计', v: `${money(bill.amount)} 元` },
              { k: '已付 / 待付', v: `${money(payProgressV.paid)} / ${money(payProgressV.unpaid)} 元` },
              { k: '月中批', v: `应付 ${money(bill.mid)} · 已付 ${money(payProgressV.midPaid)}`, wide: true },
              { k: '月末批', v: `应付 ${money(bill.end)} · 已付 ${money(payProgressV.endPaid)}`, wide: true },
              ...billAccountItems,
            ],
          }]"
        />
        <KvGrid
          v-else
          :sections="[{
            items: [
              { k: '金额', v: money(bill.amount) },
              ...billAccountItems,
            ],
          }]"
        />
        <div
          v-if="isDiffAccountHolder(bill)"
          class="mt-3 flex items-start gap-2 rounded-[10px] border border-down/30 bg-down-soft px-3.5 py-2.5 text-[12px] leading-[1.6] text-down"
        >
          <AlertTriangle class="mt-[2px] h-[14px] w-[14px] shrink-0" />
          <span><b>异名收款账户：</b>{{ diffHolderWarningText(bill) }}</span>
        </div>
      </div>

      <div class="mt-4 flex items-start gap-2.5 rounded-[10px] bg-info-soft px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2">
        <Info class="mt-[2px] h-[15px] w-[15px] shrink-0 text-accent" />
        <span v-if="act === 'mark'">登记后状态进「支付中」，待付为 0 自动转「支付成功」；月中缺口登记即滚入月末待付，成本在付清时计入。</span>
        <span v-else-if="act === 'fail'">标记失败后<b>已付记录与金额保留</b>；「重新发起付款」按净已付回「支付中」或「待付款」，续登剩余待付。</span>
        <span v-else>退回「{{ repayTo }}」{{ repayTo === BILL_KEYS.paying ? '续登剩余待付' : '重新排入付款批次' }}，金额与拆批不变，已付记录保留。</span>
      </div>

      <!-- 登记付款: 日期 + 金额 (V319; 超额红字 + 禁确定) -->
      <template v-if="act === 'mark'">
        <div class="mt-4 grid grid-cols-2 gap-3">
          <div>
            <div class="mb-1 text-[13px] font-semibold text-ink">
              付款日期 <span class="text-down">*</span>
            </div>
            <OaDateField
              v-model="payDate"
              kind="date"
            />
          </div>
          <div>
            <div class="mb-1 text-[13px] font-semibold text-ink">
              本次付款金额（元） <span class="text-down">*</span>
            </div>
            <input
              v-model="payAmount"
              type="number"
              min="0"
              step="0.01"
              class="inp h-9 w-full"
              placeholder="不超过待付金额"
            >
          </div>
        </div>
        <div
          v-if="payAmount !== '' && payErr"
          class="mt-2 text-[12.5px] font-semibold text-down"
        >
          {{ payErr }}
        </div>
      </template>

      <div class="mt-4">
        <div class="mb-1 text-[13px] font-semibold text-ink">
          <template v-if="act === 'mark'">
            备注（可选）
          </template>
          <template v-else-if="act === 'fail'">
            失败原因 / 已做的处理（可选）
          </template>
          <template v-else>
            本次失败原因 / 已做的处理 <span class="text-down">*</span>
          </template>
        </div>
        <OaTextarea
          v-model="note"
          :placeholder="act === 'repay' ? '如：账户户名不符，已核对更新后重发' : act === 'fail' ? '如：账户冻结，银行退票' : act === 'mark' ? '如：月中批部分付款，缺口并入月末' : ''"
        />
        <div
          v-if="err"
          class="mt-2 text-[12.5px] font-semibold text-down"
        >
          {{ err }}
        </div>
      </div>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn"
          :class="act === 'fail' ? 'danger' : 'primary'"
          :disabled="act === 'mark' && !!payErr"
          @click="run()"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
