<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter, RouterLink } from 'vue-router'
import { showSuccessToast, showToast } from 'vant'
import { login, register } from '@/api/auth'
import { ApiError, getErrorMessage } from '@/utils/request'
import { getProfile } from '@/utils/auth'
import { useAuthStore } from '@/stores/auth'

/**
 * 登录 / 注册（user-web-spec §3.1，2026-11-30 验收后修订布局）
 * - 品牌区与表单间留白 ≥32px；两个 Tab 居中等距
 * - 「我已阅读并同意《服务条款》」未勾选时提交按钮禁用
 * - 输入框与按钮同宽，字段间距 ≥20px，按钮高 ≥44px
 * 接口：POST /api/auth/login、POST /api/auth/register
 * 错误码：40103 →「手机号或密码错误」；40904 →「该手机号已注册」
 */
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const brandTitle = import.meta.env.VITE_APP_TITLE || 'KTV 预约'
const mode = ref<'login' | 'register'>('login')
const phone = ref('')
const password = ref('')
const nickname = ref('')
const agreed = ref(false)
const submitting = ref(false)
const formError = ref('')

const submitText = computed(() => (mode.value === 'login' ? '登录' : '注册并登录'))
const canSubmit = computed(() => agreed.value && !submitting.value)

function switchMode(next: 'login' | 'register'): void {
  mode.value = next
  formError.value = ''
}

function validate(): string {
  if (!/^1\d{10}$/.test(phone.value)) {
    return '请输入 11 位手机号'
  }
  if (password.value.length < 6 || password.value.length > 32) {
    return '密码长度需为 6–32 位'
  }
  return ''
}

function redirectAfterLogin(): void {
  const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
  void router.replace(redirect)
}

