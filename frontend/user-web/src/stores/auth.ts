import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { AuthProfile } from '@/types/auth'
import { clearProfile, clearToken, getProfile, getToken, setProfile, setToken } from '@/utils/auth'

/**
 * 登录态（AGENTS §7.3：全局只放登录态、用户信息、少量跨页缓存）
 * 真正的 token 读写仍在 utils/auth.ts，这里只是把它包成响应式状态供界面用。
 */
export const useAuthStore = defineStore('auth', () => {
  const token = ref<string>(getToken())
  const profile = ref<AuthProfile | null>(getProfile())

  const isLoggedIn = computed(() => token.value !== '')
  const nickname = computed(() => profile.value?.nickname || '微信用户')
  const phone = computed(() => profile.value?.phone || '')

  function signIn(nextToken: string, nextProfile: AuthProfile): void {
    token.value = nextToken
    profile.value = nextProfile
    setToken(nextToken)
    setProfile(nextProfile)
  }

  function signOut(): void {
    token.value = ''
    profile.value = null
    clearToken()
    clearProfile()
  }

  return { token, profile, isLoggedIn, nickname, phone, signIn, signOut }
})
