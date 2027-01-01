<script setup lang="ts">
// 薪资设置面板：考勤组单选 + 六项计薪规则，按考勤组 upsert（原考勤组弹窗薪资设置分节搬入）。
// 取数只经 data 层候选台账（D4② 打开即拉）：考勤组 ATT_GROUP_OPTIONS / 模板 SAL_TEMPLATE_OPTIONS；
// 选组即回读（SAL-1020 折 null = 未配置，空表单）；切换组丢弃未保存内容直接重载；保存后 data 层自拉已配置组候选。
import { computed, onMounted, reactive, shallowRef } from 'vue'
import { Save } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import { ATT_GROUP_OPTIONS, loadAttendanceGroupOptions } from '@/data/attendance'
import {
  FORMAL_ADJUST_MODE_OPTIONS, PERIOD_DAY_MAX, PERIOD_DAY_MIN,
  SAL_TEMPLATE_OPTIONS, loadPayrollGroupConfig, loadPayrollTemplateOptions, savePayrollGroupConfig,
} from '@/data/payroll'
import { reqSeq } from '@/utils/reqSeq'
import { submitWithToast, toast } from '@/stores/toast'

const props = withDefaults(defineProps<{
  /** 薪酬区: 管理区(normal)不显示排班制考勤组; 保密区(confidential)可选 */
  zone?: 'normal' | 'confidential'
}>(), { zone: 'normal' })

interface SalarySettingsForm {
  templateId: string
  payDay: number | ''
  periodStartDay: number | ''
  periodEndDay: number | ''
  customDays: number | ''
  formalAdjustMode: number | null
}
const EMPTY: SalarySettingsForm = { templateId: '', payDay: '', periodStartDay: '', periodEndDay: '', customDays: '', formalAdjustMode: null }

const groupId = shallowRef('')
const form = reactive<SalarySettingsForm>({ ...EMPTY })
const formErr = shallowRef('')
const loading = shallowRef(false)
const saving = shallowRef(false)
const configSeq = reqSeq()

/** 考勤组下拉：全部未删考勤组（含未配薪资），停用组标「（停用）」；空值槽 = 未选择 */
const groupOptions = computed(() => [
  { v: '', t: '请选择考勤组' },
  ...ATT_GROUP_OPTIONS
    .filter((g) => props.zone === 'confidential' || g.attendanceType !== 2)
    .map((g) => ({ v: g.id, t: g.enabled ? g.name : `${g.name}（停用）` })),
])
const templateSelectOpts = computed(() => [
  { v: '', t: '请选择计薪模板' },
  ...SAL_TEMPLATE_OPTIONS.map((t) => ({ v: t.id, t: t.name })),
])
const formalAdjustModeOpts = FORMAL_ADJUST_MODE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
function onFormalAdjustMode(v: string): void { form.formalAdjustMode = v ? Number(v) : null }

function readFailText(e: unknown, fallback: string): string {
  return e instanceof Error && e.message ? e.message : fallback
}

async function loadGroupOptions(): Promise<void> {
  try { await loadAttendanceGroupOptions() } catch (e) { toast(readFailText(e, '读取考勤组候选失败'), 'err') }
}
async function loadTemplateOptions(): Promise<void> {
  try { await loadPayrollTemplateOptions() } catch (e) { toast(readFailText(e, '读取计薪模板失败'), 'err') }
}
onMounted(() => {
  void loadGroupOptions()
  void loadTemplateOptions()
})

/** 选组即回读；未配组（SAL-1020 折 null）留空表单；晚到响应按 seq 丢弃 */
async function onGroupChange(v: string): Promise<void> {
  groupId.value = v
  formErr.value = ''
  Object.assign(form, { ...EMPTY })
  const my = configSeq.next()
  if (!v) return
  loading.value = true
  try {
    const cfg = await loadPayrollGroupConfig(v)
    if (!configSeq.isLatest(my) || !cfg) return
    Object.assign(form, {
      templateId: cfg.templateId,
      payDay: cfg.payDay || '',
      periodStartDay: cfg.periodStartDay || '',
      periodEndDay: cfg.periodEndDay || '',
      customDays: cfg.customDays || '',
      formalAdjustMode: cfg.formalAdjustMode || null,
    })
  } catch (e) {
    toast(readFailText(e, '读取薪资设置失败'), 'err')
  } finally {
    if (configSeq.isLatest(my)) loading.value = false
  }
}

