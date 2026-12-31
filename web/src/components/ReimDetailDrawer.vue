<script setup lang="ts">
// 报销查看抽屉 (只读轨) —— 2026-10-14 自 views/reim/index.vue 抽出 (A4 巨页拆分第一刀)。
// 刀3 切片②: 发起/审批迁审批引擎链, 财务定档/总经办/驳回/重提四个动作入口随写端点退役,
// 本抽屉只剩只读面: 字段 + 未定档事实警示 + 驳回意见回显 + 网银备注复制 + 发票下载 + 审批节点条/流转留痕。
// 行由父层按 viewId 现查传入 (重注后同一 computed 换指, prop 跟着走); ?doc= 直开与列表筛选留在父页。
import { computed, ref, shallowRef, watch } from 'vue'
import { X } from 'lucide-vue-next'
import ApprovalFlow from '@/components/ApprovalFlow.vue'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import { toast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { projName } from '@/data/settles'
import {
  REIM_API_ON,
  expNodeName,
  setReimAttributionMonth,
  type ReimInvFile,
  type Reimbursement,
} from '@/data/reimbursements'
import { lineAttachFiles } from '@/data/approvalComponents'
import { fetchApprovalDetail } from '@/data/approvalLists'
import {
  REJECT_VIEW_LABEL,
  currentRejectNote,
  expenseStageText,
  payNoteText,
  reimFlow,
  showsUndockedWarn,
  verBadge,
} from '@/biz/reim';
import { REIM_FEE_TYPES } from '@/biz/state-texts.gen';
import { REIM_STATES } from '@/biz/state-texts.gen';
import { approverText, money, sizeText as fileSize } from '@/utils/format'
import { clipboardApi } from '@/utils/clipboard'
import { downloadLink, previewLink } from '@/biz/preview'

// 行非空由父层 v-if 保证 (父页 viewRow 有值才渲染本抽屉); prop 直接收非空类型, 模板免非空断言
const props = defineProps<{ row: Reimbursement }>()
const emit = defineEmits<{ close: [] }>()

/** 审批节点条: biz 层 reimFlow 单源（F149 · 甲方 0923-2#5 归一 ApprovalFlow，抽屉置底渲染）；
 *  已办格经办人=按留痕 what 前缀对上的最新一条（ver+1 重提取重提那条）。行字段是深响应的,
 *  换水重注后这里自然重算 */
const flow = computed(() => reimFlow(props.row))
/** 流转留痕: 展示倒序（最新在顶，SRC .tl 的形态）—— 本仓 logs 正序存（数据层不动，F149 边界），
 *  经办人写「姓名（账号）」—— 甲方 0924-2#4 要的是「实际审批人而不只是角色」(U09，与 U08 同一口径)。
 *  账号说不出（演示档/历史行）时 approverText 给「—」。驳回/重提这类非节点事件只在这里完整可见。 */
const trail = computed(() =>
  [...props.row.logs].reverse().map((l) => ({ what: l.what, who: approverText(l.who, l.acct ?? ''), at: l.at })),
)

// —— 财务调整费用归属月 (ticket 02; reim.finance 点; 即时保存后行内更新) ——
const auth = useAuthStore()
const canAdjustMonth = computed(() => REIM_API_ON && auth.hasPoint(PT['reim.finance']))
const monthInput = ref(props.row.attributionMonth ?? '')
const savingMonth = ref(false)
watch(() => [props.row.id, props.row.attributionMonth] as const, () => {
  monthInput.value = props.row.attributionMonth ?? ''
})
async function saveMonth(): Promise<void> {
  if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(monthInput.value)) {
    toast('费用归属月须为 yyyy-MM', 'err')
    return
  }
  savingMonth.value = true
  try {
    await setReimAttributionMonth(props.row.id, monthInput.value)
    toast(`费用归属月已调整为 ${monthInput.value}`)
  } catch (e: unknown) {
    toast(e instanceof Error && e.message ? e.message : '调整费用归属月失败，请重试', 'err')
  } finally {
    savingMonth.value = false
  }
}

