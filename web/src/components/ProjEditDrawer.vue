<script setup lang="ts">
// 维护项目信息抽屉 — 基础信息 + 旧版平铺计价配置 (2026-12-16 回旧版): 顶部客户环节多选 → 每选一个生成一块
// 计价配置 (块序 = 勾选顺序, 块内初始自动带一条空行、至少留一条) → 块内多条计价行 (数据类型/单位/队列/AR/
// 预估量/人数/备注) + 按该客户环节的执行环节逐格拆执行价/手填完成量。自定义维度项目禁保存 (PRJ-0062)。
// 写路径统一走 data/projects 的 updateProject: mock 轨本地写回+留痕, 接后端轨 await /api/project/update
import { computed, nextTick, reactive, shallowRef, watch } from 'vue'
import { getActivePinia } from 'pinia'
import { Check, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import ConfirmBox from '@/components/ConfirmBox.vue'
import Drawer from '@/components/Drawer.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import PriceChangeReasonField from '@/components/PriceChangeReasonField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaSelect from '@/components/OaSelect.vue'
import ProjEditSaveConfirms from '@/components/ProjEditSaveConfirms.vue'
import ProjPricingWorkspace from '@/components/ProjPricingWorkspace.vue'
import ProjCustomerLockNote from '@/components/ProjCustomerLockNote.vue'
import SysPricingStageDrawer from '@/components/SysPricingStageDrawer.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { CUSTOMERS } from '@/data/customers'
import { ensureDirectory } from '@/data/directory'
import { ensurePersonBoot } from '@/data/personSource'
import { PRICING_CONFIG, loadPricingConfig } from '@/data/pricingConfig'
import { SYS_TAG_GROUPS, appendDictValue, findDictRow } from '@/data/system'
import { assistantOptions, bizOptions, pmOptions } from '@/biz/people'
import { custOptionText } from '@/biz/customers'
import { custShortText } from '@/utils/format'
import { dictLabels } from '@/biz/dict'
import { flatPricingMissing, isCustomDimProject } from '@/biz/pricing'
import { bizOwnersForCustomer, customerContactOptions, customerUnlinkConsequence, projectNeedsCustomerUnlinkConfirm } from '@/biz/proj'
import { projEditCommonPayload } from '@/biz/projEditPayload'
import {
  projAssistants,
  projBaseMissing,
  projBizOwners,
  projNameWarn,
  projNameIssue,
  projPms,
  updateProject,
  type Project,
} from '@/data/projects'
import {
  blockedUncheckReason, blocksToPricingRows, buildBlankRow,
  collectUnitResetTargets, configuredStagesOf, initEditBlocks, selectedStageIdsOf,
  type BlockDraft,
} from '@/biz/projPricingDraft'
import { useAuthStore } from '@/stores/auth'
import { submitWithToast, toast } from '@/stores/toast'
import { PT } from '@/permPoints'
const props = withDefaults(defineProps<{
  open: boolean
  project: Project | null
  focus?: 'basic' | 'pricing'
}>(), {
  focus: 'basic',
})
const emit = defineEmits<{ close: []; saved: [] }>()
// 项目标签候选只要名称 (SYS_TAG_GROUPS.values 是 {标识符,名称}[], 弹窗多选吃名称; 每次渲染现读, 回灌/保存后同引用覆写即生效)
const projTagNames = (): string[] => (SYS_TAG_GROUPS[0]?.values ?? []).map((x) => x.t)
// 客户环节字典快照 (D4② 打开抽屉即重拉): 换水后 computed 自然重算
const customerStageOpts = computed(() => PRICING_CONFIG.customerStages.map((c) => ({ v: c.id, t: c.name })))
const nameOf = (id: string): string => PRICING_CONFIG.customerStages.find((c) => c.id === id)?.name ?? id
const stagesOf = (id: string): string[] => PRICING_CONFIG.customerStages.find((c) => c.id === id)?.stages ?? []
// 数据类型/计价单位/执行环节选项现读字典轨 (报错文案/下拉值域单源)
const dataTypeOpts = computed(() => dictLabels(findDictRow('dataType')))
const unitOpts = computed(() => dictLabels(findDictRow('unit')))
const acceptStageOpts = computed(() => dictLabels(findDictRow('acceptStage')))
const typeLineOpts = computed(() => [{ v: '', t: '' }, ...dataTypeOpts.value.map((t) => ({ v: t, t }))])
const unitLineOpts = computed(() => [{ v: '', t: '' }, ...unitOpts.value.map((u) => ({ v: u, t: u }))])
const form = reactive({
  name: '', customer: '', customerContacts: [] as string[], pms: [] as string[],
  bizOwners: [] as string[], assistants: [] as string[], started: '', deadline: '',
  accuracy: '', tags: [] as string[], customerStages: [] as string[],
  blocks: [] as BlockDraft[], reason: '',
})
// 遮罩/× 判脏: 表单模型深快照
const { isDirty } = useFormDirty(form, () => props.open)
const err = shallowRef('')
const secBasicOpen = shallowRef(true)
const secPricingOpen = shallowRef(true)
const basicErrCount = computed(() => {
  if (!err.value) return 0
  return projBaseMissing({
    name: form.name, customer: form.customer, started: form.started,
    pms: form.pms, bizOwners: form.bizOwners,
  }).length + (nameIssue.value ? 1 : 0)
})
const pricingErrCount = computed(() => {
  if (!err.value) return 0
  if (!form.customerStages.length) return 1
  return flatPricingMissing(blocksToPricingRows(form.blocks, nameOf), nameOf).length
})
let unlinkConfirmed = false
// 校验失败聚焦首错用 (T1 toast 样板, 照 CustomerDrawer 的 ref+focus 形态)
const nameInp = shallowRef<HTMLInputElement | null>(null)
const pmPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const bizPick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const startInp = shallowRef<InstanceType<typeof OaDateField> | null>(null)
const stagePick = shallowRef<InstanceType<typeof MultiSelect> | null>(null)
const pricingWs = shallowRef<InstanceType<typeof ProjPricingWorkspace> | null>(null)
const newBlock = (id: string): BlockDraft => ({ stageId: id, rows: [buildBlankRow()] })
// 只在打开时灌表单: 外部静默换水 (实时事件刀) 不得覆盖用户编辑中的值
watch(() => props.open, (o) => {
  const p = props.project
  if (!o || !p) return
  void ensureDirectory().catch(() => {})
  void ensurePersonBoot().catch(() => {})
  void loadPricingConfig().catch(() => {})
  const cur = CUSTOMERS.find((c) => c.id === p.customer)
  const ids = selectedStageIdsOf(p)
  Object.assign(form, {
    name: p.name, customer: p.customer,
    customerContacts: cur
      ? (p.customerContacts ?? []).filter((c) => cur.contacts.some((x) => x.id === c.id)).map((c) => c.id)
      : (p.customerContacts ?? []).map((c) => c.id),
    pms: projPms(p), bizOwners: projBizOwners(p), assistants: projAssistants(p),
    started: p.started, deadline: p.deadline, accuracy: p.accuracy === '' ? '' : String(p.accuracy),
    tags: [...p.tags], customerStages: ids, blocks: initEditBlocks(p, ids), reason: '',
  })
  err.value = ''
  secBasicOpen.value = props.focus !== 'pricing'
  secPricingOpen.value = true
  unlinkConfirmed = false
  unitResetConfirmed = false
  resetCarryUnlink = false
  pendingCustomerUnlink.value = false
  pendingResetTargets.value = null
})
/** 含自定义维度组合行 (固定两因子之外) → 警示横幅 + 禁保存 (PRJ-0062 同口径) */
const customDim = computed(() => props.project !== null && isCustomDimProject(props.project))
const nameWarn = computed(() => projNameWarn(form.name, CUSTOMERS))
/** BR-PRO-9 阻断 (PRJ-0036 同闸, 2026-10-29): 命中且改名才拦——名字一字未改放行, 存量脏项目可编辑别字段 */
const nameIssue = computed(() => projNameIssue(form.name, props.project?.name ?? '', CUSTOMERS))
/** 项目负责人候选: directory 全员 (UI1 口径放开), keep 住存量脏值与已选的人 */
const pmOpts = computed(() => pmOptions(form.pms))
const curCust = computed(() => CUSTOMERS.find((c) => c.id === form.customer) ?? null)
/** 客户候选 = 当前角色可见的客户目录 (服务端按权限与数据范围裁行); 缺目录时兜住项目原客户显示 */
const customerOptions = computed(() => {
  const opts = CUSTOMERS.map((c) => ({ v: c.id, t: custOptionText(c) }))
  const p = props.project
  if (p && !opts.some((o) => o.v === p.customer)) opts.unshift({ v: p.customer, t: p.customerName || custShortText(p.customerShort, p.customer) })
  return opts
})
const customerDisabled = computed(() => props.project?.customerLocked === true || props.project?.deletePending === true)
const pendingCustomerUnlink = shallowRef(false)
const needCustomerUnlinkConfirm = computed(() => projectNeedsCustomerUnlinkConfirm(props.project, form.customer))
const customerUnlinkText = computed(() => customerUnlinkConsequence(props.project?.customerChangeUnlinks ?? []))
/** 换客户: 清空原对接人; 商务负责人只保留仍在新客户名单里的人, 不足一人由保存前必填提醒补选 */
function onCustomerChange(next: string): void {
  if (customerDisabled.value || next === form.customer) return
  form.customer = next
  form.customerContacts = []
  unlinkConfirmed = false
  resetCarryUnlink = false
  const cur = CUSTOMERS.find((c) => c.id === next)
  form.bizOwners = bizOwnersForCustomer(form.bizOwners, cur ? cur.bizOwners ?? [] : null)
}
/** 商务负责人候选 = 所选客户的商务负责人 (keep 只在客户没换时兜住原值) */
const bizKeep = computed(() => (props.project && form.customer === props.project.customer ? projBizOwners(props.project) : []))
const bizOpts = computed(() => bizOptions(curCust.value, bizKeep.value))
const asstOpts = computed(() => assistantOptions(form.assistants))
const contactOpts = computed(() => customerContactOptions(curCust.value?.contacts ?? null, props.project?.customerContacts))
/** 快捷新增标签回显预播 (组内 push 顶 tagVals 重拉前的空窗) */
function onTagAdded(t: string, code?: string): void {
  const g = SYS_TAG_GROUPS.find((x) => x.name === '项目标签')
  if (g && !g.values.some((x) => x.t === t)) g.values.push({ v: code ?? '', t })
  form.tags.push(t)
}
// 快捷新增 (权限闸照 DictQuickAdd): 无字典权限不注入 act = 面板不渲染新增入口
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
// ──── 客户环节多选分块: 块序 = 勾选顺序; 取消勾选先确认再删块; 共享执行环节的新选回退并提示 ────
/** 待确认的取消勾选 (确认前不改已选与块; null = 无待确认) */
const pendingUncheck = shallowRef<string[] | null>(null)
/** MultiSelect 代理: 选中/取消都经 requestStages (取消要挂确认, 重叠要回退) */
const stageSel = computed<string[]>({
  get: () => form.customerStages,
  set: (next) => requestStages(next),
})
function requestStages(next: string[]): void {
  const cand = [...next]
  const blocked = blockedUncheckReason(form.blocks, cand, nameOf)
  if (blocked) {
    err.value = blocked
    toast(err.value, 'err')
    return
  }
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
// ──── 计价配置就地新增客户环节 (入口仅 dict 权限可见; 点开复用系统管理环节计价抽屉) ────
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
const pendingResetTargets = shallowRef<{ suppliers: string[]; bases: string[] } | null>(null)
let unitResetConfirmed = false
let resetCarryUnlink = false
function cancelUnitReset(): void {
  pendingResetTargets.value = null
  resetCarryUnlink = false
}
async function confirmUnitReset(): Promise<void> {
  pendingResetTargets.value = null
  unitResetConfirmed = true
  if (resetCarryUnlink) {
    unlinkConfirmed = true
    resetCarryUnlink = false
  }
  await save()
}
async function confirmCustomerUnlink(): Promise<void> {
  pendingCustomerUnlink.value = false
  unlinkConfirmed = true
  await save()
}
const rowsOf = (blocks: BlockDraft[]) => blocksToPricingRows(blocks, nameOf)

const saving = shallowRef(false)
const saveDisabled = computed(() => saving.value || customDim.value)

/** 聚焦第一个缺失的必填字段 (序与 projBaseMissing 的判定序一致) */
function focusFirstEmpty(): void {
  if (!form.name.trim()) nameInp.value?.focus()
  else if (!form.pms.length) pmPick.value?.focus()
  else if (!form.bizOwners.length) bizPick.value?.focus()
  else if (!form.started) startInp.value?.focus()
}

async function save(): Promise<void> {
  const p = props.project
  if (!p || saveDisabled.value) return
  const confirmUnitPriceReset = unitResetConfirmed
  const confirmUnlink = unlinkConfirmed
  unlinkConfirmed = false
  unitResetConfirmed = false
  resetCarryUnlink = false
  err.value = ''
  // 必填聚合: 行内红字保留 + 聚焦首错 + 一句 toast (T1, 判定单源在数据层 projBaseMissing)
  const missing = projBaseMissing({
    name: form.name, customer: form.customer, started: form.started,
    pms: form.pms, bizOwners: form.bizOwners,
  })
  if (missing.length) {
    err.value = `请填写：${missing.join('、')}`
    toast(err.value, 'err')
    secBasicOpen.value = true
    nextTick(focusFirstEmpty)
    return
  }
  // 自定义维度项目禁保存 (PRJ-0062 同口径)
  if (customDim.value) {
    err.value = '该项目含自定义维度组合行，旧表单暂不支持保存'
    return
  }
  // 客户环节必选 (PRJ-0040 同文案)
  if (!form.customerStages.length) {
    err.value = '请先选择客户环节'
    secPricingOpen.value = true
    nextTick(() => stagePick.value?.focus())
    return
  }
  // 平铺行必填/同块重复/队列备注长度 (判定单源在 biz/pricing)
  const rows = rowsOf(form.blocks)
  const rowMissing = flatPricingMissing(rows, nameOf)
  if (rowMissing.length) {
    err.value = rowMissing.join('；')
    secPricingOpen.value = true
    nextTick(() => pricingWs.value?.focusFirstError())
    return
  }
  // BR-PRO-9 升级阻断 (PRJ-0036 同闸): 改名撞客户信息即拦, 行内红字 + 聚焦名称框
  if (nameIssue.value) {
    err.value = nameIssue.value
    secBasicOpen.value = true
    nextTick(() => nameInp.value?.focus())
    return
  }
  if (!confirmUnlink && needCustomerUnlinkConfirm.value) {
    pendingCustomerUnlink.value = true
    return
  }
  if (!confirmUnitPriceReset) {
    const affected = collectUnitResetTargets(form.blocks)
    if (affected.suppliers.length || affected.bases.length) {
      pendingResetTargets.value = affected
      resetCarryUnlink = confirmUnlink
      return
    }
  }
  saving.value = true
  try {
    await updateProject(p.id, {
      ...projEditCommonPayload(p, form, curCust.value, configuredStagesOf(form.blocks)),
      name: form.name,
      customer: form.customer,
      customerStages: [...form.customerStages],
      pricingRows: rows,
      ...(confirmUnitPriceReset ? { confirmUnitPriceReset: true } : {}),
    })
    toast('已保存')
    emit('saved')
  } catch (e) {
    err.value = e instanceof Error ? e.message : String(e)
    toast(err.value, 'err')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <!-- 宽屏计价双表弹窗 (xl 档: min(1600px, 96vw), 与新建项目同宽同布局) -->
  <Drawer
    :open="open && project !== null"
    size="xl"
    module="business"
    title="维护项目信息"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <template #subtitle>
      {{ project?.name }} · {{ project?.id }}
    </template>

    <template v-if="project">
      <Banner
        v-if="customDim"
        tone="warn"
        class="mb-3"
      >
        该项目含自定义维度组合行，旧表单暂不支持保存
      </Banner>
      <OaModalCard
        v-model:expanded="secBasicOpen"
        title="基础信息"
        desc="必填项已标 *"
        :error-count="basicErrCount"
      >
        <div class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
          <OaFormField label="项目编号">
            <input
              class="inp h-9 w-full bg-panel-2 text-[13px] text-ink-3"
              :value="project.id"
              readonly
            >
          </OaFormField>
          <OaFormField
            label="项目名称"
            required
            :error="nameWarn || ''"
          >
            <input
              ref="nameInp"
              v-model="form.name"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
          <OaFormField
            label="客户"
            required
          >
            <OaSelect
              :model-value="form.customer"
              class="w-full"
              size="md"
              :options="customerOptions"
              :disabled="customerDisabled"
              placeholder="请选择"
              @update:model-value="(v: string | string[]) => onCustomerChange(String(v))"
            />
            <ProjCustomerLockNote :project="project" />
          </OaFormField>
          <OaFormField
            label="要求的准确率（%）"
          >
            <input
              v-model="form.accuracy"
              class="inp h-9 w-full text-[13px]"
              placeholder="如 98.5"
            >
          </OaFormField>
          <OaFormField
            label="客户对接人"
            span="full"
          >
            <MultiSelect
              v-model="form.customerContacts"
              class="w-full"
              :options="contactOpts"
              :disabled="!form.customer"
              placeholder="打字搜索客户对接人，可多选"
              :empty-text="form.customer ? '该客户还没配对接人' : '尚未选择客户'"
            />
          </OaFormField>
          <OaFormField
            label="项目负责人"
            required
            span="full"
          >
            <MultiSelect
              ref="pmPick"
              v-model="form.pms"
              class="w-full"
              :options="pmOpts"
              placeholder="打字搜索负责人，至少选一位"
              empty-text="没有可选的启用账号 —— 候选是勾了「维护项目日报」的内部账号，且填了显示名"
            />
          </OaFormField>
          <OaFormField
            label="商务负责人"
            required
            span="full"
          >
            <MultiSelect
              ref="bizPick"
              v-model="form.bizOwners"
              class="w-full"
              :options="bizOpts"
              placeholder="打字搜索商务负责人，至少选一位"
              :empty-text="form.customer ? '该客户还没配商务负责人' : '尚未选择客户'"
            />
          </OaFormField>
          <OaFormField
            label="项目助理"
            span="full"
          >
            <MultiSelect
              v-model="form.assistants"
              class="w-full"
              :options="asstOpts"
              placeholder="打字搜索项目助理"
              empty-text="没有「项目助理」角色的启用账号（且需填了显示名）"
            />
          </OaFormField>
          <OaFormField
            label="开始时间"
            required
          >
            <OaDateField
              ref="startInp"
              v-model="form.started"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
          <OaFormField label="结束时间">
            <OaDateField
              v-model="form.deadline"
              class="h-9 w-full text-[13px]"
            />
          </OaFormField>
          <OaFormField
            label="项目标签"
            span="full"
          >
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
        title="计价配置（客户环节 → 计价行）"
        :error-count="pricingErrCount"
      >
        <div class="space-y-3">
          <div>
            <div class="mb-1 flex items-center justify-between">
              <label class="text-[12px] font-semibold text-ink">客户环节 <span class="text-down">*</span></label>
              <button
                v-if="canAddPricing"
                type="button"
                class="text-[12px] text-accent hover:underline"
                @click="openStageAdd"
              >
                ＋ 新增
              </button>
            </div>
            <MultiSelect
              ref="stagePick"
              v-model="stageSel"
              class="w-full"
              :options="customerStageOpts"
              placeholder="打字搜索客户环节，可多选"
              empty-text="还没有配置客户环节"
            />
          </div>

          <PriceChangeReasonField
            v-model="form.reason"
            placeholder="修改已有承接单价或执行参考价时必填，其他计价变更选填"
          />

          <ProjPricingWorkspace
            ref="pricingWs"
            :blocks="form.blocks"
            mode="edit"
            :name-of="nameOf"
            :stages-of="stagesOf"
            :type-opts="typeLineOpts"
            :unit-opts="unitLineOpts"
            :accept-stage-opts="acceptStageOpts"
            @add-row="addRow"
            @del-row="delRow"
          />
        </div>
      </OaModalCard>
    </template>

    <template #footer>
      <div class="flex items-center justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-[15px] w-[15px]" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saveDisabled"
          @click="save"
        >
          <Check class="h-[15px] w-[15px]" /> 保存
        </button>
      </div>
    </template>
    <template
      v-if="err"
      #footer-hint
    >
      <span class="font-medium text-down">{{ err }}</span>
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
  <ProjEditSaveConfirms
    :pending-customer-unlink="pendingCustomerUnlink"
    :customer-unlink-text="customerUnlinkText"
    :pending-reset-targets="pendingResetTargets"
    @close-unlink="pendingCustomerUnlink = false"
    @confirm-unlink="confirmCustomerUnlink"
    @cancel-unit-reset="cancelUnitReset"
    @confirm-unit-reset="confirmUnitReset"
  />
</template>