/** 模板与 1~31 发薪日必填（行内红字）；周期/天数/转正规则留空走后端默认 */
function validate(): string {
  if (!form.templateId) return 'templateId'
  if (form.payDay === '' || Number(form.payDay) < PERIOD_DAY_MIN || Number(form.payDay) > PERIOD_DAY_MAX) return 'payDay'
  return ''
}

async function save(): Promise<void> {
  if (saving.value) return
  if (!groupId.value) { formErr.value = 'groupId'; return }
  formErr.value = validate()
  if (formErr.value) return
  saving.value = true
  await submitWithToast(() => savePayrollGroupConfig({
    attendanceGroupId: groupId.value,
    payDay: Number(form.payDay),
    periodStartDay: form.periodStartDay === '' ? undefined : Number(form.periodStartDay),
    periodEndDay: form.periodEndDay === '' ? undefined : Number(form.periodEndDay),
    templateId: form.templateId,
    customDays: form.customDays === '' ? undefined : Number(form.customDays),
    formalAdjustMode: form.formalAdjustMode ?? undefined,
  }), '薪资设置已保存')
  saving.value = false
}
</script>

<template>
  <div class="card card-pad">
    <div class="space-y-3.5">
      <!-- 考勤组 (先选组再配规则; 候选 = 全量考勤组, 未配置的组也在此) -->
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
          考勤组<span class="text-down">*</span>
        </label>
        <OaSelect
          class="w-full"
          size="md"
          :options="groupOptions"
          :model-value="groupId"
          @update:model-value="onGroupChange"
        />
        <p
          v-if="formErr === 'groupId'"
          class="mt-1 text-[11.5px] text-down"
        >
          请选择考勤组
        </p>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
            适用模板<span class="text-down">*</span>
          </label>
          <OaSelect
            v-model="form.templateId"
            class="w-full"
            size="md"
            :options="templateSelectOpts"
          />
          <p
            v-if="formErr === 'templateId'"
            class="mt-1 text-[11.5px] text-down"
          >
            请选择适用模板
          </p>
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">
            发薪日<span class="text-down">*</span>
          </label>
          <input
            v-model.number="form.payDay"
            class="inp h-9 w-full text-[13px]"
            type="number"
            :min="PERIOD_DAY_MIN"
            :max="PERIOD_DAY_MAX"
          >
          <p
            v-if="formErr === 'payDay'"
            class="mt-1 text-[11.5px] text-down"
          >
            请填写 1~31 的发薪日
          </p>
        </div>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">周期起(月号)</label>
          <input
            v-model.number="form.periodStartDay"
            class="inp h-9 w-full text-[13px]"
            type="number"
            :min="PERIOD_DAY_MIN"
            :max="PERIOD_DAY_MAX"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">周期止(月号)</label>
          <input
            v-model.number="form.periodEndDay"
            class="inp h-9 w-full text-[13px]"
            type="number"
            :min="PERIOD_DAY_MIN"
            :max="PERIOD_DAY_MAX"
          >
        </div>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">自定义月计薪天数</label>
          <input
            v-model.number="form.customDays"
            type="number"
            min="1"
            max="31.75"
            step="0.25"
            class="inp h-9 w-full text-[13px]"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">转正调薪月规则</label>
          <OaSelect
            class="w-full"
            size="md"
            :options="formalAdjustModeOpts"
            :model-value="form.formalAdjustMode === null ? '' : String(form.formalAdjustMode)"
            @update:model-value="onFormalAdjustMode"
          />
        </div>
      </div>
    </div>

    <div class="mt-4 flex justify-end">
      <button
        class="btn primary"
        :disabled="!groupId || saving || loading"
        @click="save"
      >
        <Save class="h-3.5 w-3.5" /> {{ saving ? '保存中…' : '保存' }}
      </button>
    </div>
  </div>
</template>