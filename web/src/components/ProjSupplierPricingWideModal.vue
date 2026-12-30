<script setup lang="ts">
// 项目供应商计价居中宽弹窗（复用 SettleWideModal 固定顶栏 / 可滚动主体 / 固定底栏 / 判脏锁关协议）：
// - 打开时载入当前项目全部已挂载供应商并纵向分组，无挂载时展示事实空态
// - 同一弹窗内维护不同供应商的执行计价明细挂载、执行参考价及价格区间增/改/删
// - 已有价格区间的条目只读显示当前生效价并通过区间能力调价，更新区间时保留其他区间与调价留痕
// - 保存失败保留尚未保存的输入与归属，支持修正后重试
import { computed, nextTick, reactive, shallowRef, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import SettleWideModal from '@/components/SettleWideModal.vue'
import ProjSupplierPricingSection from '@/components/ProjSupplierPricingSection.vue'
import ProjDetailPriceHistoryDrawer from '@/components/ProjDetailPriceHistoryDrawer.vue'
import { SETTLE_CUSTOMER_DETAIL_Z } from '@/biz/settleCustomer'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  buildAllSupplierDrafts,
  buildSupplierGroupDraft,
  findPartyItemIndex,
  isSupplierGroupDirty,
  planSupplierSave,
  supplierGroupNeedsReason,
  validateSupplierGroup,
  type SupplierGroupDraft,
} from '@/biz/supplierPricingDraft'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import { SUPPLIERS, refreshSuppliers } from '@/data/suppliers'
import {
  PROJ_HIDDEN_FIELDS,
  deleteRange,
  pricingWriteError,
  saveRange,
  saveSupplierPricing,
  type PricingLog,
  type Project,
} from '@/data/projects'
import { toast } from '@/stores/toast'

const props = withDefaults(defineProps<{
  open: boolean
  project: Project | null
  focusSupId?: string
}>(), {
  focusSupId: '',
})

const emit = defineEmits<{
  close: []
  saved: []
}>()

const state = reactive({
  groups: [] as SupplierGroupDraft[],
})
const saving = shallowRef(false)
const globalErr = shallowRef('')
const historyTarget = reactive({ open: false, detailId: '', label: '' })

const templateCodes = (templateId?: string): string[] =>
  PRICING_CONFIG.templates.find((t) => t.id === templateId)?.factorCodes ?? []

const supNameOf = (supId: string): string =>
  SUPPLIERS.find((s) => s.id === supId)?.name ?? supId

const { isDirty, capture } = useFormDirty(state, () => props.open && !!props.project)

function initFromProject(p: Project): void {
  state.groups = buildAllSupplierDrafts(p, supNameOf, templateCodes)
  globalErr.value = ''
  capture()
}

watch(
  () => props.open,
  async (isOpen) => {
    const p = props.project
    if (!isOpen || !p) return
    void loadPricingConfig().catch(() => {})
    void refreshSuppliers().catch(() => {})
    initFromProject(p)
    if (props.focusSupId) {
      await nextTick()
      const el = document.querySelector(`[data-test="sup-pricing-group"][data-sup-id="${props.focusSupId}"]`)
      if (el && typeof el.scrollIntoView === 'function') {
        el.scrollIntoView({ behavior: 'smooth', block: 'start' })
      }
    }
  },
)

const dirtyCount = computed(() => state.groups.filter((g) => isSupplierGroupDirty(g)).length)
const hiddenFields = computed(() => new Set(props.project ? (PROJ_HIDDEN_FIELDS[props.project.id] ?? []) : []))

function partyOf(p: Project | null, supId: string) {
  return p?.parties.find((q) => q.sup === supId)
}

function logsOf(supName: string): PricingLog[] {
  return (props.project?.pricingLogs ?? []).filter((l) => l.target === supName)
}

function openHistory(payload: { detailId: string; label: string }): void {
  historyTarget.detailId = payload.detailId
  historyTarget.label = payload.label
  historyTarget.open = true
}

function closeHistory(): void {
  historyTarget.open = false
}

