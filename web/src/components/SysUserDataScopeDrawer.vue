<script setup lang="ts">
// 账号组织数据域配置抽屉 (orgscope 刀 2026-10-27, governance §12 方案 D, 抄 TeamRebindModal 钦定模板):
// 每账号一个档位 (1..6), 档位=2 追加组织树手动勾选 —— 勾选节点整棵子树可见, 勾父不强制勾下级。
// 组织树吃 data/org 的 ORG_DEPT_TREE reactive 单例, 打开时 ensureOrgBoot 静默换水 (失败行内文案);
// 打开即拉现档回填 (fetchUserDataScope), 写收口 submitWithToast, data 层只抛异常 (红线 A9)。
// 闸: 行操作钮在页面侧 auth.hasPoint(PT['sysadmin.datascope']); 抽屉内不再判 (无权到不了这里)。
import { computed, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import DeptTree from '@/components/DeptTree.vue'
import Drawer from '@/components/Drawer.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { ensureOrgBoot, ORG_DEPT_TREE } from '@/data/org'
import {
  DATA_SCOPE_OPTIONS, fetchUserDataScope, saveUserDataScope, type SysAccount, type UserDataScopeView,
} from '@/data/sysadmin'
import { submitWithToast } from '@/stores/toast'

const props = defineProps<{ account: SysAccount | null }>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })

const busy = ref(false)
const loading = ref(false)
const loadErr = ref('')
const treeErr = ref('')
const scope = ref<number>(1)
/** 数据范围档位单选 (OaChoiceField 值域 string; 表单仍存数字码, 提交值不变) */
const scopeOpts = DATA_SCOPE_OPTIONS.map((o) => ({ v: String(o.value), t: o.label }))
const scopeModel = computed<string>({
  get: () => String(scope.value),
  set: (v) => { scope.value = Number(v) },
})
/** 手动清单登记 (键 = 部门 id): 键存在 = 勾选; 只记勾选节点本身, 子树可见性由服务端按并集算 */
const checked = reactive<Record<string, true>>({})
const { isDirty, refill } = useFormDirty(() => ({ scope: scope.value, checked: { ...checked } }), open)
/** DeptTree 多选吃 string[], 与抽屉侧 id 键集双向桥接 */
const checkedIds = computed<string[]>({
  get: () => Object.keys(checked),
  set: (ids) => {
    for (const k of Object.keys(checked)) delete checked[k]
    for (const id of ids) checked[id] = true
  },
})

// ──── 打开重置 + 回填 ────

watch(open, (v) => {
  if (!v) return
  const acc = props.account
  scope.value = 1
  for (const k of Object.keys(checked)) delete checked[k]
  loadErr.value = ''
  treeErr.value = ''
  if (!acc) return
  loading.value = true
  // 树换水静默走 (数据层有单飞, 重复调用零开销); 失败只在勾选区报错, 不挡档位单选
  void ensureOrgBoot().catch((err: unknown) => {
    treeErr.value = err instanceof Error ? err.message : '组织树加载失败'
  })
  fetchUserDataScope(acc.id).then((view: UserDataScopeView) => {
    refill(() => {
      scope.value = view.scope
      for (const id of view.nodeIds) checked[String(id)] = true
    })
  }).catch((err: unknown) => {
    loadErr.value = err instanceof Error ? err.message : String(err)
  }).finally(() => {
    loading.value = false
  })
})

const checkedCount = computed(() => Object.keys(checked).length)

async function save(): Promise<void> {
  const acc = props.account
  if (busy.value || !acc || loading.value) return
  busy.value = true
  const nodeIds = Object.keys(checked).map(Number).filter((n) => Number.isFinite(n))
  if (await submitWithToast(
    () => saveUserDataScope({ userId: acc.id, scope: scope.value, nodeIds }),
    '已更新数据域',
  )) {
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
    :title="account ? `数据域 · ${account.name}` : '数据域'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <template #subtitle>
      <span v-if="account">{{ account.user }}</span>
    </template>

    <div class="mt-4 space-y-3.5">
      <p
        v-if="loadErr"
        class="rounded-md bg-down-soft px-3 py-2 text-[12px] font-semibold text-down"
        role="alert"
      >
        读取当前档位失败：{{ loadErr }}
      </p>
      <p
        v-else-if="loading"
        class="px-1 py-1 text-[12.5px] text-ink-3"
      >
        读取当前档位中…
      </p>

      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">数据范围<span class="text-down">*</span></label>
        <OaChoiceField
          v-model="scopeModel"
          type="radio"
          layout="col"
          :disabled="loading"
          :options="scopeOpts"
        />
      </div>

      <div v-if="scope === 2">
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">可见部门清单<span class="text-down">*</span></label>
        <p
          v-if="treeErr"
          class="rounded-md bg-down-soft px-3 py-2 text-[12px] font-semibold text-down"
          role="alert"
        >
          {{ treeErr }}
        </p>
        <p
          v-else-if="!ORG_DEPT_TREE.length"
          class="px-1 py-4 text-center text-[12.5px] text-ink-3"
        >
          组织树还没加载出来，关掉稍后再试
        </p>
        <div
          v-else
          class="max-h-[320px] overflow-y-auto"
        >
          <DeptTree
            v-model:checked="checkedIds"
            :nodes="ORG_DEPT_TREE"
            multiple
          />
        </div>
        <div class="mt-1 text-[11.5px] text-ink-3">
          已勾 {{ checkedCount }} 个节点
        </div>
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
          :disabled="busy || loading || (scope === 2 && checkedCount === 0)"
          @click="save"
        >
          <Check class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '确认' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
