<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'
import { useRoute, useRouter } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

const formRef = ref<FormInstance>()
const loading = ref(false)
const showPassword = ref(false)
const form = reactive({ phone: '', password: '' })

const rules: FormRules<typeof form> = {
  phone: [
    { required: true, message: '请输入手机号', trigger: 'blur' },
    { pattern: /^1\d{10}$/, message: '请输入 11 位手机号', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度 6-32 位', trigger: 'blur' }
  ]
}

async function submit(): Promise<void> {
  if (loading.value || !formRef.value) {
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }

  loading.value = true
  try {
    await authStore.login(form.phone.trim(), form.password)
    ElMessage.success('登录成功')
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/stores'
    await router.replace(redirect)
  } catch {
    // 40103 等错误提示由 request.ts 统一 toast
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <section class="brand-panel">
      <div class="brand-top">
        <svg
          class="brand-icon"
          viewBox="0 0 28 28"
          fill="none"
          aria-hidden="true"
        >
          <rect
            x="10.5"
            y="3"
            width="7"
            height="13"
            rx="3.5"
            stroke="currentColor"
            stroke-width="1.5"
          />
          <path
            d="M6.5 13.5a7.5 7.5 0 0 0 15 0"
            stroke="currentColor"
            stroke-width="1.5"
            stroke-linecap="round"
          />
          <path
            d="M14 21v4"
            stroke="currentColor"
            stroke-width="1.5"
            stroke-linecap="round"
          />
        </svg>
        <span class="brand-name">KTV 管理端</span>
      </div>

      <div class="brand-copy">
        <h1 class="brand-headline">
          让每一场欢唱，<br>准时开始。
        </h1>
        <p class="brand-sub">
          门店运营、预约管理与会员服务，集中在一个安静的工作台。
        </p>
      </div>

      <div class="brand-foot">
        门店运营 · 预约管理 · 会员服务
      </div>

      <svg
        class="brand-deco"
        viewBox="0 0 340 120"
        fill="none"
        aria-hidden="true"
      >
        <path
          d="M0 60h38l12-26 14 52 16-74 18 92 16-58 14 30 18-16 16 30 14-44 16 58 16-30h42"
          stroke="currentColor"
          stroke-width="1.2"
          stroke-linejoin="round"
        />
      </svg>
    </section>

    <section class="form-panel">
      <span class="mobile-brand">KTV 管理端</span>

      <div class="form-wrap">
        <h2 class="form-title">
          欢迎回来
        </h2>
        <p class="form-subtitle">
          登录门店运营后台
        </p>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          label-position="top"
          class="login-form"
          @submit.prevent="submit"
        >
          <el-form-item
            label="手机号"
            prop="phone"
          >
            <el-input
              v-model="form.phone"
              placeholder="请输入员工手机号"
              size="large"
              maxlength="11"
              autocomplete="username"
              class="num"
            />
          </el-form-item>
          <el-form-item
            label="密码"
            prop="password"
          >
            <el-input
              v-model="form.password"
              :type="showPassword ? 'text' : 'password'"
              placeholder="请输入密码"
              size="large"
              autocomplete="current-password"
              @keyup.enter="submit"
            >
              <template #suffix>
                <button
                  type="button"
                  class="pwd-toggle"
                  :aria-label="showPassword ? '隐藏密码' : '显示密码'"
                  @click="showPassword = !showPassword"
                >
                  <svg
                    viewBox="0 0 16 16"
                    fill="none"
                    aria-hidden="true"
                  >
                    <path
                      d="M1.5 8s2.4-4 6.5-4 6.5 4 6.5 4-2.4 4-6.5 4S1.5 8 1.5 8Z"
                      stroke="currentColor"
                      stroke-width="1.2"
                    />
                    <circle
                      cx="8"
                      cy="8"
                      r="2"
                      stroke="currentColor"
                      stroke-width="1.2"
                    />
                    <path
                      v-if="!showPassword"
                      d="M3 13 13 3"
                      stroke="currentColor"
                      stroke-width="1.2"
                      stroke-linecap="round"
                    />
                  </svg>
                </button>
              </template>
            </el-input>
          </el-form-item>

          <el-button
            type="primary"
            size="large"
            class="login-submit"
            :loading="loading"
            @click="submit"
          >
            登录
          </el-button>
        </el-form>

        <p class="login-hint">
          账号由总部创建；权限与数据范围由后端校验。
        </p>
      </div>

      <span class="login-version">v0.1.0</span>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  display: grid;
  grid-template-columns: 42% 58%;
  min-height: 100%;
  background: var(--bg-card);
}

/* ---------- 左栏品牌门面 ---------- */
.brand-panel {
  position: relative;
  display: flex;
  flex-direction: column;
  min-width: 0;
  padding: 48px 64px;
  overflow: hidden;
  color: #ffffff;
  background-color: #0c1f18;
  background-image: radial-gradient(
    circle at 28% 26%,
    rgba(52, 199, 89, 0.12),
    transparent 58%
  );
  animation: brand-in 220ms ease-out both;
}

.brand-top {
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-icon {
  width: 28px;
  height: 28px;
  color: rgba(255, 255, 255, 0.9);
}

.brand-name {
  font-size: 16px;
  font-weight: 600;
  letter-spacing: -0.02em;
}

.brand-copy {
  margin: auto 0;
  max-width: 460px;
}

.brand-headline {
  margin: 0;
  font-size: 36px;
  font-weight: 600;
  line-height: 1.25;
  letter-spacing: -0.02em;
  color: #ffffff;
}

.brand-sub {
  margin: 20px 0 0;
  max-width: 380px;
  font-size: 14px;
  line-height: 1.7;
  color: rgba(255, 255, 255, 0.62);
}

.brand-foot {
  font-size: 12px;
  color: rgba(255, 255, 255, 0.42);
}

.brand-deco {
  position: absolute;
  right: -32px;
  bottom: 24px;
  width: 340px;
  height: 120px;
  color: #ffffff;
  opacity: 0.08;
  pointer-events: none;
}

/* ---------- 右栏表单区 ---------- */
.form-panel {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-width: 0;
  padding: 48px;
  background: var(--bg-card);
}

.form-wrap {
  width: 100%;
  max-width: 420px;
  animation: form-in 180ms ease-out both;
}

.form-title {
  margin: 0;
  font-size: 34px;
  font-weight: 600;
  letter-spacing: -0.02em;
  color: var(--text-primary);
}

.form-subtitle {
  margin: 10px 0 36px;
  font-size: 14px;
  color: var(--text-secondary);
}

.login-form :deep(.el-form-item__label) {
  font-size: 13px;
  font-weight: 500;
  color: var(--text-secondary);
}

.login-submit {
  width: 100%;
  height: 40px;
  margin-top: 8px;
  font-size: 15px;
}

.login-submit:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}

.pwd-toggle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  padding: 0;
  border: none;
  border-radius: 6px;
  background: transparent;
  color: var(--text-tertiary);
  cursor: pointer;
}

.pwd-toggle svg {
  width: 16px;
  height: 16px;
}

.pwd-toggle:hover {
  color: var(--text-primary);
}

.pwd-toggle:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 1px;
}

.login-hint {
  margin: 24px 0 0;
  font-size: 12px;
  color: var(--text-tertiary);
}

.login-version {
  position: absolute;
  right: 32px;
  bottom: 24px;
  font-size: 12px;
  color: var(--text-tertiary);
}

.mobile-brand {
  display: none;
}

@keyframes brand-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

@keyframes form-in {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}

@media (max-width: 960px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .brand-panel {
    display: none;
  }

  .form-panel {
    min-height: 100vh;
    padding: 96px 32px 48px;
  }

  .mobile-brand {
    position: absolute;
    top: 28px;
    left: 50%;
    display: block;
    transform: translateX(-50%);
    font-size: 15px;
    font-weight: 600;
    letter-spacing: -0.02em;
    color: var(--text-primary);
  }
}

@media (prefers-reduced-motion: reduce) {
  .brand-panel,
  .form-wrap {
    animation: none;
  }
}
</style>
