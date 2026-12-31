<script setup lang="ts">
// 新建项目弹窗 — 基础信息 + 旧版平铺计价配置 (工单 03 迁至 ADR 0025 预设 1 · 清透白卡):
// 顶部 4 组可折叠细灰框分组卡 + 有序低饱和色盘; 计价明细保留 .sd-grid 表格形态。
// 写路径统一走 data/projects 的 createProject (submitWithToast)。
import { computed, nextTick, reactive, shallowRef, watch } from 'vue'
import { getActivePinia } from 'pinia'
import { Check, X } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaNumberField from '@/components/OaNumberField.vue'
import OaSelect from '@/components/OaSelect.vue'
import ProjPricingWorkspace from '@/components/ProjPricingWorkspace.vue'
import SysPricingStageDrawer from '@/components/SysPricingStageDrawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CUSTOMERS } from '@/data/customers'
import { ensureDirectory } from '@/data/directory'
import { ensurePersonBoot } from '@/data/personSource'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import { SYS_TAG_GROUPS, appendDictValue, findDictRow } from '@/data/system'
import { custOptionText } from '@/biz/customers'
import { assistantOptions, bizOptions, pmOptions } from '@/biz/people'
import { dictLabels } from '@/biz/dict'
import { flatPricingMissing } from '@/biz/pricing'
import {
  blocksToNewPricingRows, buildBlankRow, configuredStagesOf, parseDraftNum,
  type BlockDraft,
} from '@/biz/projPricingDraft'
import { sessionName } from '@/utils/format'
import { createProject, projBaseMissing, projNameWarn } from '@/data/projects'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast } from '@/stores/toast'
import { PT } from '@/permPoints'

const props = defineProps<{ open: boolean }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const projTagNames = (): string[] => (SYS_TAG_GROUPS[0]?.values ?? []).map((x) => x.t)

const customerStageOpts = computed(() => PRICING_CONFIG.customerStages.map((c) => ({ v: c.id, t: c.name })))
const nameOf = (id: string): string => PRICING_CONFIG.customerStages.find((c) => c.id === id)?.name ?? id
const stagesOf = (id: string): string[] => PRICING_CONFIG.customerStages.find((c) => c.id === id)?.stages ?? []
const dataTypeOpts = computed(() => dictLabels(findDictRow('dataType')))
const unitOpts = computed(() => dictLabels(findDictRow('unit')))
const acceptStageOpts = computed(() => dictLabels(findDictRow('acceptStage')))
const typeLineOpts = computed(() => [{ v: '', t: '' }, ...dataTypeOpts.value.map((t) => ({ v: t, t }))])
const unitLineOpts = computed(() => [{ v: '', t: '' }, ...unitOpts.value.map((u) => ({ v: u, t: u }))])

const form = reactive({
  name: '', customer: '', customerContacts: [] as string[], pms: [] as string[],
  bizOwners: [] as string[], assistants: [] as string[], started: '', deadline: '',
  accuracy: '', tags: [] as string[], customerStages: [] as string[], blocks: [] as BlockDraft[],
})
const { isDirty } = useFormDirty(form, () => props.open)
const err = shallowRef('')
const EMPTY_ERRORS = () => ({ name: '', customer: '', pms: '', bizOwners: '', started: '', customerStages: '' })
const fieldErrors = reactive(EMPTY_ERRORS())
const clearFieldErrors = (): void => { Object.assign(fieldErrors, EMPTY_ERRORS()) }

// 4 组可折叠卡片状态 (默认全展开; 收起态保值 v-show 并显示错项红标)
const secBaseOpen = shallowRef(true)
const secTeamOpen = shallowRef(true)
const secSchedOpen = shallowRef(true)
const secPricingOpen = shallowRef(true)

const nameWarn = computed(() => projNameWarn(form.name, CUSTOMERS))
const secBaseErrCount = computed(() => (nameWarn.value || fieldErrors.name ? 1 : 0) + (fieldErrors.customer ? 1 : 0))
const secTeamErrCount = computed(() => (fieldErrors.pms ? 1 : 0) + (fieldErrors.bizOwners ? 1 : 0))
const secSchedErrCount = computed(() => (fieldErrors.started ? 1 : 0))
const pricingRowErr = shallowRef('')
const secPricingErrCount = computed(() => (fieldErrors.customerStages ? 1 : 0) + (pricingRowErr.value ? 1 : 0))

const accuracyModel = computed<number | null>({
  get: () => parseDraftNum(form.accuracy),
  set: (v) => { form.accuracy = v === null ? '' : String(v) },
})

