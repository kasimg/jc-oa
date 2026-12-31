<script setup lang="ts">
// 工资项目新增/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照 PayrollItemSaveRequest 实有键 (名称/类别/四布尔属性/排序/计算类型/项目配置); is_system 与 enabled
// 不吃 save —— 系统标记只由播种产生 (列表徽标回显、不可改)，启停走列表行上的开关动作，本弹窗不管。
// 计算类型 = 组件类型 (薪酬项目组件化刀): 选类型 → 方向锁定 (应发/扣项) + 按类型出配置位
// (事假/病假选日工资基数项, 日报及迟到早退扣款选全勤奖项; B 刀配置下沉: 工龄/病假/加班三类型出 v7 参数数值段,
// 空走引擎缺省; D 刀: 超量绩效出「绑定项目 + 单位单价表」, 固定值出可选「按项目带出」段 —— 单位清单
// 自动带自绑定项目的计价配置 (项目域 PROJECTS.pricing 自营行); 审批控件「假种绑定」的对应物);
// 系统项目类型锁定只读。
// 同名 (SAL-1002)、类别码 (SAL-1003)、排序 0~9999 (SAL-1006)、类型与配置 (SAL-1114~1117) 以后端原句为准,
// 前端只做必填薄预检。
import { computed, reactive, ref, watch } from 'vue'
import { Save, Trash2, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import {
  FIXED_VALUE_MODE_OPTIONS, FIXED_VALUE_MODES, ITEM_CATEGORIES, SAL_GROUP_OPTIONS, SAL_ITEMS,
  loadPayrollGroupOptions, savePayrollItem,
  type PayrollItemForm, type PayrollItemRow,
} from '@/data/payroll'
// 类别/计算类型选项迁 data/filters (码值派生自域常量单源; kind 取自建可选档, 系统播种类型不进下拉)
import { calcKindOf } from '@/data/payroll-calc-kinds'
import { payrollItemCategoryOpts as categoryOpts, payrollItemCreatableKindOpts as kindOpts } from '@/data/filters/payroll'
import { PROJECTS, ensureProjectsBoot } from '@/data/projects'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import { numOrNull } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 (列表行回传); null = 新增 */
  editRow?: PayrollItemRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

// 表单初值工厂 (每次调用新造一份; 本表单含嵌套数组 dayWageBaseItemIds/unitPrices/unitFixed/
// groupRates —— 复用一个常量实例会让「抹回初值」后的表单与常量共享
// 引用, 上一单加的单位行/组覆写会在二次打开时漏回来。写法照仓内惯例 ContractModal /
// AttendanceSchedulePlanModal 的 emptyForm(): 内联字面量逐次构造, 嵌套件天然深拷)
function emptyForm(): PayrollItemForm {
  return {
    id: '', name: '', category: 1,
    includeGross: true, taxable: true, includeNet: true, includeCost: false, sortOrder: 0,
    valueKind: 1, fixedValueMode: FIXED_VALUE_MODES.base, dayWageBaseItemIds: [], fullAttendanceItemId: '',
    sickPercent: '', seniorityPerYear: '', otHourlyWage: '',
    projectCode: '', unitPrices: [], unitFixed: [],
    rateBaseItemId: '', rate: '', groupRates: [], hourWageBaseItemId: '',
    statSourceItemIds: [], statOp: '',
  }
}
const form = reactive<PayrollItemForm>(emptyForm())
const { isDirty } = useFormDirty(form, open)

// 打开即重置 (2026-11-13 薪酬修毛病刀): 先抹回初值再按 editRow 回填 —— 父层「新建」恒传 null,
// 只跟 props.editRow 引用变化的 watch 在二次点新建时不触发, 上一单填的值会原样残留。
// 嵌套数组/对象逐件新拷 (深度同下方编辑态回填): 编辑态行是父层持有的对象, 直接引用会让表单
// 改动反写回列表行。
useResetOnOpen(open, () => {
  Object.assign(form, emptyForm())
  const row = props.editRow
  if (!row) return
  Object.assign(form, {
    id: row.id,
    name: row.name,
    category: row.category,
    includeGross: row.includeGross,
    taxable: row.taxable,
    includeNet: row.includeNet,
    includeCost: row.includeCost,
    sortOrder: row.sortOrder,
    valueKind: row.valueKind,
    fixedValueMode: row.fixedValueMode || FIXED_VALUE_MODES.base,
    dayWageBaseItemIds: [...row.dayWageBaseItemIds],
    fullAttendanceItemId: row.fullAttendanceItemId,
    sickPercent: row.sickPercent, seniorityPerYear: row.seniorityPerYear, otHourlyWage: row.otHourlyWage,
    projectCode: row.projectCode,
    unitPrices: row.unitPrices.map((u) => ({ ...u })),
    unitFixed: row.unitFixed.map((u) => ({ ...u })),
    rateBaseItemId: row.rateBaseItemId,
    rate: row.rate,
    groupRates: row.groupRates.map((g) => ({ ...g })),
    hourWageBaseItemId: row.hourWageBaseItemId,
    statSourceItemIds: [...row.statSourceItemIds],
    statOp: row.statOp,
  })
})

// 弹窗打开兜一次项目域换水 (模块 import 已自跑一次, 首屏未登录失败在这里重试)
watch(open, (isOpen) => {
  if (isOpen) {
    void ensureProjectsBoot()
    void loadPayrollGroupOptions()
  }
}, { immediate: true })

/** 系统项目的计算类型锁定 (类型 = 项目语义本身, 后端 SAL-1115 同口径) */
const kindLocked = computed(() => Boolean(props.editRow?.isSystem))
const kind = computed(() => calcKindOf(form.valueKind))
function onKind(v: string): void {
  form.valueKind = numOrNull(v)
  const locked = calcKindOf(form.valueKind).lockedCategory
  if (locked !== null) form.category = locked
  // 固定值归类只对固定值有意义 (V281/方案 D13): 切走静默归基准值, 避免残留 2 被保存
  if (form.valueKind !== 1) form.fixedValueMode = FIXED_VALUE_MODES.base
  // 统计(合计) = 纯展示列: 后端写侧四布尔强制 false (锚点 3.1 第 10 行), 前端同规落值让用户看得见
  if (form.valueKind === 13) {
    form.includeGross = false
    form.taxable = false
    form.includeNet = false
    form.includeCost = false
  }
}

/** 可绑定项目 = 启用中的固定值应发项目 (不含自己; 后端 SAL-1117 同口径) */
const bindable = computed(() => SAL_ITEMS.filter((i) => i.enabled && i.valueKind === 1
  && i.category === ITEM_CATEGORIES.gross && i.id !== form.id))
/** 日工资基数项勾选组选项 (OaChoiceField 契约 { v, t }) */
const bindableCheckOpts = computed(() => bindable.value.map((i) => ({ v: i.id, t: i.name })))
const fullAttendanceOpts = computed(() => [{ v: '', t: '请选择全勤奖项' },
  ...bindable.value.map((i) => ({ v: i.id, t: i.name }))])
/** 比例×基数可绑基数项 = 启用中的固定值应发项目 (后端 mergeRateConfig 同口径) */
const rateBaseOpts = computed(() => [{ v: '', t: '请选择基数项目' },
  ...bindable.value.map((i) => ({ v: i.id, t: i.name }))])
/** 计时工资时薪项目候选 (启用中的固定值应发项目; 后端 kind 12 闸同口径) */
const hourWageOpts = computed(() => [{ v: '', t: '请选择时薪项目' },
  ...bindable.value.map((i) => ({ v: i.id, t: i.name }))])
/** 覆写组候选项 (薪资组列表; 同组拒重由后端 SAL-1117 兜底) */
const groupOpts = computed(() => SAL_GROUP_OPTIONS.map((g) => ({ v: g.id, t: g.name })))
/** 可加覆写的组 = 未在本项覆写表里的组 */
const addableGroupOpts = computed(() => {
  const used = new Set(form.groupRates.map((g) => g.groupId))
  return [{ v: '', t: '加一组覆写…' }, ...groupOpts.value.filter((o) => !used.has(o.v))]
})
function onAddGroupRate(groupId: string): void {
  if (!groupId || form.groupRates.some((g) => g.groupId === groupId)) return
  form.groupRates = [...form.groupRates, { groupId, rate: '' }]
}
function removeGroupRate(groupId: string): void {
  form.groupRates = form.groupRates.filter((g) => g.groupId !== groupId)
}
/** 组 id → 组名 (行内展示) */
function groupNameOf(groupId: string): string {
  return SAL_GROUP_OPTIONS.find((g) => g.id === groupId)?.name ?? groupId
}

/** 统计(合计)源候选 = 启用中的非统计项 (不含自己; 后端 checkStatSource 同口径, 禁嵌套一层) */
const statSourceCandidates = computed(() => SAL_ITEMS.filter((i) => i.enabled
  && i.valueKind !== 13 && i.id !== form.id))
/** 统计源勾选组选项 (OaChoiceField 契约 { v, t }) */
const statSourceOpts = computed(() => statSourceCandidates.value.map((i) => ({ v: i.id, t: i.name })))

// ─── 项目绑定价段 (D 刀 V234): 绑定项目下拉吃项目域 PROJECTS (id = 项目编号), 单位清单 = 该项目
// 计价配置自营行的去重单位 (设计 §7.1「单位清单自动带自该项目计价配置」) ───
const projectOpts = computed(() => PROJECTS.map((p) => ({ v: p.id, t: p.name })))
const prjFixedOpts = computed(() => [{ v: '', t: '不按项目带出' }, ...projectOpts.value])
/** 固定值归类单选 (码位 → OaChoiceField 字符串值; 标签映射住 data 层, 红线 A3) */
const fixedModeOpts = FIXED_VALUE_MODE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
/** 按项目带出配置在位 (与后端 hasPrjFixed 同口径: 绑定项目 + 非空单位行) */
const prjFixedConfigured = computed(() => Boolean(form.projectCode && form.unitFixed.length))
function onFixedMode(v: string | string[]): void {
  if (typeof v !== 'string') return // radio 档恒回单值; 数组形态是 check 档, 本组不收
  if (prjFixedConfigured.value && v === String(FIXED_VALUE_MODES.monthly)) return // 后端 SAL-1123 同口径预挡
  form.fixedValueMode = Number(v)
}
/** 绑定项目计价配置的去重单位 (保 pricing 行序; 空单位行跳过) */
const projectUnits = computed(() => {
  const p = PROJECTS.find((x) => x.id === form.projectCode)
  const out: string[] = []
  for (const row of p?.pricing ?? []) {
    const unit = String(row.unit)
    if (unit && !out.includes(unit)) out.push(unit)
  }
  return out
})
/** 换绑定项目后按单位清单重建行 (已填值按单位保留; 清空绑定 = 清行) */
function resyncUnits(): void {
  const prevPrices = new Map(form.unitPrices.map((u) => [u.unit, u.price]))
  const prevFixed = new Map(form.unitFixed.map((u) => [u.unit, u.amount]))
  form.unitPrices = projectUnits.value.map((unit) => ({ unit, price: prevPrices.get(unit) ?? '' }))
  form.unitFixed = projectUnits.value.map((unit) => ({ unit, amount: prevFixed.get(unit) ?? '' }))
  // 配上「按项目带出」后只能归基准值 (后端 SAL-1123 同口径): 已选的每月手填静默归位
  if (form.projectCode && form.unitFixed.length) form.fixedValueMode = FIXED_VALUE_MODES.base
}
function onProject(v: string): void {
  form.projectCode = v
  resyncUnits()
}

// 项目类别换装 OaSelect: 数字 code 桥接 String 入 / Number 出 (同薪酬弹窗 OaSelect 口径); 选项在 data/filters
function onCategory(v: string): void { form.category = numOrNull(v) }

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '工资项目已保存' : '工资项目已新建'
  if (await submitWithToast(() => savePayrollItem({ ...form }), okMsg)) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    module="finance"
    :title="form.id ? '编辑工资项目' : '新建工资项目'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="space-y-3">
      <OaModalCard
        title="基础信息与计算类型"
        :palette-index="0"
      >
        <div class="space-y-3.5">
          <OaFormField
            label="项目名称"
            required
          >
            <input
              v-model="form.name"
              class="inp h-9 w-full text-[13px]"
              maxlength="50"
              placeholder="如 岗位津贴"
            >
          </OaFormField>
          <OaFormField
            label="计算类型"
            required
            :hint="kind.hint"
          >
            <div
              v-if="kindLocked"
              class="inp flex h-9 w-full items-center text-[13px] text-ink-2"
            >
              {{ kind.label }}（系统项目，类型不能改）
            </div>
            <OaSelect
              v-else
              class="w-full"
              size="md"
              :options="kindOpts"
              :model-value="String(form.valueKind ?? '')"
              @update:model-value="onKind"
            />
          </OaFormField>
        </div>
      </OaModalCard>

      <OaModalCard
        v-if="kind.config === 'dayWageBase' || kind.config === 'statSources' || kind.config === 'fullAttendance' || form.valueKind === 6 || form.valueKind === 4 || form.valueKind === 8 || kind.config === 'rateBase' || kind.config === 'hourWageBase' || kind.config === 'overQty' || form.valueKind === 1"
        title="计算规则与参数"
        :palette-index="1"
      >
        <div class="space-y-3.5">
          <OaFormField
            v-if="kind.config === 'dayWageBase'"
            label="日工资基数项"
            required
          >
            <OaChoiceField
              v-model="form.dayWageBaseItemIds"
              type="check"
              layout="grid-2"
              :options="bindableCheckOpts"
            />
          </OaFormField>
          <OaFormField
            v-if="kind.config === 'statSources'"
            label="源项目"
            required
            hint="求和这些项目在本月的值；本列只展示，不进应发/计税/实发/企业成本"
          >
            <OaChoiceField
              v-model="form.statSourceItemIds"
              type="check"
              layout="grid-2"
              :options="statSourceOpts"
            />
          </OaFormField>
          <OaFormField
            v-if="kind.config === 'fullAttendance'"
            label="全勤奖项"
            required
          >
            <OaSelect
              v-model="form.fullAttendanceItemId"
              class="w-full"
              size="md"
              :options="fullAttendanceOpts"
            />
          </OaFormField>
          <!-- v7 参数数值段 (B 刀配置下沉 R4: 参数随项目走, 空 = 引擎缺省 0.4 / 50 / 30) -->
          <OaFormField
            v-if="form.valueKind === 6"
            label="病假比例（0~1，空则按 0.4）"
          >
            <input
              v-model="form.sickPercent"
              type="number"
              min="0"
              max="1"
              step="0.05"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
          <OaFormField
            v-if="form.valueKind === 4"
            label="工龄系数（元/年，空则按 50）"
          >
            <input
              v-model="form.seniorityPerYear"
              type="number"
              min="0"
              step="1"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
          <OaFormField
            v-if="form.valueKind === 8"
            label="加班时薪（元/小时，空则按 30）"
          >
            <input
              v-model="form.otHourlyWage"
              type="number"
              min="0"
              step="0.01"
              class="inp h-9 w-full text-[13px]"
            >
          </OaFormField>
          <!-- 比例×基数段 (1a 刀 V248): 基数项目 + 比例 + 按组覆写 (组 = 总部/各基地, 覆写优先于默认) -->
          <template v-if="kind.config === 'rateBase'">
            <OaFormField
              label="基数项目"
              required
              hint="基数取该项目在薪资档案里的值（定薪/调薪逐人填），空或 0 视为未参保"
            >
              <OaSelect
                v-model="form.rateBaseItemId"
                class="w-full"
                size="md"
                :options="rateBaseOpts"
              />
            </OaFormField>
            <OaFormField
              label="比例"
              required
            >
              <input
                v-model="form.rate"
                type="number"
                min="0"
                max="1"
                step="0.0001"
                class="inp h-9 w-full text-[13px]"
                placeholder="如养老个人 8% 填 0.08"
              >
            </OaFormField>
            <OaFormField
              label="按薪资组覆写（可选）"
              hint="未覆写的薪资组按上方比例计"
            >
              <div
                v-for="g in form.groupRates"
                :key="g.groupId"
                class="mb-1.5 flex items-center gap-2"
              >
                <span class="w-28 shrink-0 truncate text-[12.5px] text-ink">{{ groupNameOf(g.groupId) }}</span>
                <input
                  v-model="g.rate"
                  type="number"
                  min="0"
                  max="1"
                  step="0.0001"
                  class="inp h-8 flex-1 text-[12.5px]"
                  :placeholder="`空则用默认 ${form.rate === '' ? '—' : form.rate}`"
                >
                <button
                  class="btn ghost h-8 px-2 text-[12px]"
                  @click="removeGroupRate(g.groupId)"
                >
                  <Trash2 class="h-3.5 w-3.5" /> 删
                </button>
              </div>
              <OaSelect
                class="w-full"
                size="md"
                :options="addableGroupOpts"
                model-value=""
                @update:model-value="onAddGroupRate"
              />
            </OaFormField>
          </template>
          <!-- 计时工资段 (1c 刀 V250): 绑时薪项目, 逐人时薪住薪资档案 -->
          <OaFormField
            v-if="kind.config === 'hourWageBase'"
            label="时薪项目"
            required
            hint="金额 = 该项目在档案里的逐人时薪 × 月计薪工时（组自定义天数 × 8 小时）"
          >
            <OaSelect
              v-model="form.hourWageBaseItemId"
              class="w-full"
              size="md"
              :options="hourWageOpts"
            />
          </OaFormField>
          <!-- 项目绑定价段 (D 刀 V234): kind 9 必配「绑定项目 + 单位单价表」; kind 1 可选「按项目带出」。 -->
          <OaFormField
            v-if="kind.config === 'overQty'"
            label="绑定项目"
            required
          >
            <OaSelect
              class="w-full"
              size="md"
              :options="[{ v: '', t: '请选择约定项目' }, ...projectOpts]"
              :model-value="form.projectCode"
              @update:model-value="onProject"
            />
            <template v-if="form.projectCode">
              <label class="mt-3 mb-1.5 block text-[12.5px] font-semibold text-ink">单位单价<span class="text-down">*</span></label>
              <div class="space-y-2">
                <div
                  v-for="u in form.unitPrices"
                  :key="u.unit"
                  class="flex items-center gap-2"
                >
                  <span class="w-16 shrink-0 text-[13px] text-ink">{{ u.unit }}</span>
                  <input
                    v-model="u.price"
                    type="number"
                    min="0"
                    step="0.01"
                    class="inp h-9 iw-s text-[13px]"
                    placeholder="元/单位"
                  >
                  <span class="text-[11.5px] text-ink-3">元 / {{ u.unit }}</span>
                </div>
                <p
                  v-if="!form.unitPrices.length"
                  class="text-[11.5px] text-ink-3"
                >
                  该项目计价配置还没有单位；单位清单取自项目计价配置，维护好计价配置后这里出单位行
                </p>
              </div>
            </template>
          </OaFormField>
          <OaFormField
            v-if="form.valueKind === 1"
            label="按项目带出（可选）"
          >
            <OaSelect
              class="w-full"
              size="md"
              :options="prjFixedOpts"
              :model-value="form.projectCode"
              @update:model-value="onProject"
            />
            <template v-if="form.projectCode">
              <div class="mt-2 space-y-2">
                <div
                  v-for="u in form.unitFixed"
                  :key="u.unit"
                  class="flex items-center gap-2"
                >
                  <span class="w-16 shrink-0 text-[13px] text-ink">{{ u.unit }}</span>
                  <input
                    v-model="u.amount"
                    type="number"
                    min="0"
                    step="0.01"
                    class="inp h-9 iw-s text-[13px]"
                    placeholder="元/月"
                  >
                  <span class="text-[11.5px] text-ink-3">元 / 月</span>
                </div>
                <p class="text-[11.5px] text-ink-3">
                  生成月度单时按组员当月主做单位的固定值带出；员工办过定薪以定薪优先，不在册记 0。
                </p>
              </div>
            </template>
          </OaFormField>
          <!-- 固定值归类 (V281/方案 D13) -->
          <OaFormField
            v-if="form.valueKind === 1"
            label="固定值归类"
            :hint="prjFixedConfigured ? '配了按项目带出，只能归基准值' : ''"
          >
            <OaChoiceField
              type="radio"
              layout="row"
              name="payroll-item-fixed-mode"
              :options="fixedModeOpts"
              :disabled="prjFixedConfigured"
              :model-value="String(form.fixedValueMode)"
              @update:model-value="onFixedMode"
            />
          </OaFormField>
        </div>
      </OaModalCard>

      <OaModalCard
        title="归类与计算属性"
        :palette-index="2"
      >
        <div class="space-y-3.5">
          <div class="grid grid-cols-2 gap-3">
            <OaFormField
              label="项目类别"
              required
            >
              <div
                v-if="kind.lockedCategory !== null"
                class="inp flex h-9 w-full items-center text-[13px] text-ink-2"
              >
                {{ kind.lockedCategory === ITEM_CATEGORIES.gross ? '应发' : '扣项' }}（由计算类型定）
              </div>
              <OaSelect
                v-else
                class="w-full"
                size="md"
                :options="categoryOpts"
                :model-value="String(form.category ?? '')"
                @update:model-value="onCategory"
              />
            </OaFormField>
            <OaFormField label="排序（0~9999）">
              <input
                v-model.number="form.sortOrder"
                class="inp h-9 w-full text-[13px]"
                type="number"
                min="0"
                max="9999"
              >
            </OaFormField>
          </div>
          <OaFormField
            label="计算属性"
            :hint="form.valueKind === 13 ? '统计列不进任何合计口径' : ''"
          >
            <div class="grid grid-cols-2 gap-2">
              <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
                <input
                  v-model="form.includeGross"
                  type="checkbox"
                  class="h-4 w-4 accent-accent"
                  :disabled="form.valueKind === 13"
                >
                参与应发合计
              </label>
              <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
                <input
                  v-model="form.taxable"
                  type="checkbox"
                  class="h-4 w-4 accent-accent"
                  :disabled="form.valueKind === 13"
                >
                计入计税
              </label>
              <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
                <input
                  v-model="form.includeNet"
                  type="checkbox"
                  class="h-4 w-4 accent-accent"
                  :disabled="form.valueKind === 13"
                >
                参与实发合计
              </label>
              <label class="flex cursor-pointer items-center gap-2 text-[13px] text-ink">
                <input
                  v-model="form.includeCost"
                  type="checkbox"
                  class="h-4 w-4 accent-accent"
                  :disabled="form.valueKind === 13"
                >
                参与企业成本
              </label>
            </div>
          </OaFormField>
        </div>
      </OaModalCard>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