async function onSubmit(): Promise<void> {
  if (!agreed.value) {
    formError.value = '请先阅读并同意《服务条款》'
    return
  }
  const message = validate()
  if (message) {
    formError.value = message
    return
  }

  submitting.value = true
  formError.value = ''
  try {
    if (mode.value === 'register') {
      await register({
        phone: phone.value,
        password: password.value,
        nickname: nickname.value.trim() || undefined,
      })
      showSuccessToast('注册成功，请登录')
      mode.value = 'login'
      password.value = ''
      return
    }

    const result = await login({ phone: phone.value, password: password.value })
    // LoginVO 没有昵称/手机号：手机号用输入值，昵称沿用本机记录（没有则按尾号生成）
    const remembered = getProfile()
    const displayName =
      remembered && remembered.phone === phone.value
        ? remembered.nickname
        : `顾客${phone.value.slice(-4)}`
    auth.signIn(result.token, { phone: phone.value, nickname: displayName })
    showSuccessToast('登录成功')
    redirectAfterLogin()
  } catch (error) {
    if (error instanceof ApiError) {
      if (error.code === 40103) {
        formError.value = '手机号或密码错误'
      } else if (error.code === 40904) {
        formError.value = '该手机号已注册'
      } else {
        formError.value = error.message || getErrorMessage(error)
      }
    } else {
      formError.value = getErrorMessage(error)
    }
    showToast(formError.value)
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <header class="login-hero">
      <button
        type="button"
        class="k-iconbtn login-back"
        aria-label="返回"
        @click="router.back()"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 5 8 12l6.5 7" /></svg>
      </button>
      <div class="brand-tile" aria-hidden="true">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M9 18V5l12-2v13" /><circle cx="6" cy="18" r="3" /><circle cx="18" cy="16" r="3" /></svg>
      </div>
      <h1>{{ brandTitle }}</h1>
      <p>登录后可预定包厢、查看预约与订单</p>
      <div class="eq" aria-hidden="true"><i /><i /><i /><i /><i /><i /></div>
    </header>

    <section class="login-sheet">
      <div class="k-seg" role="tablist" aria-label="登录方式">
        <button
          type="button"
          role="tab"
          :aria-selected="mode === 'login'"
          :class="{ 'is-active': mode === 'login' }"
          :disabled="submitting"
          @click="switchMode('login')"
        >
          登录
        </button>
        <button
          type="button"
          role="tab"
          :aria-selected="mode === 'register'"
          :class="{ 'is-active': mode === 'register' }"
          :disabled="submitting"
          @click="switchMode('register')"
        >
          注册
        </button>
      </div>

      <div class="k-field">
        <label for="loginPhone">手机号</label>
        <input
          id="loginPhone"
          v-model="phone"
          type="tel"
          inputmode="numeric"
          maxlength="11"
          placeholder="请输入 11 位手机号"
          autocomplete="tel"
        >
      </div>

      <div class="k-field">
        <label for="loginPwd">密码</label>
        <input
          id="loginPwd"
          v-model="password"
          type="password"
          autocomplete="current-password"
        >
      </div>

      <div
        v-if="mode === 'register'"
        class="k-field"
      >
        <label for="loginNick">昵称 <em>选填</em></label>
        <input
          id="loginNick"
          v-model="nickname"
          type="text"
          maxlength="16"
          autocomplete="nickname"
        >
      </div>

      <p
        v-if="formError"
        class="login-err"
        role="alert"
      >
        {{ formError }}
      </p>

      <div class="form-terms terms-row">
        <label class="k-agree">
          <input
            v-model="agreed"
            type="checkbox"
          >
          <span class="box" aria-hidden="true" />
          <span>我已阅读并同意</span>
        </label>
        <RouterLink class="terms-link" to="/terms">《服务条款》</RouterLink>
      </div>

      <button
        type="button"
        class="k-btn k-btn--primary k-btn--block login-submit"
        :disabled="!canSubmit"
        @click="onSubmit"
      >
        <span
          v-if="submitting"
          class="spinner"
        />
        {{ submitting ? '处理中…' : submitText }}
      </button>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
  background: var(--ink);
}

.login-hero {
  position: relative;
  flex: 0 0 auto;
  padding: calc(58px + env(safe-area-inset-top)) 24px 38px;
  color: #fff;
  overflow: hidden;
  box-sizing: border-box;
}

.login-back {
  position: absolute;
  top: calc(10px + env(safe-area-inset-top));
  left: 8px;
  color: #fff;
}

.login-back:active {
  background: rgba(255, 255, 255, 0.12);
}

.brand-tile {
  width: 54px;
  height: 54px;
  border-radius: 18px;
  background: var(--primary);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
}

.brand-tile svg {
  width: 28px;
  height: 28px;
}

.login-hero h1 {
  margin: 18px 0 0;
  font-size: 28px;
  font-weight: 800;
  letter-spacing: 1px;
  color: #fff;
}

.login-hero p {
  margin: 8px 0 0;
  font-size: 14px;
  color: rgba(255, 255, 255, 0.74);
}

.eq {
  position: absolute;
  right: 20px;
  top: calc(82px + env(safe-area-inset-top));
  display: flex;
  gap: 5px;
  align-items: flex-end;
  height: 92px;
  pointer-events: none;
}

.eq i {
  width: 6px;
  border-radius: 3px;
  background: rgba(255, 255, 255, 0.14);
}

.eq i:nth-child(1) { height: 34px; }
.eq i:nth-child(2) { height: 64px; background: var(--primary); }
.eq i:nth-child(3) { height: 46px; }
.eq i:nth-child(4) { height: 88px; background: var(--accent); }
.eq i:nth-child(5) { height: 26px; }
.eq i:nth-child(6) { height: 52px; background: rgba(255, 255, 255, 0.28); }

.login-sheet {
  flex: 1 1 auto;
  background: #fff;
  border-radius: 28px 28px 0 0;
  padding: 22px 24px 28px;
}

.k-seg {
  display: flex;
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 14px;
  padding: 4px;
  gap: 4px;
}

.k-seg button {
  flex: 1;
  height: 40px;
  border: 0;
  border-radius: 10px;
  background: transparent;
  font-size: 14px;
  font-weight: 600;
  font-family: inherit;
  color: var(--t3);
}

.k-seg button.is-active {
  background: var(--ink);
  color: #fff;
  font-weight: 700;
}

.k-seg button:disabled {
  opacity: 0.7;
}

.k-field {
  margin-top: 16px;
}

.k-field label {
  display: flex;
  justify-content: space-between;
  font-size: 13px;
  font-weight: 600;
  color: var(--t2);
  margin-bottom: 6px;
}

.k-field label em {
  font-style: normal;
  font-weight: 500;
  color: var(--t4);
}

.k-field input {
  width: 100%;
  height: 50px;
  border-radius: 14px;
  border: 1px solid var(--line);
  background: var(--surface-2);
  padding: 0 14px;
  font-size: 15px;
  color: var(--t1);
  outline: none;
  font-family: inherit;
  box-sizing: border-box;
}

.k-field input:focus {
  border-color: var(--primary);
  background: #fff;
  box-shadow: 0 0 0 3px var(--primary-soft);
}

.k-field input::placeholder {
  color: var(--t4);
}

.login-err {
  margin: 12px 0 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--danger);
}

.terms-row {
  display: flex;
  align-items: center;
  flex-wrap: nowrap;
  margin-top: 10px;
  min-height: 44px;
  font-size: 13px;
}

.k-agree {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 44px;
  font-size: 13px;
  color: var(--t2);
  cursor: pointer;
  position: relative;
  white-space: nowrap;
}

.terms-link {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  color: var(--primary);
  font-weight: 700;
  text-decoration: underline;
  text-underline-offset: 3px;
  white-space: nowrap;
}

.k-agree input {
  position: absolute;
  opacity: 0;
  width: 0;
  height: 0;
}

.k-agree .box {
  width: 18px;
  height: 18px;
  border-radius: 6px;
  border: 1.5px solid var(--line-2);
  background: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex: 0 0 18px;
  box-sizing: border-box;
}

.k-agree .box::after {
  content: '';
  width: 9px;
  height: 5px;
  border-left: 2px solid #fff;
  border-bottom: 2px solid #fff;
  transform: rotate(-45deg) translateY(-1px);
  opacity: 0;
}

.k-agree input:checked + .box {
  background: var(--primary);
  border-color: var(--primary);
}

.k-agree input:checked + .box::after {
  opacity: 1;
}

.login-submit {
  margin-top: 10px;
}
</style>