const nameInp = shallowRef<HTMLInputElement | null>(null)
const custSel = shallowRef<InstanceType<typeof OaSelect> | null>(null)
const customerOptions = computed(() => [
  { v: '', t: '请选择' },
  ...CUSTOMERS.map((c) => ({ v: c.id, t: custOptionText(c) })),
])
const pmPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const bizPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const startInp = shallowRef<InstanceType<typeof OaDateField> | null>(null)
const stagePick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const pricingWs = shallowRef<InstanceType<typeof ProjPricingWorkspace> | null>(null)

const today = (): string => {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}
const newBlock = (id: string): BlockDraft => ({ stageId: id, rows: [buildBlankRow()] })

watch(() => props.open, (o) => {
  if (o) {
    void ensureDirectory().catch(() => {})
    void ensurePersonBoot().catch(() => {})
    void loadPricingConfig().catch(() => {})
    const pool = pmOptions().map((x) => x.v)
    const me = sessionName()
    Object.assign(form, {
      name: '', customer: '', pms: pool.includes(me) ? [me] : [], customerContacts: [],
      bizOwners: [], assistants: [], started: today(), deadline: '',
      accuracy: '', tags: [], customerStages: [], blocks: [],
    })
    err.value = ''
    pricingRowErr.value = ''
    clearFieldErrors()
    secBaseOpen.value = secTeamOpen.value = secSchedOpen.value = secPricingOpen.value = true
  }
})

const pmOpts = computed(() => pmOptions(form.pms))
const curCust = computed(() => CUSTOMERS.find((c) => c.id === form.customer) ?? null)
const bizOpts = computed(() => bizOptions(curCust.value))
const contactOpts = computed(() => (curCust.value?.contacts ?? [])
  .map((c) => ({ v: c.id, t: c.name, name: c.name, detail: c.name })))
const asstOpts = computed(() => assistantOptions(form.assistants))

watch(() => form.customer, () => {
  const pool = bizOptions(curCust.value).map((o) => o.v)
  form.bizOwners = form.bizOwners.filter((n) => pool.includes(n))
  if (!form.bizOwners.length) form.bizOwners = pool.slice()
  form.customerContacts = []
})

function onTagAdded(t: string, code?: string): void {
  const g = SYS_TAG_GROUPS.find((x) => x.name === '项目标签')
  if (g && !g.values.some((x) => x.t === t)) g.values.push({ v: code ?? '', t })
  form.tags.push(t)
}

const auth = getActivePinia() ? useAuthStore() : null
const canAddDict = computed(() => auth?.hasAnyPoint([PT['dict.add'], PT['dict']]) === true)
const tagQuickAdd = computed(() => (canAddDict.value
  ? {
      act: async (q: string): Promise<void> => {
        await submitWithToast(async () => {
          const row = await appendDictValue('tag_project', q)
          onTagAdded(q, row.keys?.at(-1))
        }, `已添加「${q}」`)
      },
    }
  : undefined))

const pendingUncheck = shallowRef<string[] | null>(null)
const stageSel = computed<string[]>({
  get: () => form.customerStages,
  set: (next) => {
    fieldErrors.customerStages = ''
    pricingRowErr.value = ''
    requestStages(next)
  },
})
function requestStages(next: string[]): void {
  const cand = [...next]
  if (form.customerStages.some((id) => !cand.includes(id))) {
    pendingUncheck.value = cand
    return
  }
  applyStages(cand)
}
function applyStages(next: string[]): void {
  const kept = form.blocks.filter((b) => next.includes(b.stageId))
  form.customerStages = next
  form.blocks = next.map((id) => kept.find((b) => b.stageId === id) ?? newBlock(id))
}
function confirmUncheck(): void {
  const next = pendingUncheck.value
  pendingUncheck.value = null
  if (!next) return
  applyStages(next)
}

const canAddPricing = computed(() => auth?.hasPoint(PT['dict']) === true)
const stageDrawerOpen = shallowRef(false)
let stageIdsBefore: string[] = []
function openStageAdd(): void {
  stageIdsBefore = PRICING_CONFIG.customerStages.map((c) => c.id)
  stageDrawerOpen.value = true
}
function onStageSaved(): void {
  const before = new Set(stageIdsBefore)
  const created = PRICING_CONFIG.customerStages.find((c) => !before.has(c.id))
  if (created) requestStages([...form.customerStages, created.id])
}

function addRow(b: BlockDraft): void { b.rows.push(buildBlankRow()) }
function delRow(b: BlockDraft, i: number): void { if (b.rows.length > 1) b.rows.splice(i, 1) }
const rowsOf = (blocks: BlockDraft[]) => blocksToNewPricingRows(blocks, nameOf)

const saving = shallowRef(false)

