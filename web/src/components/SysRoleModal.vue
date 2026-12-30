<script setup lang="ts">
import Drawer from '@/components/Drawer.vue'
// 新建/编辑角色弹窗 (居中) — 对照 docs/shots/sync/sync-ref-sysadmin-new-role.png 与 diff-R09 §二.2
// 角色标识(=code)服务端自动发号 (R2: role_+类内最小未占用号), 前端灰显预览, 创建后不可改; 继承只支持一级 (有效权限 = 父角色 ∪ 自选)
// 写动作走 data/sysadmin 的 createRole/updateRole (两轨共用, 组件不裸 mutate 数组)
import { computed, reactive, ref, watch } from 'vue'
import { submitWithToast } from '@/stores/toast'
import { Check, X } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { SYS_BASES, SYS_ROLES, createRole, nextRoleCode, updateRole, type SysRole } from '@/data/sysadmin'

const props = defineProps<{ open: boolean; role: SysRole | null }>()
const emit = defineEmits<{ close: []; saved: [] }>()

const form = reactive({ code: '', name: '', base: 'business', parent: '', desc: '' })
const saving = ref(false)
const { isDirty } = useFormDirty(form, () => props.open)

// 编辑中的角色若已被别的角色继承, 继承父角色下拉禁用 + help 改口径 (单级继承, 不能再继承别人)
const isParentOfOthers = computed(
  () => !!props.role && SYS_ROLES.some((r) => r.parent === props.role?.code),
)

// 能当父的候选池照 SRC SysAdmin.vue:297: 自己没有父(单级继承)、启用中、且不是自己 (F121)
const parentPool = computed(() =>
  SYS_ROLES.filter((r) => !r.parent && r.enabled !== false && r.code !== props.role?.code),
)

// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 基线/父角色词面照原 option; 父角色头格 v:'' 即原
// 「不继承（普通新建）」可选项 (save 侧 form.parent || null 折空, 哨兵不动)
const baseSelectOpts = computed(() => SYS_BASES.map((b) => ({ v: b.code, t: b.name })))
const parentSelectOpts = computed(() => [
  { v: '', t: '不继承（普通新建）' },
  ...parentPool.value.map((r) => ({ v: r.code, t: `${r.name}（${r.points.length} 个功能点）` })),
])

watch(() => [props.open, props.role] as const, () => {
  if (!props.open) return
  const r = props.role
  Object.assign(form, {
    code: r?.code ?? nextRoleCode(),
    name: r?.name ?? '',
    base: r?.base ?? 'business',
    parent: r?.parent ?? '',
    desc: r?.desc ?? '',
  })
})

async function save(): Promise<void> {
  if (saving.value) return
  saving.value = true
  const input = {
    code: form.code,
    name: form.name,
    base: form.base,
    parent: form.parent || null,
    desc: form.desc,
  }
  // 校验与查重全在 data/sysadmin (两轨同一份规则, 后端为权威); 成败回显由 submitWithToast 门面收口
  const roleCode = props.role?.code ?? ''
  if (await submitWithToast(() => (roleCode ? updateRole(roleCode, input) : createRole(input)), roleCode ? '角色已保存' : '角色已新建')) emit('saved')
  saving.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="role ? `编辑角色 · ${role.name}` : '新建角色'"
    :dirty="isDirty"
    :busy="saving"
    @close="emit('close')"
  >
    <div class="grid grid-cols-2 gap-x-5 gap-y-4 pt-3">
      <div>
        <label class="lbl">角色名称 <span class="text-down">*</span></label>
        <input
          v-model="form.name"
          class="inp mt-1.5 h-9 w-full rounded-[9px] px-3 text-[13px]"
        >
      </div>
      <div>
        <label class="lbl">角色标识</label>
        <input
          v-model="form.code"
          class="inp mt-1.5 h-9 w-full rounded-[9px] px-3 text-[13px] disabled:bg-panel-2 disabled:text-ink-3"
          disabled
        >
      </div>
      <div class="col-span-2">
        <label class="lbl">数据范围基线 <span class="text-down">*</span></label>
        <OaSelect
          v-model="form.base"
          class="w-full"
          size="md"
          :options="baseSelectOpts"
        />
      </div>
      <!-- 预置角色本身不参与继承, 编辑预置角色时不显示这一栏 (SRC SysAdmin.vue:841, F121) -->
      <div
        v-if="!role?.preset"
        class="col-span-2"
      >
        <label class="lbl">继承父角色</label>
        <OaSelect
          v-model="form.parent"
          class="w-full"
          size="md"
          :disabled="isParentOfOthers"
          :options="parentSelectOpts"
        />
      </div>
      <div class="col-span-2">
        <label class="lbl">描述</label>
        <OaTextarea
          v-model="form.desc"
          class="mt-1.5"
          placeholder="这个角色是干什么的"
        />
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-[15px] w-[15px]" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving"
          @click="save"
        >
          <Check class="h-[15px] w-[15px]" /> 确定
        </button>
      </div>
    </template>
  </Drawer>
</template>

<style scoped>
.lbl {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--color-ink-2);
}
</style>
