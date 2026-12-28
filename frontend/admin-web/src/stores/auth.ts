import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { getStaffMe, staffLogin } from '@/api/auth'
import type { LoginVO } from '@/types/api'
import { clearToken, getToken, setToken } from '@/utils/auth'

/**
 * 登录态：只存展示所需的身份信息。
 * 真实数据范围与权限由后端按 JWT 校验（AGENTS §5.8 / §7.5），前端不据此做安全判断。
 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref(getToken())
  const staffId = ref('')
  const role = ref<number | null>(null)
  const storeId = ref<string | null>(null)
  const accountType = ref('')

  const isLoggedIn = computed(() => Boolean(token.value))
  const isHeadquarter = computed(() => role.value === 1)
  const roleLabel = computed(() => {
    if (role.value === 1) {
      return '总部账号'
    }
    if (role.value === 2) {
      return `门店账号${storeId.value ? ` · 门店 ${storeId.value}` : ''}`
    }
    return '员工账号'
  })

  function applyLogin(vo: LoginVO): void {
    setToken(vo.token)
    token.value = vo.token
    role.value = vo.role ?? null
    storeId.value = vo.storeId ?? null
    accountType.value = vo.accountType
  }

  async function login(phone: string, password: string): Promise<void> {
    const vo = await staffLogin({ phone, password })
    applyLogin(vo)
    await loadProfile()
  }

  async function loadProfile(): Promise<void> {
    if (!token.value) {
      return
    }
    const me = await getStaffMe()
    staffId.value = me.id
    role.value = me.role ?? null
    storeId.value = me.storeId ?? null
    accountType.value = me.accountType
  }

  function logout(): void {
    clearToken()
    token.value = ''
    staffId.value = ''
    role.value = null
    storeId.value = null
    accountType.value = ''
  }

  return {
    token,
    staffId,
    role,
    storeId,
    accountType,
    isLoggedIn,
    isHeadquarter,
    roleLabel,
    login,
    loadProfile,
    logout
  }
})