function focusFirstEmpty(): void {
  if (!form.name.trim()) nameInp.value?.focus()
  else if (!form.customer) custSel.value?.focus()
  else if (!form.pms.length) pmPick.value?.focus()
  else if (!form.bizOwners.length) bizPick.value?.focus()
  else if (!form.started) startInp.value?.focus()
}

async function create(): Promise<void> {
  if (saving.value) return
  err.value = ''
  pricingRowErr.value = ''
  clearFieldErrors()
  // 必填聚合: 字段下方红字 + 收起卡头红标 + 底栏首错摘要 + 自动展开聚焦首错 (不弹重复 toast)
  const missing = projBaseMissing({
    name: form.name, customer: form.customer, started: form.started,
    pms: form.pms, bizOwners: form.bizOwners,
  })
  if (missing.length) {
    if (!form.name.trim()) fieldErrors.name = '必填'
    if (!form.customer) fieldErrors.customer = '必选'
    if (!form.pms.length) fieldErrors.pms = '必选'
    if (!form.bizOwners.length) fieldErrors.bizOwners = '必选'
    if (!form.started) fieldErrors.started = '必填'
    err.value = `请填写：${missing.join('、')}`
    if (!form.name.trim() || !form.customer) secBaseOpen.value = true
    else if (!form.pms.length || !form.bizOwners.length) secTeamOpen.value = true
    else if (!form.started) secSchedOpen.value = true
    nextTick(focusFirstEmpty)
    return
  }
  if (!form.customerStages.length) {
    fieldErrors.customerStages = '必选'
    err.value = '请先选择客户环节'
    secPricingOpen.value = true
    nextTick(() => stagePick.value?.focus())
    return
  }
  const rows = rowsOf(form.blocks)
  const rowMissing = flatPricingMissing(rows, nameOf)
  if (rowMissing.length) {
    err.value = rowMissing.join('；')
    pricingRowErr.value = err.value
    secPricingOpen.value = true
    nextTick(() => pricingWs.value?.focusFirstError())
    return
  }
  if (nameWarn.value) {
    err.value = nameWarn.value
    secBaseOpen.value = true
    nextTick(() => nameInp.value?.focus())
    return
  }
  saving.value = true
  const ok = await submitWithToast(
    () => createProject({
      name: form.name, customer: form.customer,
      customerName: curCust.value?.name ?? '', customerShort: curCust.value?.short ?? '',
      customerContacts: (curCust.value?.contacts ?? []).filter((c) => form.customerContacts.includes(c.id)),
      pms: [...form.pms], pm: form.pms[0] ?? '',
      bizOwners: [...form.bizOwners], assistants: [...form.assistants],
      started: form.started, deadline: form.deadline, accuracy: parseDraftNum(form.accuracy) ?? '',
      insiders: 0, members: [], tags: [...form.tags],
      stages: configuredStagesOf(form.blocks),
      customerStages: [...form.customerStages],
      pricingRows: rows,
    }),
    '项目已创建',
  )
  saving.value = false
  if (ok) emit('saved')
}
</script>

