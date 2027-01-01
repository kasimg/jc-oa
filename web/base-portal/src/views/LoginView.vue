<script setup lang="ts">
// 基地门户登录页：直接复用主 OA 内部员工 Cookie Session 登录接口
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { safeRedirect } from '@/utils/redirect'
import { loadBasePortalContext } from '../context'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const username = ref('')
const password = ref('')
const loading = ref(false)
const error = ref('')

async function onSubmit(): Promise<void> {
  if (!username.value.trim() || !password.value) {
    error.value = '请输入账号和密码'
    return
  }
  loading.value = true
  error.value = ''
  try {
    const outcome = await auth.loginApi(username.value.trim(), password.value)
    if (outcome.mustChangePassword) {
      error.value = '当前账号需先在主站 OA 完成首次改密'
      return
    }
    await loadBasePortalContext()
    const target = safeRedirect(typeof route.query.redirect === 'string' ? route.query.redirect : undefined)
    void router.push(target && target !== '/login' ? target : '/roster')
  } catch (err) {
    error.value = err instanceof Error ? err.message : '登录失败，请重试'
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="flex min-h-screen items-center justify-center bg-page p-4">
    <form
      class="w-full max-w-[380px] rounded-md border border-line bg-bg p-7 shadow-card"
      @submit.prevent="onSubmit"
    >
      <div class="mb-6 flex items-center gap-3">
        <div class="flex h-9 w-9 items-center justify-center rounded-sm bg-accent text-[18px] font-bold text-on-accent">
          基
        </div>
        <div>
          <h1 class="text-[18px] font-bold text-ink">
            嘉创 OA · 基地门户
          </h1>
          <p class="text-[12px] text-ink-3">
            使用内部员工账号登录
          </p>
        </div>
      </div>

      <div class="mb-3.5">
        <label class="mb-1.5 block text-[12px] font-medium text-ink-2">账号</label>
        <input
          v-model="username"
          type="text"
          autocomplete="username"
          placeholder="请输入员工账号"
          class="h-9 w-full rounded-sm border border-line-2 bg-bg px-3 text-[13px] text-ink outline-none focus:border-accent"
        >
      </div>

      <div class="mb-4">
        <label class="mb-1.5 block text-[12px] font-medium text-ink-2">密码</label>
        <input
          v-model="password"
          type="password"
          autocomplete="current-password"
          placeholder="请输入密码"
          class="h-9 w-full rounded-sm border border-line-2 bg-bg px-3 text-[13px] text-ink outline-none focus:border-accent"
        >
      </div>

      <div
        v-if="error"
        class="mb-3 rounded-lg border border-down/30 bg-down-soft px-3 py-2 text-[12px] text-down"
      >
        {{ error }}
      </div>

      <button
        type="submit"
        :disabled="loading"
        class="h-9 w-full rounded-btn bg-accent text-[13.5px] font-semibold text-on-accent transition-colors hover:bg-accent-2 disabled:opacity-60"
      >
        {{ loading ? '登录中…' : '登录基地门户' }}
      </button>
    </form>
  </div>
</template>