function fieldRows(r: Reimbursement): [string, string][] {
  return [
    ['状态', r.state],
    ['报销事由', r.reason],
    ['费用类型', r.feeType],
    ['关联项目', r.proj ? projName(r.proj) : r.feeType === REIM_FEE_TYPES.proj ? '—' : `${r.feeType} · 归「${r.feeType === REIM_FEE_TYPES.rd ? '研发支出' : '非项目支出'}」`],
    ['费用发生日期', r.occurredOn || '—'],
    ['费用归属月', r.attributionMonth || '—'],
    ['用途（= 细目 = 会计条目）', r.node ? expNodeName(r.node) : '财务审批时定档'],
    ['打款备注', r.payNote || '财务审批时定档'],
    ['打款状态', r.state === REIM_STATES.paid ? `已付款 · ${r.payAt}` : r.state === REIM_STATES.rejected ? '—' : '待打款（只读 · 在付款待办执行）'],
    ['支出归集', expenseStageText(r)],
    ['版本', verBadge(r.ver)],
  ]
}

// —— 网银打款备注 / 发票 ——

/** 发票双读 (杂项修复刀): 镜像 invFiles 引擎轨恒空 (回写端点落空列表), 真实发票在审批单 ——
 *  明细行内附件 (ext.lines 各行 attach 子键) 优先, 表单级整单附件兜底; 原生轨旧单 invFiles
 *  有值照旧不走此轨。按 approvalFormId 现拉 (fetchApprovalDetail 无台账, 打开即拉一次) */
const engineInvFiles = shallowRef<ReimInvFile[]>([])
const invShow = computed(() => (props.row.invFiles.length ? props.row.invFiles : engineInvFiles.value))

watch(() => [props.row.id, props.row.invFiles.length] as const, () => {
  engineInvFiles.value = []
  const formId = props.row.approvalFormId
  if (!formId || props.row.invFiles.length) return
  void fetchApprovalDetail(formId).then((d) => {
    const fromLines = lineAttachFiles(d.form.ext).map((a, i) => ({
      id: `line-${i}`, name: a.name, size: 0, type: '', path: a.path,
    }))
    engineInvFiles.value = fromLines.length ? fromLines : d.form.attachments.map((a) => ({
      id: a.id, name: a.name, size: a.size, type: a.type, path: a.path,
    }))
  }).catch((e: unknown) => {
    toast(e instanceof Error && e.message ? e.message : '读取发票附件失败，请重试', 'err')
  })
}, { immediate: true })

function copyNote(r: Reimbursement): void {
  const text = payNoteText(r)
  clipboardApi()?.writeText(text).catch(() => {})
  toast(`已复制打款备注：${text}`)
}
function download(f: ReimInvFile): void {
  const href = downloadLink(f)
  if (!href) {
    toast(`该发票没有实体附件可下载（E5 前的历史档只存了元数据）：${f.name}`, 'err')
    return
  }
  window.open(href, '_blank')
}
</script>

