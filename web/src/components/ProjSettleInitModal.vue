<script setup lang="ts">
// 发起 / 修改重提结算申请弹窗 — 对照 SRC web/src/components/settle/ApplyForm.vue (diff-R13 §7 47–48)
// 双入口同一份: 结算管理全局发起(?new=1 老链接) + 项目详情「结算申请」页签; 传 exist = 修改重提形态
// V236 结算批次化: 发起形态支持多家供应商各一条明细 (SettleBatchItemEditor), Σ总价供 PM 核对,
// 提交走 /settle/create-batch 同事务全或无; 重提形态 = 单条目复用同一路径 (供应商锁定, 行为照旧)。
// 定价按结算周期月落价格区间带出(不是今天的价); 明细全列出、手改的格子换月也不覆盖
import { computed, reactive, ref, watch } from 'vue'
import { AlertTriangle, Plus, Save, Send, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import SettleBatchItemEditor from '@/components/ProjSettleBatchItemEditor.vue'
import SettleModalCard from '@/components/SettleModalCard.vue'
import SettleWideModal from '@/components/SettleWideModal.vue'
import OaSelect from '@/components/OaSelect.vue'
import AttachPicker from '@/components/AttachPicker.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import type { AttachFile } from '@/biz/attach'
import { PROJECTS, projBizOwners, type Project } from '@/data/projects'
import { defaultPayMonth, projSettleLocked, SETTLE_RETURNED } from '@/biz/settle'
import type { SettleBatchItem } from '@/biz/settle'
import { applyBatchKey, terminalProjConfirmText } from '@/biz/settleBatch'
import { projOptionText } from '@/biz/proj'
import {
  SETTLE_API_ON,
  createApplyBatch,
  resubmitApply,
  resubmitApplyBatch,
  supName,
} from '@/data/settles';
// 打款公司下拉单源 = 字典 payer 行: 弹窗打开即拉 (与系统管理「打款公司」卡同账, D4② 字典型台账消费点即拉)
import { syncSystemFromApi } from '@/data/system';
import { WAYS } from '@/biz/state-texts.gen';
import type { SettleApply, SettleLine } from '@/data/settles'
import { supUsableOf } from '@/data/suppliers'
import { toast } from '@/stores/toast'
import { money, todayText } from '@/utils/format'
import { decSum } from '@/biz/decimal'

const props = defineProps<{
  open: boolean
  /** 项目详情入口传该项目(项目锁死); null = 结算管理全局入口(多项目下拉) */
  project: Project | null
  supId: string
  /** 传入 = 修改重提形态(已回退的单): 标题/副题/页脚与「不能默默换组合」的判据都跟着换 */
  exist?: SettleApply | null
  /** 传入 = 编辑草稿批次 (V236 刀③): 按批内草稿行预填多条目, 保存仍走 create-batch 立新批
   *  (旧批由列表侧 draft-delete 收, 两步保存); 与 exist 互斥, exist 优先 */
  batch?: SettleApply[] | null
  /** 叠层 z-index (客户对账审批入口 z-[80]); 不传时 Drawer 壳缺省 z-50 */
  zIndex?: string
}>()
const emit = defineEmits<{ close: []; saved: [] }>()

/** 付款日预显与「本月」缺省用的今天 (本仓无 serverTime 通道，与月报那侧同一份本机日期口径) */
const today = todayText()

const editing = computed(() => !!props.exist)
/** 编辑草稿批次的批内行 (重提形态下恒空: exist 优先) */
const batchRows = computed<SettleApply[]>(() => (editing.value ? [] : (props.batch ?? [])))
/** 整批重提形态 (计划档 §3.3): 传 batch 且全为已回退 —— 供应商与项目锁定、不可增删条目 */
const resubmitBatch = computed(() => !editing.value && batchRows.value.length > 0
  && batchRows.value.every((r) => r.state === SETTLE_RETURNED))
const isResubmit = computed(() => editing.value || resubmitBatch.value)
const batchKey = computed(() => (batchRows.value[0] ? applyBatchKey(batchRows.value[0]) : ''))
/** 上一轮意见复述: 单张重提吃 exist.note, 整批重提吃批内行 note (整批共用同一份) */
const prevNote = computed(() => (editing.value ? (props.exist?.note ?? '') : (batchRows.value[0]?.note ?? '')))
const modalTitle = computed(() => {
  if (editing.value) return `修改并重新提交：${props.exist?.id ?? ''}`
  if (resubmitBatch.value) return `修改并重新提交：${batchKey.value}`
  if (batchRows.value.length === 1 && batchRows.value[0]) return `编辑草稿：${batchRows.value[0].id}`
  if (batchRows.value[0]) return `编辑结算批次：${applyBatchKey(batchRows.value[0])}`
  return '发起结算申请'
})
const resubmitVer = computed(() => (editing.value ? (props.exist?.ver || 1) : (batchRows.value[0]?.ver || 1)))
/** 项目锁死：项目详情入口、重提与编辑批次都锁 —— 换项目等于把一张已核过明细的单挪到别的项目下 */
const lockProj = computed(() => !!props.project || editing.value || batchRows.value.length > 0)
const state = reactive({
  proj: '',
  note: '',
  items: [] as SettleBatchItem[],
  /** 整批共用附件 (计划档 §3.3): 重提/编辑草稿回显原有, 新建空 */
  attachments: [] as AttachFile[],
})
const { isDirty } = useFormDirty(state, () => props.open)
/** 各条目的预填明细 (与 items 平行对位, 增删条同步): 编辑批次 = 草稿行已填的数, 其余 null = 按日报现铺 */
const prefill = ref<Array<SettleLine[] | null>>([])
/** 条目稳定唯一键：删首家后其余子项不因下标移位被复用/重置 */
const itemKeys = ref<number[]>([])
let itemSeq = 0
function nextItemKey(): number {
  itemSeq += 1
  return itemSeq
}
const err = reactive({ msg: '' })
const saving = ref(false)

/** 下拉里的项目：重提/编辑批次只留本张那一项；新建包含已终止/已收款项目（选中时弹二次确认, ADR 0011） */
const projOpts = computed<Project[]>(() => {
  const lock = editing.value ? props.exist?.proj : (batchRows.value[0]?.proj ?? props.project?.id)
  return PROJECTS.filter((p) => !lock || p.id === lock)
})
/** 项目下拉选项 (通用单选下拉 OaSelect): 复用 projOpts 过滤口径, 只改渲染壳 (值=项目id/标签=项目名) */
const settleProjOptions = computed(() => projOpts.value.map((p) => ({ v: p.id, t: projOptionText(p) })))
/** 切到已终止/已收款项目的待确认态 (仅新建形态生效; 在途重提/编辑草稿不弹) */
const pendingProj = ref<string | null>(null)
const pendingProjDesc = computed(() => {
  const p = PROJECTS.find((x) => x.id === pendingProj.value)
  return p ? terminalProjConfirmText(p.name, p.state) : ''
})
function onProjPick(next: string): void {
  if (editing.value || batchRows.value.length > 0 || next === state.proj) {
    state.proj = next
    return
  }
  const target = PROJECTS.find((p) => p.id === next)
  if (target && projSettleLocked(target)) {
    pendingProj.value = next
    return
  }
  state.proj = next
}
function confirmProjPick(): void {
  const next = pendingProj.value
  pendingProj.value = null
  if (next) state.proj = next
}
/** 全局入口遇到无可用项目时的兜底提示 */
const noProj = computed(() => projOpts.value.length ? '请选择项目' : '当前没有可发起结算的项目')
/** 项目的商务负责人（对齐后端 STL-0026）：草稿与提交一体校验 */
const bizOwner = computed(() => projBizOwners(
  props.project ?? PROJECTS.find((p) => p.id === state.proj) ?? null,
).join('、'))
/** 项目在该弹窗可发起档的供应商 (条目默认值/添加时按它轮转; supUsableOf 单源) */
function usableSupsOf(projId: string): string[] {
  return (PROJECTS.find((p) => p.id === projId)?.parties ?? [])
    .filter((q) => supUsableOf(q.sup)).map((q) => q.sup)
}

/** 子组件 refs (check/packLines/sumTotal 由子暴露; 下标与 items 对位, 长度随 items 截断防脏引用) */
const itemRefs = ref<Array<InstanceType<typeof SettleBatchItemEditor> | null>>([])
watch(() => state.items.length, (n) => { itemRefs.value.length = n })
/** Σ总价 (核对用): 各条目合计之和 —— 合计与提交共用子组件那一份 draftLines 构造, 不另算一套 */
const sumTotal = computed(() => decSum(itemRefs.value.map((r) => r?.sumTotal ?? 0)))
const totalLinesCount = computed(() => state.items.reduce((n, it) => n + it.lines.length, 0))

/** 空条目 (period/payMonth/company/method 缺省照旧弹窗口径) */
function blankItem(sup = ''): SettleBatchItem {
  const period = today.slice(0, 7)
  return {
    sup,
    period,
    payMonth: defaultPayMonth(period, today),
    company: '',
    // BR-STL-13：默认「月中月末各半」，不是下拉第一项
    method: WAYS[2] ?? '月中月末各半',
    pmTouched: false,
    lines: [],
  }
}

/** 添加供应商: 默认取该项目还没被选过的第一家可发起档; 同供应商禁止重复添加 */
function addItem(): void {
  const taken = state.items.map((it) => it.sup)
  const next = usableSupsOf(state.proj).find((s) => !taken.includes(s)) ?? ''
  state.items.push(blankItem(next))
  prefill.value.push(null)
  itemKeys.value.push(nextItemKey())
}
function removeItem(i: number): void {
  state.items.splice(i, 1)
  prefill.value.splice(i, 1)
  itemKeys.value.splice(i, 1)
}

watch(() => props.open, (o) => {
  if (!o) return
  void syncSystemFromApi().catch(() => {})
  const e = props.exist
  const b = batchRows.value
  // 缺省项目取**下拉里的第一项**而不是 PROJECTS[0]：已终止/已完结的项目不进下拉（BR-STL-11），
  // 拿全量列表的首项会让状态里停着一个界面上选不中的项目
  state.proj = e?.proj ?? b[0]?.proj ?? props.project?.id ?? projOpts.value[0]?.id ?? ''
  state.note = b[0]?.note ?? ''
  state.attachments = e ? [...(e.attachments ?? [])] : b.length ? [...(b[0]?.attachments ?? [])] : []
  err.msg = ''
  if (e) {
    // 重提 = 单条目回填母本 (供应商锁定, 组合扣自己, 行为照旧)
    state.items = [{
      sup: e.sup,
      period: e.month,
      payMonth: e.payMonth,
      company: e.payer,
      method: e.way,
      pmTouched: true,
      lines: [],
    }]
    prefill.value = [null]
  } else if (resubmitBatch.value) {
    // 整批重提: 按批内全部供应商预填多条目 (供应商锁定、不可增删条目)
    state.items = b.map((r) => ({
      sup: r.sup,
      period: r.month,
      payMonth: r.payMonth,
      company: r.payer,
      method: r.way,
      pmTouched: true,
      lines: [],
    }))
    prefill.value = b.map(() => null)
  } else if (b.length) {
    // 编辑草稿批次 (V236 刀③): 按批内草稿行预填多条目 —— 条目可增删改(不锁供应商), 明细按草稿数回填;
    // 备注整批同份照回; 保存 = create-batch 立新批, 旧批由列表侧收 (两步保存, 批次号换新)
    state.items = b.map((r) => ({
      sup: r.sup,
      period: r.month,
      payMonth: r.payMonth,
      company: r.payer,
      method: r.way,
      pmTouched: true,
      lines: [],
    }))
    prefill.value = b.map((r) => r.lines)
  } else {
    // 带入的供应商仍属于该项目则保留 (哪怕暂时不可发起 —— 首开冲掉带入值是本刀之前修过的坑),
    // 不属于（含空）才回落可发起档第一家（supUsableOf 单源, 回落到不可发起档会显示空白）
    const parties = PROJECTS.find((p) => p.id === state.proj)?.parties ?? []
    const sup0 = parties.some((q) => q.sup === props.supId)
      ? props.supId
      : (usableSupsOf(state.proj)[0] ?? '')
    state.items = [blankItem(sup0)]
    prefill.value = [null]
  }
  itemKeys.value = state.items.map(() => nextItemKey())
})

/** 换项目 → 各条目的供应商不属于新项目时回落（parties 语义与带入保留一致: 在项目里就保留,
 *  哪怕暂不可发起; 重复/不在才重置。重铺由子组件的 [proj, sup] watch 负责, 这里只重置 sup 值）；
 *  编辑批次项目锁死且供应商照批内原样 (被移出项目的由条目校验显式挡, 不静默换成别家) */
watch(() => state.proj, () => {
  if (editing.value || batchRows.value.length || !state.items.length) return
  const parties = PROJECTS.find((p) => p.id === state.proj)?.parties ?? []
  const usable = usableSupsOf(state.proj)
  const taken: string[] = []
  for (const it of state.items) {
    if (!parties.some((q) => q.sup === it.sup) || taken.includes(it.sup)) {
      it.sup = usable.find((s) => !taken.includes(s)) ?? ''
    }
    if (it.sup) taken.push(it.sup)
  }
})

/** 提交前校验，一次只报一条（顺序照 SRC checkApplyForm）；多条目带「第 N 家」前缀定位 */
function check(submit: boolean): string {
  if (!state.proj) return noProj.value
  if (!bizOwner.value) return '该项目尚未指定商务负责人，保存草稿与提交审批前需在项目详情补充'
  if (!state.items.length) return '至少要有一条供应商明细'
  for (let i = 0; i < state.items.length; i++) {
    const it = state.items[i]
    if (!it) continue
    const bad = itemRefs.value[i]?.check(submit)
    if (bad) {
      return state.items.length > 1 ? `第 ${i + 1} 家（${supName(it.sup) || '未选'}）：${bad}` : bad
    }
  }
  // 同供应商禁止重复添加 (后端组合闸也会拦, 前端先把话说清)
  const sups = state.items.map((it) => it.sup)
  if (new Set(sups).size !== sups.length) return '同一供应商在一批里只能有一条明细，请合并或删除重复项'
  return ''
}

async function write(submit: boolean): Promise<void> {
  if (saving.value) return
  const bad = check(submit)
  if (bad) {
    err.msg = bad
    return
  }
  saving.value = true
  err.msg = ''
  try {
    if (editing.value && props.exist) {
      // 重提 = 先把这一轮改的话写进行里，再走「回待商务审批 + 全链重走」那一步
      const it = state.items[0]
      if (!it) return
      await resubmitApply(props.exist, {
        month: it.period, payMonth: it.payMonth, payer: it.company,
        way: it.method, note: state.note, lines: itemRefs.value[0]?.packLines() ?? [],
        attachments: state.attachments,
      })
      toast('已重新提交，版本留痕，全链路重走')
    } else if (resubmitBatch.value) {
      await resubmitApplyBatch(batchRows.value, state.items.map((it, i) => ({
        month: it.period, payMonth: it.payMonth, payer: it.company,
        way: it.method, note: state.note, lines: itemRefs.value[i]?.packLines() ?? [],
        attachments: state.attachments,
      })))
      toast('已重新提交，版本留痕，全链路重走')
    } else {
      const rows = await createApplyBatch({
        items: state.items.map((it, i) => ({
          proj: state.proj, sup: it.sup, month: it.period, payMonth: it.payMonth,
          payer: it.company, way: it.method, note: state.note,
          lines: (itemRefs.value[i]?.packLines() ?? []) as SettleLine[],
          asDraft: !submit,
          attachments: state.attachments,
        })),
      })
      // 回执照旧两句话 (测试钉原句); 多家批次尾巴带家数, 单家落原句
      const n = rows.length
      toast(`${submit ? '已提交，进入商务审批' : '已存为草稿'}${n > 1 ? `（${n} 家）` : ''}`)
    }
    // 回执由表单自己发 (SRC write 同位)：两处入口若各写一遍，漏一处就等于提交后没声
    emit('saved')
  } catch (e) {
    err.msg = e instanceof Error ? e.message : String(e)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <!-- 结算申请发起/重提宽弹窗：复用 SettleWideModal 统一顶栏/滚体/底栏及遮罩 Esc 判脏协议 -->
  <SettleWideModal
    v-if="open"
    :open="true"
    :title="modalTitle"
    :z-index="zIndex"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #crumb>
      <span>结算管理</span>
      <span>/</span>
      <b class="text-[12.5px] text-ink">{{ modalTitle }}</b>
      <span class="rounded-full bg-accent-soft px-2 py-0.5 text-[11.5px] font-semibold text-accent">
        {{ state.items.length }} 家 · {{ totalLinesCount }} 项
      </span>
      <span
        v-if="isResubmit"
        class="rounded-full bg-warn-soft px-2 py-0.5 text-[11.5px] font-semibold text-warn"
      >
        同一实例重提，版本 v{{ resubmitVer }} · 五个审批节点全部重走
      </span>
    </template>

    <template #tools>
      <div
        v-if="state.proj"
        class="flex items-center gap-1.5 text-[12px]"
      >
        <span class="text-ink-3">商务负责人：</span>
        <span
          v-if="bizOwner"
          class="font-semibold text-ink-2"
        >{{ bizOwner }}</span>
        <span
          v-else
          class="font-semibold text-down"
        >未指定</span>
      </div>
    </template>

    <!-- 修改重提态的上一轮驳回意见警示横幅置主头上方 -->
    <div
      v-if="isResubmit && prevNote"
      class="flex items-start gap-2.5 rounded-[9px] border border-warn/30 bg-warn-soft px-3.5 py-2.5 text-[12.5px] leading-[1.6] text-ink"
    >
      <AlertTriangle class="mt-0.5 h-4 w-4 shrink-0 text-warn" />
      <span>上一轮意见：{{ prevNote }}</span>
    </div>

    <!-- 主头同行：左侧项目选择与说明，右侧「添加供应商」 -->
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-[10px] border border-line-2 bg-bg px-3.5 py-2.5">
      <div class="flex min-w-[280px] flex-1 flex-wrap items-center gap-x-3 gap-y-1.5">
        <div class="flex min-w-[300px] max-w-[520px] flex-1 items-center gap-2">
          <span class="shrink-0 text-[12.5px] font-semibold text-ink-2">
            项目 <span class="text-down">*</span>
          </span>
          <OaSelect
            :model-value="state.proj"
            class="min-w-0 flex-1"
            size="md"
            :disabled="lockProj"
            :options="settleProjOptions"
            placeholder="请选择项目"
            @update:model-value="onProjPick"
          />
        </div>
        <span
          v-if="!projOpts.length"
          class="text-[12px] text-down"
        >
          {{ noProj }}
        </span>
        <span
          v-else
          class="text-[12px] text-ink-3"
        >
          一批可为多家供应商各立一条明细，逐条填各自的周期与打款口径，一次提交
        </span>
      </div>
      <button
        v-if="!isResubmit"
        type="button"
        class="btn shrink-0"
        :disabled="!state.proj"
        @click="addItem"
      >
        <Plus class="h-[14px] w-[14px]" /> 添加供应商
      </button>
    </div>

    <div
      v-if="state.proj && !bizOwner"
      class="flex items-start gap-2.5 rounded-[9px] border border-down/30 bg-down/5 px-3.5 py-2.5 text-[12.5px] leading-[1.6] text-down"
    >
      <AlertTriangle class="mt-0.5 h-4 w-4 shrink-0 text-down" />
      <span>该项目尚未指定<b>商务负责人</b> —— 保存草稿与提交审批前需在项目详情补充。</span>
    </div>

    <div class="space-y-3">
      <SettleBatchItemEditor
        v-for="(it, i) in state.items"
        :key="itemKeys[i] ?? i"
        :ref="(el) => { itemRefs[i] = el as InstanceType<typeof SettleBatchItemEditor> | null }"
        :proj="state.proj"
        :index="i"
        :item="it"
        :removable="!isResubmit && state.items.length > 1"
        :editing="isResubmit"
        :exist="resubmitBatch ? (batchRows[i] ?? null) : exist"
        :prefill-lines="prefill[i] ?? null"
        :taken-sups="state.items.filter((_, j) => j !== i).map((x) => x.sup).filter(Boolean)"
        :today="today"
        @remove="removeItem(i)"
      />
    </div>

    <!-- 整批共用附件收为表下独立细灰框卡片 -->
    <SettleModalCard
      tone="plain"
      body-class="px-3.5 py-2.5"
    >
      <AttachPicker
        v-model="state.attachments"
        :api-on="SETTLE_API_ON"
        biz="settle"
        :limit="5"
        label="附件（整批共用，可空，至多 5 个，单个不超过 30MB）"
      />
      <div class="mt-1.5 text-[12px] text-ink-3">
        pdf / 图片 / Word / Excel / PPT 可在线预览，其它格式下载查看
      </div>
    </SettleModalCard>

    <template #footer>
      <input
        v-model="state.note"
        type="text"
        class="h-[36px] min-w-[220px] flex-1 rounded-[9px] border border-line-2 bg-bg px-3 text-[12.5px] text-ink outline-none transition-colors focus:border-accent focus:ring-[3px] focus:ring-accent-soft"
        :disabled="saving"
        placeholder="补充说明（整批共用，随每张申请落库）"
      >
      <div class="ml-auto flex flex-wrap items-center gap-2">
        <div class="mr-1 flex items-baseline whitespace-nowrap">
          <span class="text-[12.5px] font-semibold text-ink-2">{{ state.items.length > 1 ? `本批合计（${state.items.length} 家）：` : '结算申请总额：' }}</span>
          <span class="font-mono text-[17px] font-extrabold tabular-nums tracking-[-0.02em] text-chart-line">{{ money(sumTotal) }}</span>
        </div>
        <button
          type="button"
          class="btn"
          @click="emit('close')"
        >
          <X class="h-[14px] w-[14px]" /> 取消
        </button>
        <button
          v-if="!isResubmit"
          type="button"
          class="btn"
          :disabled="saving || (!!state.proj && !bizOwner)"
          @click="write(false)"
        >
          <Save class="h-[14px] w-[14px]" /> 存草稿
        </button>
        <button
          type="button"
          class="btn primary"
          :disabled="saving || (!!state.proj && !bizOwner)"
          @click="write(true)"
        >
          <Send class="h-[14px] w-[14px]" /> {{ isResubmit ? '重新提交' : (state.items.length > 1 ? `提交审批（${state.items.length} 家）` : '提交审批') }}
        </button>
      </div>
    </template>

    <template #footer-hint>
      <!-- 校验与写库失败的话都落这一格（弹窗不关，改完再点）；用 p 而不是 div：行内红注与
           未开号 badge 也是 text-down，那一格要能被测试稳定选中 -->
      <p
        v-if="err.msg"
        class="text-[12.5px] font-semibold text-down"
      >
        {{ err.msg }}
      </p>
      <span class="ml-auto text-ink-3">提交后明细就锁定了，只有被退回时才能改 · Esc 关闭</span>
    </template>

    <template #extra>
      <ConfirmBox
        v-if="pendingProj !== null"
        title="项目状态确认"
        :consequence="pendingProjDesc"
        ok-text="确认继续"
        cancel-text="取消"
        @close="pendingProj = null"
        @ok="confirmProjPick"
      />
    </template>
  </SettleWideModal>
</template>
