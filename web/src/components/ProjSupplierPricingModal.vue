<script setup lang="ts">
// 计价明细弹窗 — 对照 docs/shots/ref-project-supplier-pricing.png
// 与新增供应商共用「项目执行价格条目勾选表」(行源 = biz/pricing 的 pricingItemsOf, 按客户环节分组):
// 已挂载组合预勾选 + 回填当前执行价, 取消勾选 = 删该家该条价格条目 (不加二次确认);
// 缺 comboId 的旧挂载条目归表尾「历史条目」分组 (预勾选、可改价、提交走 legacy 三键);
// 执行价留空=价未定; 写路径统一走 data/projects 的 saveSupplierPricing (mock 轨本地重写 items+留痕, 接后端轨 await /api/project/pricing-save)
import { computed, reactive, shallowRef, watch } from 'vue'
import { Save, TriangleAlert, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import PriceChangeReasonField from '@/components/PriceChangeReasonField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { comboApText, pricingItemsOf } from '@/biz/pricing'
import { priceInputText } from '@/biz/money'
import { decFieldError } from '@/biz/validators'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import { SUPPLIERS } from '@/data/suppliers'
import {
  pricingWriteError, saveSupplierPricing,
  type ProjCombo, type ProjLine, type Project, type SupItemInput,
} from '@/data/projects'
import { toast } from '@/stores/toast'

const props = defineProps<{ open: boolean; project: Project | null; supId: string }>()
const emit = defineEmits<{ close: []; saved: [] }>()

interface DetailDraft {
  checked: boolean
  ap: string
}
interface Row {
  key: string
  comboId?: string
  csId: string
  csName: string
  stage: string
  type: string
  unit: string
  queue: string
  remark: string
  projectAp: number | null
  done: number
  legacy: boolean
  mounted: boolean
  initialAp: string
  unmountLocked: boolean
  unmountLockReasons: string[]
}
const state = reactive({ drafts: {} as Record<string, DetailDraft>, reason: '' })
const err = reactive({ msg: '' })
const { isDirty } = useFormDirty(state, () => props.open && !!props.project)

function comboOf(t: string, u: string, s: string): string {
  return `${t} · ${u} · ${s || '-'}`
}
/** 模板因子序 (配置面快照; 未拉到 = 空 → comboValsText 按 vals 原序拼) */
const templateCodes = (templateId?: string): string[] =>
  PRICING_CONFIG.templates.find((t) => t.id === templateId)?.factorCodes ?? []
/** 组合行 id → 项目组合行树节点 (树外 = 未命中, 当 legacy 行处理) */
function comboById(comboId?: string): { line: ProjLine; combo: ProjCombo } | null {
  if (!comboId) return null
  for (const l of props.project?.lines ?? []) {
    const c = l.combos.find((x) => x.id === comboId)
    if (c) return { line: l, combo: c }
  }
  return null
}
const apTextOf = (ap: number | string | null): string => priceInputText(ap)

/** 行源 = 项目组合行 (pricingItemsOf) + 表尾 legacy 旧挂载条目 (缺 comboId / 树外; 不与组合行重复) */
const itemRows = computed<Row[]>(() => {
  const p = props.project
  if (!p) return []
  const party = p.parties.find((q) => q.sup === props.supId)
  const items = party?.items ?? []
  const comboRows: Row[] = pricingItemsOf(p, templateCodes).filter((r) => !!r.comboId).map((r) => {
    const hit = items.find((x) => x.comboId === r.comboId)
    return {
      key: r.comboId, comboId: r.comboId, csId: r.customerStageId, csName: r.customerStageName,
      stage: r.stage, type: r.type, unit: r.unit, queue: r.queue, remark: r.remark,
      projectAp: r.ap, done: hit?.done ?? 0, legacy: false,
      mounted: !!hit, initialAp: hit ? apTextOf(hit.ap) : '',
      unmountLocked: hit?.unmountLocked === true,
      unmountLockReasons: hit?.unmountLockReasons ?? [],
    }
  })
  const seen = new Set(comboRows.flatMap((r) => [r.key, comboOf(r.type, r.unit, r.stage)]))
  const legacyRows: Row[] = []
  for (const i of items) {
    if (comboById(i.comboId)) continue
    const key = comboOf(i.type, i.unit, i.stage)
    if (seen.has(key)) continue
    seen.add(key)
    legacyRows.push({
      key, csId: '', csName: '', stage: i.stage, type: i.type, unit: i.unit, queue: '', remark: '',
      projectAp: null, done: i.done, legacy: true, mounted: true, initialAp: apTextOf(i.ap),
      unmountLocked: i.unmountLocked === true,
      unmountLockReasons: i.unmountLockReasons ?? [],
    })
  }
  return [...comboRows, ...legacyRows]
})
/** 按客户环节分组, legacy 条目归表尾「历史条目」分组 */
const groups = computed(() => {
  const out: { key: string; name: string; rows: Row[] }[] = []
  for (const r of itemRows.value) {
    if (r.legacy) continue
    const g = out.find((x) => x.key === r.csId)
    if (g) g.rows.push(r)
    else out.push({ key: r.csId, name: r.csName || r.csId || '—', rows: [r] })
  }
  const legacy = itemRows.value.filter((r) => r.legacy)
  if (legacy.length) out.push({ key: '__legacy', name: '历史条目', rows: legacy })
  return out
})
const blocks = computed(() => groups.value.map((g) => ({
  key: g.key,
  name: g.name,
  rows: g.rows.map((r) => ({ row: r, draft: state.drafts[r.key] ?? { checked: false, ap: '' } })),
})))

watch(() => props.open, (o) => {
  const p = props.project
  if (!o || !p) return
  // 组合行文案吃模板因子序 (配置面消费点即拉, D4②): 失败静默 (vals 原序兜底)
  void loadPricingConfig().catch(() => {})
  state.drafts = Object.fromEntries(itemRows.value.map((r) => [r.key, { checked: r.mounted, ap: r.initialAp }]))
  state.reason = ''
  err.msg = ''
})

function toggleRow(r: Row): void {
  const d = state.drafts[r.key]
  if (!d) return
  if (d.checked && r.mounted && r.unmountLocked) {
    toast(r.unmountLockReasons.join('、') || '存在未完结结算申请，暂不可取消挂载', 'err')
    return
  }
  d.checked = !d.checked
}

/** 勾选行 → 提交条目: 命中组合行走 comboId (+ legacy 投影三键), 未命中走 legacy 三键不带 comboId */
function rowOf(r: Row): SupItemInput {
  const ap = (state.drafts[r.key]?.ap ?? '').trim()
  const val = ap === '' ? null : Number(ap)
  return r.legacy
    ? { type: r.type, unit: r.unit, stage: r.stage, ap: val }
    : { comboId: r.comboId, type: r.type, unit: r.unit, stage: r.stage, ap: val }
}

const saving = shallowRef(false)

function priceError(raw: string): string {
  return decFieldError(raw, '需为非负数字', '不能为负数')
}
const inlineErr = computed(() => {
  for (const r of itemRows.value) {
    const d = state.drafts[r.key]
    if (!d?.checked) continue
    const e = priceError(d.ap)
    if (e) return `「${r.type} · ${r.unit} · ${r.stage || '-'}」执行价${e}`
  }
  return ''
})

async function save(): Promise<void> {
  const p = props.project
  if (!p || saving.value) return
  err.msg = ''
  if (inlineErr.value) return
  saving.value = true
  try {
    const rows = itemRows.value.filter((r) => state.drafts[r.key]?.checked).map(rowOf)
    const supName = SUPPLIERS.find((s) => s.id === props.supId)?.name ?? props.supId
    await saveSupplierPricing(p.id, props.supId, supName, rows, state.reason)
    toast('计价明细已保存')
    emit('saved')
  } catch (e) {
    // 行内红字保留 (toast 是补充不是替代), 校验/后端错误经全局 toast 再说一遍 (403 换成人话, 见 pricingWriteError)
    err.msg = pricingWriteError(e)
    toast(err.msg, 'err')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <!-- K6: 自绘居中壳收编 Drawer (整组件=这一个弹窗, 对外 API props/emits 原样; 1120px 多列行编辑走 lg) -->
  <Drawer
    v-if="open && project"
    :open="true"
    size="lg"
    :title="`计价明细 · ${SUPPLIERS.find((s) => s.id === supId)?.name ?? supId}`"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <div class="space-y-3">
      <div class="flex items-start gap-2.5 rounded-[8px] border border-warn/30 bg-warn-soft px-3.5 py-2.5 text-[12.5px] leading-[1.7] text-warn">
        <TriangleAlert class="mt-[3px] h-4 w-4 shrink-0" />
        <span>已有价格区间的条目，在这里改一次就把整条调价历史抹平成一个数了。</span>
      </div>

      <OaModalCard
        v-if="!blocks.length"
        body-class="px-4 py-6 text-center text-[12.5px] text-ink-3"
      >
        这个项目还没有计价配置，没有可勾选的执行价格条目
      </OaModalCard>

      <OaModalCard
        v-if="blocks.length"
        tone="table"
      >
        <div class="grid grid-cols-[28px_80px_80px_40px_160px_1fr_92px_112px_76px] gap-2 border-b border-line bg-page/70 px-3.5 py-2 text-[12px] font-semibold text-ink-3">
          <span>勾选</span>
          <span>执行环节</span>
          <span>数据类型</span>
          <span>单位</span>
          <span>队列</span>
          <span>备注</span>
          <span class="text-right">执行价（项目）</span>
          <span>本次执行价（AP）</span>
          <span class="text-right">已完成量</span>
        </div>
        <div
          v-for="g in blocks"
          :key="g.key"
          class="border-t border-line first:border-t-0"
        >
          <div class="bg-page/40 px-3.5 py-2 text-[12.5px] font-semibold text-ink-2">
            {{ g.name }}
          </div>
          <div
            v-for="x in g.rows"
            :key="x.row.key"
            class="pricing-row grid grid-cols-[28px_80px_80px_40px_160px_1fr_92px_112px_76px] items-center gap-2 border-t border-line/70 px-3.5 py-2.5"
          >
            <input
              type="checkbox"
              class="h-4 w-4 accent-accent disabled:cursor-not-allowed disabled:opacity-50"
              :checked="x.draft.checked"
              :disabled="x.row.mounted && x.row.unmountLocked && x.draft.checked"
              :title="x.row.mounted && x.row.unmountLocked ? (x.row.unmountLockReasons.join('、') || '存在未完结结算申请，暂不可取消挂载') : undefined"
              @change="toggleRow(x.row)"
            >
            <span
              class="min-w-0 break-words text-[13px] text-ink"
              :title="x.row.stage || undefined"
            >{{ x.row.stage || '—' }}<span
              v-if="x.row.mounted && x.row.unmountLocked"
              class="block text-[11.5px] font-normal text-warn"
            >{{ x.row.unmountLockReasons[0] || '存在未完结结算申请，暂不可取消挂载' }}</span></span>
            <span
              class="min-w-0 break-words text-[13px] text-ink"
              :title="x.row.type || undefined"
            >{{ x.row.type || '—' }}</span>
            <span class="text-[13px] text-ink">{{ x.row.unit || '—' }}</span>
            <span
              class="min-w-0 break-words text-[13px] text-ink"
              :title="x.row.queue || undefined"
            >{{ x.row.queue || '—' }}</span>
            <span
              class="min-w-0 truncate text-[13px] text-ink"
              :title="x.row.remark || undefined"
            >{{ x.row.remark || '—' }}</span>
            <span class="text-right text-[13px] font-semibold text-ink">{{ x.row.legacy ? '—' : comboApText(x.row.projectAp) }}</span>
            <input
              v-model="x.draft.ap"
              class="inp h-9 w-full text-[13px]"
              :class="{ 'border-down': x.draft.checked && !!priceError(x.draft.ap) }"
              placeholder="留空=价未定"
              :disabled="!x.draft.checked"
            >
            <span class="text-right text-[13px] font-semibold text-ink">{{ x.draft.checked ? x.row.done : '—' }}</span>
          </div>
        </div>
      </OaModalCard>

      <OaModalCard>
        <PriceChangeReasonField
          v-model="state.reason"
          placeholder="修改已有执行参考价/区间时必须填写"
        />
      </OaModalCard>
    </div>

    <template
      v-if="inlineErr || err.msg"
      #footer-hint
    >
      <span class="font-semibold text-down">{{ inlineErr || err.msg }}</span>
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
          class="btn primary"
          :disabled="saving"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> 保存
        </button>
      </div>
    </template>
  </Drawer>
</template>