<template>
  <!-- 查看抽屉: 字段 + 网银备注 + 发票 + 审批节点(置底), 只读无动作 (Z4: 自绘壳收编通用 Drawer) -->
  <Drawer
    :open="true"
    size="sm"
    module="finance"
    :title="`报销单 ${row.id}`"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ row.person }} · {{ row.dept || '—' }} · {{ money(row.amount) }} 元
    </template>

    <!-- 滚动统一归弹窗壳，不再内包自滚容器 -->
    <div class="pt-4">
      <div>
        <div
          v-for="[k, v] in fieldRows(row)"
          :key="k"
          class="flex items-baseline justify-between gap-4 border-b border-line px-3.5 py-2.5 text-[13px] odd:bg-bg"
        >
          <span class="shrink-0 text-ink-3">{{ k }}</span>
          <span class="min-w-0 break-all text-right font-semibold text-ink">{{ v }}</span>
        </div>
      </div>

      <!-- 财务可调整费用归属月 (跨月补报; 仅 reim.finance 点 + 实 API 轨) -->
      <div
        v-if="canAdjustMonth"
        class="flex items-center gap-2 border-b border-line bg-bg px-3.5 py-2.5 text-[13px]"
      >
        <span class="shrink-0 text-ink-3">调整费用归属月</span>
        <OaDateField
          v-model="monthInput"
          kind="month"
          class="h-8 flex-1 text-[12.5px]"
        />
        <button
          type="button"
          class="btn sm shrink-0"
          :disabled="savingMonth"
          @click="saveMonth"
        >
          保存
        </button>
      </div>

      <!-- 未定档事实警示 (SRC Reim.vue:338-343 后半逐字；前半「请财务先补定档」随补定档动作退役)：
             这类单多是早期同步来的历史档，没有这一段就没人知道为什么款打不出去 -->
      <div
        v-if="showsUndockedWarn(row)"
        class="mt-4 rounded-[9px] bg-warn-soft px-3.5 py-2.5 text-[11.5px] leading-[1.6] text-warn"
      >
        这张单的<b>用途与打款备注还没定档</b>。 打款备注是银行流水核销的唯一钩子，空着会让这笔支出永远对不上账。
      </div>

      <!-- 驳回意见回显 (SRC Reim.vue:344-347)：只在这一态带着未处理完的驳回意见；
             取最新那条「驳回 · …」留痕，reject_note 后端只写不读、读侧不下发 -->
      <div
        v-if="currentRejectNote(row)"
        class="mt-4 rounded-[9px] bg-warn-soft px-3.5 py-2.5 text-[11.5px] leading-[1.6] text-warn"
      >
        <b>{{ REJECT_VIEW_LABEL }}</b>{{ currentRejectNote(row) }}
      </div>

      <div
        v-if="['待付款', '已付款'].includes(row.state)"
        class="mt-4 rounded-[10px] border border-line bg-bg p-4"
      >
        <div class="text-[12.5px] font-bold text-ink">
          网银打款备注
        </div>
        <div class="mt-2 flex items-center justify-between gap-3">
          <span class="font-mono text-[13px] font-semibold text-ink">{{ payNoteText(row) }}</span>
          <button
            class="btn sm shrink-0"
            @click="copyNote(row)"
          >
            复制备注
          </button>
        </div>
      </div>

      <div class="mt-4">
        <div class="text-[12.5px] font-bold text-ink">
          发票附件
        </div>
        <div class="mt-2 space-y-2">
          <div
            v-for="f in invShow"
            :key="f.id"
            class="flex items-center justify-between rounded-[9px] border border-line bg-bg px-3.5 py-2.5 text-[12.5px]"
          >
            <span class="min-w-0 truncate text-ink">{{ f.name }} <span class="text-ink-3">{{ fileSize(f.size) }}</span></span>
            <span class="flex shrink-0 items-center gap-1">
              <!-- 双钮 (2026-12-22 预览单源): 可预览「预览」+「下载」, 空 path 历史档不显预览且下载仍给原提示句 -->
              <a
                v-if="previewLink(f)"
                class="btn sm shrink-0"
                :href="previewLink(f)"
                target="_blank"
                rel="noopener"
              >预览</a>
              <button
                class="btn sm shrink-0"
                @click="download(f)"
              >
                下载
              </button>
            </span>
          </div>
          <div
            v-if="!invShow.length"
            class="text-[12.5px] text-ink-3"
          >
            无附件
          </div>
        </div>
      </div>

      <!-- 流程节点统一放在抽屉最下方（F149 · 甲方 0923-2#5「所有的流程阶段流转展示统一放在最下方，
             节点展示方式照原 UI 还原」）：先看单据内容，最后看它走到了哪一步。节点条与结算两弹窗、
             通用流程待办抽屉共用 ApprovalFlow 一份渲染；留痕明细照 SRC Reim.vue 同位置跟在节点条后 -->
      <div class="card mt-4 p-[18px]">
        <div class="mb-2 text-[13.5px] font-bold text-ink">
          审批节点
        </div>
        <ApprovalFlow :flow="flow" />
        <template v-if="trail.length">
          <div class="mb-2 mt-3.5 text-[13px] font-bold text-ink">
            流转留痕
          </div>
          <div class="tl">
            <div
              v-for="(t, i) in trail"
              :key="i"
              class="tl-item"
              :class="i === 0 ? 'cur' : 'ok'"
            >
              <div class="tl-t">
                {{ t.what }}
              </div>
              <div class="tl-m">
                {{ t.who }} · {{ t.at }}
              </div>
            </div>
          </div>
        </template>
      </div>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 关闭
        </button>
      </div>
    </template>
  </Drawer>
</template>
