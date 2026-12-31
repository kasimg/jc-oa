<script setup lang="ts">
// 新建/编辑基地经营任务抽屉 (V457 ticket 04):
// - 基地侧 (baseoperating.task) 仅可选已挂载本基地的执行计价明细；项目侧可选本项目全部执行明细与启用基地
// - 支持同项目×基地×执行计价明细建多条任务，标明「计算绩效」/「不计绩效」
// - 严守 useResetOnOpen + useFormDirty + Drawer dirty/busy 契约
import { computed, reactive, ref, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Banner from '@/components/Banner.vue'
import Drawer from '@/components/Drawer.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { useResetOnOpen } from '@/composables/useResetOnOpen'
import {
  fetchOperatingTaskOptions,
  saveOperatingTask,
  type OpEmployeeOption,
  type OpPricingDetailOption,
  type OperatingTaskRow,
} from '@/data/baseOperatingTasks'
import { submitWithToast } from '@/stores/toast'
import { reqSeq } from '@/utils/reqSeq'

const props = defineProps<{
  baseId?: string
  projectCode?: string
  editRow?: OperatingTaskRow | null
}>()

const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = shallowRef(false)
const loadErr = shallowRef('')

const form = reactive({
  baseId: '',
  pricingDetailId: '',
  title: '',
  estQty: '',
  calcPerf: true,
  leaderEmpId: '',
  remark: '',
})

const { isDirty } = useFormDirty(form, open)

const details = ref<OpPricingDetailOption[]>([])
const employees = ref<OpEmployeeOption[]>([])
const bases = ref<{ id: string; baseName: string; code: string }[]>([])
const optSeq = reqSeq()

useResetOnOpen(open, () => {
  const row = props.editRow
  Object.assign(form, {
    baseId: row?.baseId ?? props.baseId ?? '',
    pricingDetailId: row?.pricingDetailId ?? '',
    title: row?.title ?? '',
    estQty: row?.estQty ?? '',
    calcPerf: row ? row.calcPerf : true,
    leaderEmpId: row?.leaderEmpId ?? '',
    remark: row?.remark ?? '',
  })
  loadErr.value = ''
  void reloadOptions()
})

async function reloadOptions(): Promise<void> {
  const my = optSeq.next()
  try {
    const opts = await fetchOperatingTaskOptions({
      baseId: form.baseId || props.baseId || undefined,
      projectCode: props.projectCode || props.editRow?.projectCode || undefined,
    })
    if (!optSeq.isLatest(my)) return
    details.value = opts.pricingDetails
    employees.value = opts.employees
    bases.value = opts.bases
  } catch (e) {
    if (!optSeq.isLatest(my)) return
    loadErr.value = e instanceof Error && e.message ? e.message : '读取可选项失败'
  }
}

const baseOpts = computed(() =>
  bases.value.map((b) => ({ v: b.id, t: `${b.baseName}（${b.code}）` })),
)

const detailOpts = computed(() =>
  details.value.map((d) => ({
    v: d.detailId,
    t: props.projectCode
      ? `${d.comboText}${d.mountedToBase ? '（已挂载本基地）' : ''}`
      : `${d.projectName} · ${d.comboText}`,
  })),
)

const leaderOpts = computed(() => [
  { v: '', t: '暂不指定（可后补）' },
  ...employees.value.map((e) => ({
    v: e.empId,
    t: e.externalSupport
      ? `${e.empName}${e.deptName ? `（${e.deptName}）` : ''} [外部]`
      : `${e.empName}${e.deptName ? `（${e.deptName}）` : ''}`,
  })),
])

const calcPerfOpts = [
  { v: 'true', t: '计算绩效（计入个人项目绩效 + 内部结算参考）' },
  { v: 'false', t: '不计绩效（仅提供内部结算参考量）' },
]

const selectedDetail = computed(() =>
  details.value.find((d) => d.detailId === form.pricingDetailId) ?? null,
)

const selectedLeader = computed(() =>
  employees.value.find((e) => e.empId === form.leaderEmpId) ?? null,
)

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const projectCode = props.editRow?.projectCode
    || props.projectCode
    || selectedDetail.value?.projectCode
    || ''
  const targetBaseId = form.baseId || props.baseId || ''
  const msg = props.editRow ? '任务已保存' : '任务已创建'
  if (await submitWithToast(async () => {
    await saveOperatingTask({
      id: props.editRow?.id,
      projectCode,
      baseId: targetBaseId,
      pricingDetailId: form.pricingDetailId || undefined,
      title: form.title,
      estQty: form.estQty.trim() === '' ? undefined : Number(form.estQty),
      calcPerf: form.calcPerf,
      leaderEmpId: form.leaderEmpId || undefined,
      remark: form.remark,
    })
  }, msg)) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="md"
    :title="editRow ? '编辑基地经营任务' : '新建基地经营任务'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      按项目执行计价明细建任务（允许同项目×同基地×同明细建多条任务，可分别标明是否计算绩效）
    </template>

    <Banner
      v-if="loadErr"
      tone="down"
      :text="loadErr"
    />

    <OaModalCard title="任务归属与口径">
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          v-if="!editRow && projectCode"
          label="执行基地"
          required
          span="full"
        >
          <OaSelect
            v-model="form.baseId"
            class="w-full"
            size="md"
            placeholder="选择已启用基地经营核算的基地"
            :options="baseOpts"
            @update:model-value="reloadOptions"
          />
        </OaFormField>

        <OaFormField
          v-if="!editRow"
          label="执行计价明细"
          required
          span="full"
        >
          <OaSelect
            v-model="form.pricingDetailId"
            class="w-full"
            size="md"
            placeholder="选择项目执行计价明细"
            :options="detailOpts"
          />
          <p
            v-if="!projectCode && !details.length && !loadErr"
            class="mt-1 text-[12px] text-warn"
          >
            当前基地暂无已挂载的项目执行计价明细，需由商务在项目计价配置中挂载本基地
          </p>
        </OaFormField>

        <div
          v-else
          class="col-span-full rounded-[9px] border border-line bg-page/55 px-3 py-2 text-[12.5px] text-ink-2"
        >
          <div>项目：{{ editRow.projectName }}（{{ editRow.projectCode }}）</div>
          <div class="mt-0.5">
            执行计价明细：{{ editRow.comboText || '—' }}
          </div>
        </div>

        <OaFormField
          label="绩效口径"
          required
          span="full"
        >
          <OaSelect
            :model-value="form.calcPerf ? 'true' : 'false'"
            class="w-full"
            size="md"
            :options="calcPerfOpts"
            @update:model-value="form.calcPerf = ($event === 'true')"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard title="任务详情与负责人">
      <div class="grid grid-cols-1 gap-3 sm:grid-cols-2">
        <OaFormField
          label="任务名称"
          hint="可空，默认「项目名×基地名」"
        >
          <input
            v-model="form.title"
            class="inp h-9 w-full text-[13px]"
            placeholder="如：语音转写一组"
          >
        </OaFormField>

        <OaFormField
          label="预估量"
          hint="仅参考，不设上限"
        >
          <input
            v-model="form.estQty"
            type="number"
            min="0"
            step="0.01"
            class="inp h-9 w-full text-[13px]"
            placeholder="可不填"
          >
        </OaFormField>

        <OaFormField
          v-if="!editRow"
          label="任务负责人"
          hint="组长，负责成员、核对与量结"
          span="full"
        >
          <OaSelect
            v-model="form.leaderEmpId"
            class="w-full"
            size="md"
            :options="leaderOpts"
          />
          <p
            v-if="selectedLeader?.externalSupport"
            class="mt-1 text-[12px] text-warn"
          >
            {{ selectedLeader.supportWarning }}
          </p>
        </OaFormField>

        <OaFormField
          label="备注"
          span="full"
        >
          <OaTextarea
            v-model="form.remark"
            :rows="3"
            placeholder="任务说明或注意事项"
          />
        </OaFormField>
      </div>
    </OaModalCard>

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
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : (editRow ? '保存' : '创建任务') }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