<template>
  <Drawer
    :open="open"
    size="xl"
    module="business"
    title="新建项目"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <OaModalCard
      v-model:expanded="secBaseOpen"
      title="立项与客户"
      desc="编号自动生成，名称不可撞客户信息"
      :error-count="secBaseErrCount"
    >
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField label="项目编号">
          <div class="flex h-[32px] items-center rounded-[6px] border border-line bg-page px-2.5 font-mono text-[12.5px] text-ink-3">
            创建时自动生成
          </div>
        </OaFormField>
        <OaFormField
          label="项目名称"
          required
          :error="nameWarn || fieldErrors.name"
        >
          <input
            ref="nameInp"
            v-model="form.name"
            class="inp w-full"
            placeholder="客户代号 + 业务 + 期次，如 K1-语音标注一期"
            @input="fieldErrors.name = ''"
          >
        </OaFormField>
        <OaFormField
          label="客户"
          required
          :error="fieldErrors.customer"
        >
          <OaSelect
            ref="custSel"
            v-model="form.customer"
            class="w-full"
            icon="search"
            :options="customerOptions"
            placeholder="请选择"
            @update:model-value="fieldErrors.customer = ''"
          />
        </OaFormField>
        <OaFormField label="客户对接人">
          <MultiSelect
            v-model="form.customerContacts"
            class="w-full"
            :options="contactOpts"
            :disabled="!form.customer"
            placeholder="打字搜索客户对接人，可多选"
            :empty-text="form.customer ? '该客户还没配对接人' : '尚未选择客户'"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secTeamOpen"
      title="内部团队"
      desc="选客户后自动带出该客户商务负责人"
      :error-count="secTeamErrCount"
    >
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="项目负责人"
          required
          :error="fieldErrors.pms"
        >
          <MultiSelect
            ref="pmPick"
            v-model="form.pms"
            class="w-full"
            :options="pmOpts"
            placeholder="打字搜索负责人，至少选一位"
            empty-text="没有可选的启用账号 —— 候选是勾了「维护项目日报」的内部账号，且填了显示名"
            @update:model-value="fieldErrors.pms = ''"
          />
        </OaFormField>
        <OaFormField
          label="商务负责人"
          required
          :error="fieldErrors.bizOwners"
        >
          <MultiSelect
            ref="bizPick"
            v-model="form.bizOwners"
            class="w-full"
            :options="bizOpts"
            placeholder="打字搜索商务负责人，至少选一位"
            empty-text="没有该客户的商务负责人"
            @update:model-value="fieldErrors.bizOwners = ''"
          />
        </OaFormField>
        <OaFormField
          label="项目助理"
          :span="2"
        >
          <MultiSelect
            v-model="form.assistants"
            class="w-full"
            :options="asstOpts"
            placeholder="打字搜索项目助理"
            empty-text="没有「项目助理」角色的启用账号（且需填了显示名）"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secSchedOpen"
      title="排期与质量"
      desc="起止日期、验收准确率与项目标签"
      :error-count="secSchedErrCount"
    >
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="开始时间"
          required
          :error="fieldErrors.started"
        >
          <OaDateField
            ref="startInp"
            v-model="form.started"
            class="w-full"
            @update:model-value="fieldErrors.started = ''"
          />
        </OaFormField>
        <OaFormField label="结束时间">
          <OaDateField
            v-model="form.deadline"
            class="w-full"
          />
        </OaFormField>
        <OaFormField label="要求准确率">
          <OaNumberField
            v-model="accuracyModel"
            suffix="%"
            :min="0"
            :max="100"
            :step="0.1"
            align="right"
            placeholder="如 98.5"
          />
        </OaFormField>
        <OaFormField label="项目标签">
          <MultiSelect
            v-model="form.tags"
            class="w-full"
            :options="projTagNames()"
            placeholder="打字搜索标签，可多选"
            :quick-add="tagQuickAdd"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secPricingOpen"
      data-testid="proj-pricing-section"
      title="客户环节与计价明细"
      desc="选择客户环节后按表格维护计价行与执行环节明细"
      :error-count="secPricingErrCount"
    >
      <template
        v-if="canAddPricing"
        #header-extra
      >
        <button
          type="button"
          class="text-[12px] font-medium text-accent hover:underline"
          @click.stop="openStageAdd"
        >
          ＋ 新增
        </button>
      </template>

      <div class="space-y-3">
        <OaFormField
          label="客户环节"
          required
          span="full"
          :error="fieldErrors.customerStages"
        >
          <MultiSelect
            ref="stagePick"
            v-model="stageSel"
            class="w-full"
            :options="customerStageOpts"
            placeholder="打字搜索客户环节，可多选"
            empty-text="还没有配置客户环节"
          />
        </OaFormField>

        <ProjPricingWorkspace
          ref="pricingWs"
          :blocks="form.blocks"
          mode="create"
          :name-of="nameOf"
          :stages-of="stagesOf"
          :type-opts="typeLineOpts"
          :unit-opts="unitLineOpts"
          :accept-stage-opts="acceptStageOpts"
          @add-row="addRow"
          @del-row="delRow"
        />
        <p
          v-if="pricingRowErr"
          class="oa-field-error text-[12px] font-medium text-down"
          role="alert"
        >
          {{ pricingRowErr }}
        </p>
      </div>
    </OaModalCard>

    <template #footer="{ attemptClose }">
      <div class="flex items-center justify-end gap-2">
        <button
          class="btn"
          @click="attemptClose()"
        >
          <X class="h-[15px] w-[15px]" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving"
          @click="create"
        >
          <Check class="h-[15px] w-[15px]" /> 创建项目
        </button>
      </div>
    </template>
    <template
      v-if="err"
      #footer-hint
    >
      <span
        class="text-down"
        role="alert"
      >{{ err }}</span>
    </template>
  </Drawer>

  <SysPricingStageDrawer
    v-model:open="stageDrawerOpen"
    :row="null"
    @saved="onStageSaved"
  />
  <ConfirmBox
    v-if="pendingUncheck !== null"
    title="取消勾选客户环节"
    consequence="取消勾选后该客户环节的计价块及块内已填的计价行会被删除，不可恢复。"
    ok-text="确认取消勾选"
    cancel-text="再想想"
    @close="pendingUncheck = null"
    @ok="confirmUncheck"
  />
</template>
