<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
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
  <div class="login">
    <button
      type="button"
      class="login__back"
      aria-label="返回"
      @click="router.back()"
    >
      <van-icon name="arrow-left" />
    </button>

    <header class="brand">
      <div class="brand__logo">
        <van-icon name="music-o" />
      </div>
      <h1 class="brand__title">
        KTV 智能预约
      </h1>
      <p class="brand__sub">
        登录后可预定包厢、查看预约与订单
      </p>
    </header>

    <nav class="tabs">
      <button
        type="button"
        class="tabs__item"
        :class="{ 'tabs__item--active': mode === 'login' }"
        @click="switchMode('login')"
      >
        登录
      </button>
      <button
        type="button"
        class="tabs__item"
        :class="{ 'tabs__item--active': mode === 'register' }"
        @click="switchMode('register')"
      >
        注册
      </button>
    </nav>

    <div class="form">
      <van-field
        v-model="phone"
        type="tel"
        label="手机号"
        placeholder="请输入 11 位手机号"
        maxlength="11"
      />
      <van-field
        v-model="password"
        type="password"
        label="密码"
        placeholder="6–32 位密码"
      />
      <van-field
        v-if="mode === 'register'"
        v-model="nickname"
        label="昵称"
        placeholder="选填，不填按手机尾号生成"
        maxlength="16"
      />

      <p
        v-if="formError"
        class="form__error"
      >
        {{ formError }}
      </p>

      <van-checkbox
        v-model="agreed"
        shape="square"
        icon-size="16px"
        class="form__terms"
      >
        我已阅读并同意《服务条款》
      </van-checkbox>

      <button
        type="button"
        class="form__submit"
        :disabled="!canSubmit"
        @click="onSubmit"
      >
        {{ submitting ? '处理中…' : submitText }}
      </button>
    </div>
  </div>
</template>

<style scoped>
.login {
  min-height: 100vh;
  /* 内容区从视口 ~19% 起，既不顶边也不过分下沉 */
  padding: 19vh 16px 32px;
  box-sizing: border-box;
  background: #fff;
}

.login__back {
  position: absolute;
  top: 14px;
  left: 12px;
  width: 36px;
  height: 36px;
  border: none;
  background: transparent;
  color: var(--text-main);
  font-size: 18px;
}

.brand {
  text-align: center;
  /* 与表单之间的呼吸空间，规格要求 ≥32px */
  margin-bottom: 40px;
}

.brand__logo {
  width: 56px;
  height: 56px;
  margin: 0 auto 16px;
  border-radius: 18px;
  background: linear-gradient(135deg, var(--brand-green) 0%, var(--brand-green) 100%);
  color: #fff;
  font-size: 26px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.brand__title {
  margin: 0;
  font-size: 22px;
  font-weight: 600;
  color: var(--text-main);
}

.brand__sub {
  margin: 8px 0 0;
  font-size: 12px;
  color: #8a8f99;
}

.tabs {
  display: flex;
  justify-content: center;
  gap: 56px;
  margin-bottom: 24px;
}

.tabs__item {
  position: relative;
  padding: 6px 2px 10px;
  border: none;
  background: transparent;
  font-size: 16px;
  color: #8a8f99;
}

.tabs__item--active {
  color: var(--text-main);
  font-weight: 600;
}

.tabs__item--active::after {
  content: '';
  position: absolute;
  left: 50%;
  bottom: 0;
  width: 24px;
  height: 2px;
  border-radius: 1px;
  background: var(--brand-green-deep);
  transform: translateX(-50%);
}

.form {
  display: flex;
  flex-direction: column;
  gap: 20px;
  width: 100%;
}

.form :deep(.van-cell) {
  padding: 12px 0;
  border-bottom: 1px solid #f0f2f5;
  background: transparent;
}

.form :deep(.van-cell::after) {
  display: none;
}

.form :deep(.van-field__label) {
  width: 64px;
  font-size: 14px;
  color: #4b5563;
}

.form__error {
  margin: 0;
  color: #d93026;
  font-size: 12px;
}

.form__terms {
  font-size: 12px;
  color: #6b7280;
}

.form__submit {
  width: 100%;
  min-height: 46px;
  border: none;
  border-radius: 23px;
  background: var(--brand-green-deep);
  color: #fff;
  font-size: 16px;
  font-weight: 600;
}

.form__submit:disabled {
  background: #d7dcd6;
  color: #ffffff;
}
</style>
