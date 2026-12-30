<script setup lang="ts">
// 待入职建档/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照 IntentSaveRequest 实有键; 待入职只做登记, 状态恒 -1, 确认入职走列表里的批量/单人入口。
// 备注随行回填 (行视图带 remark), 编辑原样提交, 不洗掉已登记内容。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { deptParentOptions, ensureOrgBoot, loadOrgPositionOptions, ORG_POSITION_OPTIONS } from '@/data/org'
// 性别/用工性质/试用期选项复用花名册单源 (同域一份, 直引 personnel; 域边界从严刀 2026-11-07 起 personnelIntent 不再转手)
import { PROBATION_OPTIONS, SEX_OPTIONS, WORK_TYPE_OPTIONS } from '@/data/personnel'
import { saveIntent, type IntentForm, type IntentRow } from '@/data/personnelIntent'
import { submitWithToast } from '@/stores/toast'
import { todayText } from '@/utils/format'

const props = defineProps<{
  /** 打开时的编辑对象行; null = 新建 */
  editRow?: IntentRow | null
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

function emptyForm(): IntentForm {
  return {
    id: '',
    empName: '',
    sex: 1,
    mobile: '',
    hireDate: todayText(),
    workType: 0,
    probationMonths: 3,
    departmentId: '',
    positionId: '',
    remark: '',
  }
}

const form = reactive<IntentForm>(emptyForm())
const { isDirty } = useFormDirty(form, open)

// 部门候选复用 org 树扁平表; 岗位候选吃 org 候选单源 (数据源单源刀; 打开即拉静默兜底, D4②)
void ensureOrgBoot()
void loadOrgPositionOptions().catch(() => undefined)
// 部门/岗位下拉选项 (OaSelect): 空值槽 = 暂不指定; 值=id/标签=名称
const deptOptions = computed(() => [
  { v: '', t: '暂不指定' },
  ...deptParentOptions().map((o) => ({ v: o.id, t: o.label })),
])

const positionOptions = computed(() => {
  const scoped = ORG_POSITION_OPTIONS.filter((p) => p.departmentId === form.departmentId)
  const keep = ORG_POSITION_OPTIONS.find((p) => p.id === form.positionId)
  const body = keep && keep.departmentId !== form.departmentId ? ORG_POSITION_OPTIONS : scoped
  return [{ v: '', t: '暂不指定' }, ...body.map((p) => ({ v: p.id, t: p.name }))]
})

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 数字枚举桥接 = String 入 / Number 出; 模型可空 (number|null),
// null 走 numToV 显示空词面照原 select 空白 (原 select 本无空值 option, 不加空值槽)
const numToV = (n: number | null): string => (n === null ? '' : String(n))
const sexOpts = SEX_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
const workTypeOpts = WORK_TYPE_OPTIONS.map((o) => ({ v: String(o.code), t: o.label }))
const probationOpts = PROBATION_OPTIONS.map((n) => ({ v: String(n), t: n === 0 ? '0（无试用期，确认入职直接转正式）' : `${n} 个月` }))
function onSex(v: string): void { form.sex = Number(v) }
function onWorkType(v: string): void { form.workType = Number(v) }
function onProbationMonths(v: string): void { form.probationMonths = Number(v) }

watch(() => props.editRow, (row) => {
  if (row) {
    Object.assign(form, {
      id: row.id,
      empName: row.empName,
      sex: row.sex,
      mobile: row.mobile,
      hireDate: row.hireDate,
      workType: row.workType,
      probationMonths: row.probationMonths,
      departmentId: row.departmentId,
      positionId: row.positionId,
      remark: row.remark,
    })
  } else {
    Object.assign(form, emptyForm())
  }
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '待入职信息已保存' : '待入职记录已建档'
  if (await submitWithToast(() => saveIntent({ ...form }), okMsg)) {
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
    :title="form.id ? '编辑待入职' : '新增待入职'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">姓名<span class="text-down">*</span></label>
          <input
            v-model="form.empName"
            class="inp h-9 w-full text-[13px]"
            maxlength="50"
            placeholder="如 张三"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">性别<span class="text-down">*</span></label>
          <OaSelect
            :model-value="numToV(form.sex)"
            class="w-full"
            size="md"
            :options="sexOpts"
            placeholder=""
            @update:model-value="onSex"
          />
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">手机号</label>
        <input
          v-model="form.mobile"
          class="inp h-9 w-full text-[13px]"
          maxlength="20"
          placeholder="用于入职前联系"
        >
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">预计入职日<span class="text-down">*</span></label>
          <OaDateField
            v-model="form.hireDate"
            class="h-9 w-full text-[13px]"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">用工性质<span class="text-down">*</span></label>
          <OaSelect
            :model-value="numToV(form.workType)"
            class="w-full"
            size="md"
            :options="workTypeOpts"
            placeholder=""
            @update:model-value="onWorkType"
          />
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">试用期月数</label>
        <OaSelect
          :model-value="numToV(form.probationMonths)"
          class="w-full"
          size="md"
          :options="probationOpts"
          placeholder=""
          @update:model-value="onProbationMonths"
        />
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">部门</label>
          <OaSelect
            v-model="form.departmentId"
            class="w-full"
            size="md"
            :options="deptOptions"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">岗位</label>
          <OaSelect
            v-model="form.positionId"
            class="w-full"
            size="md"
            :options="positionOptions"
          />
        </div>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
        <OaTextarea
          v-model="form.remark"
          maxlength="500"
          placeholder="如 背调安排 / 到岗提醒"
        />
      </div>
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
