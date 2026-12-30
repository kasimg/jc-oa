<script setup lang="ts">
// 建档 / 编辑弹窗 (同表单双形态; 编辑态编号/使用部门(原公司)/类别锁定, 原站「编号贴在机器上改了就对不上」)。
// 2026-11-02 改名只改词面: org 显示词 公司 改 使用部门, dept 显示词 使用部门 改 使用区域; 键/校验/候选源全部不动。
// 2026-10-14 自 views/assets/index.vue 抽出 (A4 巨页拆分): 表单状态与提交自包含, open/editId 由父层控制。
// AS6 (oa-src 2792ce9): 是否租赁+到期时间一个日期框标签跟来源变 (库里 leaseTo/useTo 两键);
// 使用区域 (dept) <input list> + <datalist> 有候选能手打 (候选仍是报销部门名单 REIM_DEPTS, 用户裁「不改逻辑」照留)。
// 编号人工化 (2026-10-20): 新建编号必填手输 (≤32, 服务端判重), 编辑只读 —— 建档后锁定, 错了删了重录;
// AS3 自动发号预览随发号链退役删除。
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import DictQuickAdd from '@/components/DictQuickAdd.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  ASSET_ITEMS, ASSET_LEASES, type AssetForm, type AssetLease,
  assetDictRows, deptRows, assetDueKey, assetDueLabel, assetLease, createAsset, updateAsset,
} from '@/data/assets'
import { REIM_DEPTS } from '@/data/reimbursements'
import { PROJECTS } from '@/data/projects'
import { ensureOrgBoot } from '@/data/org'
import { dictChipText } from '@/biz/dict'
import { projOptionText } from '@/biz/proj'
import { todayText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const props = defineProps<{ editId: string }>()

const formErr = ref('')
const codeInp = ref<HTMLInputElement | null>(null)
const nameInp = ref<HTMLInputElement | null>(null)
const orgInp = ref<InstanceType<typeof OaSelect> | null>(null)
const catInp = ref<InstanceType<typeof OaSelect> | null>(null)
const dueInp = ref<HTMLInputElement | null>(null)
// org 缺省 = '' (W2 换 id 面: 写死 'ZGS' 常量退役), 打开抽屉取字典首选项 id (数据里没有写死的行 id)
const EMPTY_FORM: AssetForm = { code: '', org: '', name: '', cat: '', model: '', sn: '', buyOn: todayText(), price: Number.NaN, lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', place: '', dept: '', project: '', note: '' }
const form = reactive<AssetForm>({ ...EMPTY_FORM })
const { isDirty } = useFormDirty(form, open)

// org/cat 选项源: org = 组织树部门 (V306 字典 assetOrg 退役, 扁平化 id/name); cat = 字典轨 (CT5)
const orgOpts = computed(() => deptRows())
const catOpts = computed(() => assetDictRows('assetCat'))
/** 下拉选项 (2026-11-05 全仓统一刀换装 OaSelect): org value=部门 id 落库; cat value=行 id */
const orgSelectOpts = computed(() => orgOpts.value.map((o) => ({ v: o.id, t: o.name })))
const catSelectOpts = computed(() => catOpts.value.map((c) => ({ v: c.id, t: dictChipText({ label: c.name, code: c.code }) })))
const leaseOpts = ASSET_LEASES.map((k) => ({ v: k, t: k }))
const consumableOpts = [
  { v: '否', t: '否' },
  { v: '是', t: '是' },
]
const publicOpts = [
  { v: '否', t: '否' },
  { v: '是', t: '是' },
]
/** 使用项目选项 (通用单选下拉 OaSelect): 空值槽 = 公共设备不进项目毛利, 标签照原 select 词面 id · 名称 */
const projOpts = computed(() => [
  { v: '', t: '（公共设备，不进项目毛利）' },
  ...PROJECTS.map((p) => ({ v: p.id, t: projOptionText(p) })),
])
// 使用区域候选: 主数据给了就先挑, 手打一个没有的也收 (AS6 放开手打; keep 兜历史行已撤销值)
const deptPool = computed(() => (form.dept && !REIM_DEPTS.includes(form.dept) ? [form.dept, ...REIM_DEPTS] : [...REIM_DEPTS]))

// 界面上只有**一个**「到期时间」日期框: 标签与落库键跟「是否租赁」走 (AS6, 口径见 data/assets.ts)
const formLease = computed<AssetLease>(() => assetLease(form))
const dueKey = computed(() => assetDueKey(formLease.value))
const dueLabel = computed(() => assetDueLabel(formLease.value))
const due = computed({
  get: () => form[dueKey.value],
  set: (v: string) => { form[dueKey.value] = v },
})

/** 换「是否租赁」时把已填的日期挪到对应键上 —— 不然切一下标签, 刚填的日期就凭空消失了 */
function setLease(v: string): void {
  const from = assetDueKey(formLease.value)
  const to = assetDueKey(v === '租赁' ? '租赁' : '购买')
  if (from !== to) {
    form[to] = form[from]
    form[from] = ''
  }
  form.lease = v === '租赁'
}

/** 是否易耗品 (OaSelect 回传 string 词面): 照原 select @change 的布尔换算 */
function setConsumable(v: string): void {
  form.consumable = v === '是'
}

/** 是否公共 (V330 纯性质标记: 空调/会议室电视等公用设施, 与权限无关) */
function setPublic(v: string): void {
  form.isPublic = v === '是'
}

watch(open, (o) => {
  if (!o) return
  formErr.value = ''
  void ensureOrgBoot().catch(() => {}) // 使用部门候选吃组织树 (真轨页面已 boot, 此处兜底直开弹窗场景)
  const a = props.editId ? ASSET_ITEMS.find((x) => x.id === props.editId) : undefined
  if (a) {
    // 编辑态回填行值原样 (org/cat 现为部门/字典 id, 命中下拉; 未命中存量是中文名/空串, 下拉显示空白 ——
    // 与读兼容同语义, 不炸不洗); org/cat 编辑态可改 (V306 部门改引组织树 + 切片3 后端解锁编辑分支);
    // 编号恒只读显 editId
    Object.assign(form, { code: a.id, org: a.org, name: a.name, cat: a.cat, model: a.model, sn: a.sn, buyOn: a.buyOn, price: a.price, lease: assetLease(a) === '租赁', consumable: a.consumable, isPublic: a.isPublic, leaseTo: a.leaseTo, useTo: a.useTo, place: a.place, dept: a.dept, project: a.project, note: a.note })
  } else {
    Object.assign(form, EMPTY_FORM, { buyOn: todayText(), org: orgOpts.value[0]?.id ?? '' })
  }
})

/** 快捷新增回填 (CT4 先例, T3): keyed 落库面是行 id —— added 二参(手填标识)换算新行 id 后选中;
 *  新行无历史引用, 选中无害; 找不到或 id 还没发下来就不动原选择 */
function onCatAdded(_name: string, code?: string): void {
  const hit = catOpts.value.find((c) => c.code === code && c.id)
  if (hit) form.cat = hit.id
}

async function submitForm(): Promise<void> {
  const price = Number(form.price) || 0
  // 校验逐字照 SRC Assets.vue:155,164-165 —— 名称两形态共用, 使用部门(org)/类别/编号校验只在新建态
  // (编辑态锁定; 编号建档后不可改, 后端对编辑分支传 code 也忽略);
  // 编号人工化 (2026-10-20): 新建编号必填、≤32 (列宽同源), 重复由服务端判 (AST-0025 原句折 toast);
  // AS6: 到期时间新建必填、存量编辑不追补 (老资产当初没这一栏, 改个型号不该被卡住)
  // 走查反馈: 校验错误落字段旁红字并聚焦第一个错字段, 写失败走全局 toast
  const code = form.code.trim()
  const badCode = !props.editId && !code
  const badCodeLong = !props.editId && code.length > 32
  const badName = !form.name.trim()
  const badOrg = !props.editId && !orgOpts.value.some((o) => o.id === form.org)
  const badCat = !props.editId && !catOpts.value.some((c) => c.id === form.cat)
  const badDue = !props.editId && !form[dueKey.value].trim()
  // formErr 存错字段键, 文案在字段旁各写各的
  formErr.value = badCode ? 'code' : badCodeLong ? 'codeLong' : badName ? 'name' : badOrg ? 'org' : badCat ? 'cat' : badDue ? 'due' : ''
  if (formErr.value) {
    nextTick(() => (badCode || badCodeLong ? codeInp : badName ? nameInp : badOrg ? orgInp : badCat ? catInp : dueInp).value?.focus())
    return
  }
  // 服务端原句 (AST-0001~0006, 编号三闸 0023~0025) 由门面弹出; 成功回执 + 关窗
  // 编辑分支 org/cat: 命中候选 (部门/字典 id) 才回传 (允许改), 未命中存量 (中文名/空串) 回传空串保留库内旧值 (断链修后端同口径)
  const editOrg = orgOpts.value.some((o) => o.id === form.org) ? form.org : ''
  const editCat = catOpts.value.some((c) => c.id === form.cat) ? form.cat : ''
  if (await submitWithToast(() => (props.editId
    ? updateAsset(props.editId, { name: form.name, org: editOrg, cat: editCat, model: form.model, sn: form.sn, buyOn: form.buyOn, price, lease: form.lease, consumable: form.consumable, isPublic: form.isPublic, leaseTo: form.leaseTo, useTo: form.useTo, place: form.place, dept: form.dept, project: form.project, note: form.note })
    : createAsset({ ...form, code, price })), props.editId ? '资产已保存' : '资产已建档')) open.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    :title="editId ? `编辑 · ${editId}` : '资产建档'"
    :dirty="isDirty"
    @close="open = false"
  >
    <div class="grid grid-cols-2 gap-x-7 gap-y-4 pt-5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">资产编号<span
          v-if="!editId"
          class="text-down"
        >*</span></label>
        <input
          v-if="editId"
          :value="editId"
          disabled
          class="inp h-9 w-full text-[13px]"
        >
        <input
          v-else
          ref="codeInp"
          v-model="form.code"
          placeholder="自拟编号，如 ZGS-0001"
          class="inp h-9 w-full text-[13px]"
          data-test="asset-code-input"
        >
        <p
          v-if="formErr === 'code'"
          class="mt-1 text-[12px] text-down"
        >
          编号必填
        </p>
        <p
          v-if="formErr === 'codeLong'"
          class="mt-1 text-[12px] text-down"
        >
          编号不能超过 32 个字符
        </p>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">使用部门<span class="text-down">*</span></label>
        <OaSelect
          ref="orgInp"
          v-model="form.org"
          class="w-full"
          size="md"
          :options="orgSelectOpts"
          placeholder="请选择"
        />
        <p
          v-if="formErr === 'org'"
          class="mt-1 text-[12px] text-down"
        >
          请选择使用部门
        </p>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">名称<span class="text-down">*</span></label>
        <input
          ref="nameInp"
          v-model="form.name"
          placeholder="如「MacBook Pro 14 寸」"
          class="inp h-9 w-full text-[13px]"
        >
        <p
          v-if="formErr === 'name'"
          class="mt-1 text-[12px] text-down"
        >
          名称必填
        </p>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">资产类别<span class="text-down">*</span></label>
        <OaSelect
          ref="catInp"
          v-model="form.cat"
          class="w-full"
          size="md"
          :disabled="!!editId"
          :options="catSelectOpts"
          placeholder="请选择"
        />
        <DictQuickAdd
          v-if="!editId"
          code="assetCat"
          @added="onCatAdded"
        />
        <p
          v-if="formErr === 'cat'"
          class="mt-1 text-[12px] text-down"
        >
          请选择资产类别
        </p>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">型号</label>
        <input
          v-model="form.model"
          class="inp h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">序列号 SN</label>
        <input
          v-model="form.sn"
          class="inp h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">购入日期</label>
        <OaDateField
          v-model="form.buyOn"
          class="h-9 w-full text-[13px]"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">价格（元）</label>
        <input
          v-model.number="form.price"
          type="number"
          class="inp h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">是否租赁<span class="text-down">*</span></label>
        <OaSelect
          :model-value="assetLease(form)"
          class="w-full"
          size="md"
          :options="leaseOpts"
          @update:model-value="setLease"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ dueLabel }}<span
          v-if="!editId"
          class="text-down"
        >*</span></label>
        <OaDateField
          ref="dueInp"
          v-model="due"
          class="h-9 w-full text-[13px]"
        />
        <p
          v-if="formErr === 'due'"
          class="mt-1 text-[12px] text-down"
        >
          {{ dueLabel }}必填
        </p>
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">存放地</label>
        <input
          v-model="form.place"
          class="inp h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">使用区域</label>
        <input
          v-model="form.dept"
          list="asset-dept-pool"
          autocomplete="off"
          placeholder="（不限区域）"
          class="inp h-9 w-full text-[13px]"
        >
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">使用项目</label>
        <OaSelect
          v-model="form.project"
          class="w-full"
          size="md"
          :options="projOpts"
          placeholder="（公共设备，不进项目毛利）"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">是否易耗品</label>
        <OaSelect
          class="w-full"
          size="md"
          :options="consumableOpts"
          :model-value="form.consumable ? '是' : '否'"
          data-test="asset-consumable-select"
          @update:model-value="setConsumable"
        />
      </div>
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">是否公共</label>
        <OaSelect
          class="w-full"
          size="md"
          :options="publicOpts"
          :model-value="form.isPublic ? '是' : '否'"
          data-test="asset-public-select"
          @update:model-value="setPublic"
        />
      </div>
    </div>
    <datalist id="asset-dept-pool">
      <option
        v-for="d in deptPool"
        :key="d"
        :value="d"
      />
    </datalist>
    <div class="mt-4">
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
      <OaTextarea
        v-model="form.note"
      />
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
          @click="submitForm"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>
