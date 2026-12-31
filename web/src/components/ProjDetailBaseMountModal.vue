<script setup lang="ts">
// 执行计价明细挂载基地与参考价抽屉 (ticket 03):
// 支持同时挂载多个已启用基地经营核算的基地, 按基地独立维护执行参考价 (留空=价未定);
// 首次报价免原因, 修改/清空/取消挂载已有报价必填调价原因; 顶部一致展示锁定状态与原因。
import { computed, reactive, shallowRef } from 'vue'
import { Save, TriangleAlert, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import PriceChangeReasonField from '@/components/PriceChangeReasonField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { basePricingNeedsReason, comboApText, type PricingItem } from '@/biz/pricing'
import { priceInputText } from '@/biz/money'
import { decFieldError } from '@/biz/validators'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import { pricingWriteError, saveDetailBases, type BaseMountItemInput, type Project } from '@/data/projects'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ open: boolean; project: Project | null; detail: PricingItem | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

interface BaseDraft {
  checked: boolean
  ap: string
}

interface BaseRow {
  baseId: string
  baseCode: string
  baseName: string
  mounted: boolean
  initialAp: string
}

const state = reactive({ drafts: {} as Record<string, BaseDraft>, reason: '' })
const err = shallowRef('')
const saving = shallowRef(false)
const { isDirty } = useFormDirty(state, () => props.open && !!props.project && !!props.detail)

const baseRows = computed<BaseRow[]>(() => {
  const detail = props.detail
  if (!detail) return []
  const byId = new Map<string, BaseRow>()
  for (const b of PRICING_CONFIG.operatingBases ?? []) {
    byId.set(b.id, { baseId: b.id, baseCode: b.code, baseName: b.name, mounted: false, initialAp: '' })
  }
  for (const m of detail.baseMounts) {
    byId.set(m.baseId, {
      baseId: m.baseId,
      baseCode: m.baseCode,
      baseName: m.baseName,
      mounted: true,
      initialAp: priceInputText(m.ap),
    })
  }
  return Array.from(byId.values())
})

const blocks = computed(() => baseRows.value.map((row) => ({
  row,
  draft: state.drafts[row.baseId] ?? { checked: false, ap: '' },
})))

const checkedItems = computed<BaseMountItemInput[]>(() =>
  baseRows.value
    .filter((r) => state.drafts[r.baseId]?.checked)
    .map((r) => {
      const raw = (state.drafts[r.baseId]?.ap ?? '').trim()
      return {
        baseId: r.baseId,
        baseCode: r.baseCode,
        baseName: r.baseName,
        ap: raw === '' ? null : raw,
      }
    }),
)

const reasonRequired = computed(() =>
  props.detail ? basePricingNeedsReason(props.detail.baseMounts, checkedItems.value) : false,
)

function priceError(raw: string): string {
  return decFieldError(raw, '需为非负数字', '不能为负数')
}

const inlineErr = computed(() => {
  for (const r of baseRows.value) {
    const d = state.drafts[r.baseId]
    if (!d?.checked) continue
    const e = priceError(d.ap)
    if (e) return `「${r.baseName}」执行参考价${e}`
  }
  return ''
})

useResetOnOpen(computed(() => props.open), () => {
  if (!props.detail) return
  void loadPricingConfig().catch(() => {})
  state.drafts = Object.fromEntries(
    baseRows.value.map((r) => [r.baseId, { checked: r.mounted, ap: r.initialAp }]),
  )
  state.reason = ''
  err.value = ''
})

function toggleBase(baseId: string): void {
  const d = state.drafts[baseId]
  if (d) d.checked = !d.checked
}

async function save(): Promise<void> {
  if (!props.project || !props.detail || !props.detail.comboId || saving.value) return
  err.value = ''
  if (inlineErr.value) return
  saving.value = true
  const ok = await submitWithToast(async () => {
    if (reasonRequired.value && !state.reason.trim()) {
      const msg = '修改已有报价必须填写调价原因'
      err.value = msg
      throw new Error(msg)
    }
    try {
      await saveDetailBases(props.project!.id, props.detail!.comboId!, checkedItems.value, state.reason)
    } catch (e) {
      const msg = pricingWriteError(e)
      err.value = msg
      throw new Error(msg)
    }
  }, '基地挂载与参考价已保存')
  saving.value = false
  if (ok) emit('saved')
}
</script>

<template>
  <Drawer
    v-if="open && project && detail"
    :open="true"
    size="md"
    title="挂载基地与执行参考价"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ detail.stage || '—' }} · {{ detail.type }} · {{ detail.unit }}（项目参考价 {{ comboApText(detail.ap) }}）
    </template>

    <div
      v-if="detail.keyLocked || detail.deleteLocked"
      class="mb-4 flex items-start gap-2.5 rounded-sm border border-warn/30 bg-warn-soft px-4 py-3 text-[12.5px] leading-[1.7] text-warn"
    >
      <TriangleAlert class="mt-[3px] h-4 w-4 shrink-0" />
      <div>
        <div class="font-semibold">
          {{ detail.keyLocked ? '该明细已生业务锁定（不可删或改类型/单位，变更请走停用并新增）' : '该明细当前禁止直接删除（须先取消全部供应商与基地挂载）' }}
        </div>
        <div
          v-if="(detail.keyLockReasons.length || detail.deleteLockReasons.length)"
          class="mt-0.5 text-ink-2"
        >
          原因：{{ (detail.keyLocked ? detail.keyLockReasons : detail.deleteLockReasons).join('、') }}
        </div>
      </div>
    </div>

    <OaModalCard>
      <div
        v-if="!blocks.length"
        class="rounded-[9px] border border-line px-4 py-6 text-center text-[12.5px] text-ink-3"
      >
        暂无已开启「基地经营核算」的启用基地。
      </div>

      <template v-else>
        <div class="grid grid-cols-[28px_1fr_110px_140px] gap-2 border-b border-line pb-2 text-[12.5px] text-ink-3">
          <span>挂载</span>
          <span>基地名称</span>
          <span>基地编码</span>
          <span>基地执行参考价</span>
        </div>
        <div
          v-for="x in blocks"
          :key="x.row.baseId"
          class="base-mount-row mt-3 grid grid-cols-[28px_1fr_110px_140px] items-center gap-2"
        >
          <input
            type="checkbox"
            class="h-4 w-4 accent-accent"
            :checked="x.draft.checked"
            @change="toggleBase(x.row.baseId)"
          >
          <span class="min-w-0 truncate text-[13px] font-semibold text-ink">{{ x.row.baseName }}</span>
          <span class="text-[12.5px] text-ink-3">{{ x.row.baseCode || '—' }}</span>
          <input
            v-model="x.draft.ap"
            class="inp h-9 w-full text-[13px]"
            :class="{ 'border-down': x.draft.checked && !!priceError(x.draft.ap) }"
            placeholder="留空=价未定"
            :disabled="!x.draft.checked"
          >
        </div>
      </template>

      <PriceChangeReasonField
        v-model="state.reason"
        class="mt-5"
        :label="reasonRequired ? '调价原因 *' : '调价原因'"
        placeholder="首次报价免填；修改、清空或取消挂载已有报价必填"
      />
    </OaModalCard>

    <template #footer-hint>
      <span
        v-if="inlineErr || err"
        class="text-[12.5px] font-semibold text-down"
      >{{ inlineErr || err }}</span>
    </template>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          type="button"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          type="button"
          :disabled="saving || !!inlineErr"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ saving ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