async function save(): Promise<void> {
  const p = props.project
  if (!p || saving.value) return
  globalErr.value = ''
  for (const g of state.groups) g.error = ''

  const dirtyGroups = state.groups.filter((g) => isSupplierGroupDirty(g))
  if (!dirtyGroups.length) {
    toast('当前没有未保存的计价改动', 'info')
    return
  }

  // 全量前置校验：保留所有输入并把具体拒因归属到对应供应商
  let firstErr = ''
  for (const g of dirtyGroups) {
    const errMsg = validateSupplierGroup(g, partyOf(p, g.supId))
    if (errMsg) {
      g.error = errMsg
      if (!firstErr) firstErr = errMsg
    }
  }
  if (firstErr) {
    globalErr.value = firstErr
    toast(firstErr, 'err')
    return
  }

  saving.value = true
  let latestProject: Project = p
  let failedErr = ''
  try {
    for (let i = 0; i < state.groups.length; i += 1) {
      const group = state.groups[i]!
      const plan = planSupplierSave(group)
      if (!plan) continue
      try {
        if (plan.pricingSave) {
          latestProject = await saveSupplierPricing(
            latestProject.id,
            plan.supId,
            plan.supName,
            plan.pricingSave.items,
            plan.pricingSave.reason,
          )
        }
        for (const del of plan.rangeDels) {
          const itemIdx = findPartyItemIndex(partyOf(latestProject, plan.supId), del.ref)
          if (itemIdx < 0) continue
          latestProject = await deleteRange(
            latestProject.id,
            plan.supId,
            plan.supName,
            itemIdx,
            del.rgIdx,
            del.reason,
          )
        }
        for (const edit of plan.rangeEdits) {
          const itemIdx = findPartyItemIndex(partyOf(latestProject, plan.supId), edit.ref)
          if (itemIdx < 0) continue
          latestProject = await saveRange(
            latestProject.id,
            plan.supId,
            plan.supName,
            itemIdx,
            'edit',
            edit.idx,
            edit.range,
            edit.reason,
          )
        }
        for (const add of plan.rangeAdds) {
          const itemIdx = findPartyItemIndex(partyOf(latestProject, plan.supId), add.ref)
          if (itemIdx < 0) continue
          latestProject = await saveRange(
            latestProject.id,
            plan.supId,
            plan.supName,
            itemIdx,
            'add',
            -1,
            add.range,
            add.reason,
          )
        }
        // 本家全部写成功后立即按最新持久化结果重设该家基线，避免后续别家失败时重复提交
        const refreshedParty = partyOf(latestProject, plan.supId)
        if (refreshedParty) {
          state.groups[i] = buildSupplierGroupDraft(latestProject, refreshedParty, plan.supName, templateCodes)
        }
      } catch (e) {
        const msg = pricingWriteError(e)
        group.error = msg
        failedErr = `${group.supName}：${msg}`
        break
      }
    }
    if (failedErr) {
      globalErr.value = failedErr
      toast(failedErr, 'err')
      return
    }
    capture()
    toast('供应商计价明细已保存')
    emit('saved')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <SettleWideModal
    :open="open && !!project"
    :title="project ? `${project.name} · 供应商计价明细` : '供应商计价明细'"
    :dirty="isDirty"
    :busy="saving"
    :before-close="historyTarget.open ? closeHistory : null"
    @close="emit('close')"
  >
    <template #crumb>
      <div
        v-if="project"
        class="flex min-w-0 items-center gap-2 text-[13.5px]"
      >
        <span class="truncate font-bold text-ink">{{ project.name }}</span>
        <span class="text-ink-3">/</span>
        <span class="shrink-0 font-semibold text-ink-2">供应商计价明细</span>
        <span class="badge plain shrink-0">共 {{ state.groups.length }} 家供应商</span>
      </div>
    </template>

    <div
      v-if="project && !state.groups.length"
      data-test="sup-pricing-empty"
      class="flex flex-col items-center justify-center rounded-[10px] border border-line bg-bg px-6 py-14 text-center"
    >
      <div class="text-[13.5px] font-semibold text-ink">
        当前项目尚未挂载供应商
      </div>
      <div class="mt-1 text-[12.5px] text-ink-3">
        暂无已挂载供应商的计价明细与价格区间
      </div>
    </div>

    <div
      v-else-if="project"
      class="space-y-4"
    >
      <ProjSupplierPricingSection
        v-for="group in state.groups"
        :key="group.supId"
        :group="group"
        :needs-reason="supplierGroupNeedsReason(group, partyOf(project, group.supId))"
        :pricing-logs="logsOf(group.supName)"
        :saving="saving"
        :focused="focusSupId === group.supId"
        :hide-ar="hiddenFields.has('ar')"
        :hide-ap="hiddenFields.has('ap')"
        @open-history="openHistory"
        @update-reason="group.reason = $event"
      />
    </div>

    <template #footer>
      <div class="flex w-full items-center justify-between gap-3">
        <div class="min-w-0 truncate text-[12.5px]">
          <span
            v-if="globalErr"
            data-test="sup-pricing-global-error"
            class="font-semibold text-down"
          >{{ globalErr }}</span>
          <span
            v-else-if="dirtyCount > 0"
            class="text-ink-2"
          >已修改 {{ dirtyCount }} 家供应商</span>
          <span
            v-else
            class="text-ink-3"
          >已有价格区间的条目由生效区间决定当前价，修改区间不影响其他区间</span>
        </div>
        <div class="flex shrink-0 items-center gap-2">
          <button
            type="button"
            class="btn"
            :disabled="saving"
            @click="emit('close')"
          >
            <X class="h-3.5 w-3.5" /> 取消
          </button>
          <button
            type="button"
            data-test="sup-pricing-save"
            class="btn primary"
            :disabled="saving || !state.groups.length"
            @click="save"
          >
            <Save class="h-3.5 w-3.5" /> {{ saving ? '保存中…' : '保存' }}
          </button>
        </div>
      </div>
    </template>

    <template #extra>
      <ProjDetailPriceHistoryDrawer
        v-if="project"
        :open="historyTarget.open"
        :project-code="project.id"
        :detail-id="historyTarget.detailId"
        :detail-label="historyTarget.label"
        :z-index="SETTLE_CUSTOMER_DETAIL_Z"
        @close="historyTarget.open = false"
      />
    </template>
  </SettleWideModal>
</template>
