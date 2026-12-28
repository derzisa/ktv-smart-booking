<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { showToast } from 'vant'
import { useAuthStore } from '@/stores/auth'
import { maskPhone } from '@/utils/auth'

/**
 * 用户信息（无原型，按 §4.5 统一风格）
 * 手机号只读；昵称可编辑，但保存接口属 M4-08 未实现 → 保存按钮灰显 + 「暂未开放」
 */
const router = useRouter()
const auth = useAuthStore()

const nickname = ref(auth.nickname)
const phoneMasked = computed(() => (auth.phone ? maskPhone(auth.phone) : '—'))
const dirty = computed(() => nickname.value.trim() !== auth.nickname && nickname.value.trim() !== '')

function onSave(): void {
  showToast('暂未开放')
}

function goBack(): void {
  router.back()
}
</script>

<template>
  <div class="ktv-page profile-page">
    <van-nav-bar
      title="个人信息"
      left-arrow
      @click-left="goBack"
    />

    <section class="card">
      <div class="row">
        <span class="row__label">头像</span>
        <span class="row__avatar">{{ auth.nickname.slice(0, 1) }}</span>
      </div>

      <label class="row">
        <span class="row__label">昵称</span>
        <input
          v-model="nickname"
          class="row__input"
          type="text"
          maxlength="16"
          placeholder="请输入昵称"
        >
      </label>

      <div class="row">
        <span class="row__label">手机号</span>
        <span class="row__value">{{ phoneMasked }}</span>
      </div>
    </section>

    <p class="hint">
      昵称修改接口尚未开放，当前仅可查看。
    </p>

    <button
      type="button"
      class="save"
      :class="{ 'save--active': dirty }"
      @click="onSave"
    >
      保存
    </button>
  </div>
</template>

<style scoped>
.profile-page {
  padding-bottom: 32px;
  background: var(--page-bg);
}

.card {
  margin: 16px;
  padding: 4px 16px;
  background: #fff;
  border-radius: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 16px 0;
  font-size: 14px;
}

.row + .row {
  border-top: 1px solid #f2f3f5;
}

.row__label {
  flex: 0 0 64px;
  color: #4b5563;
}

.row__input {
  flex: 1 1 0;
  min-width: 0;
  border: none;
  outline: none;
  font-size: 14px;
  color: var(--text-main);
  background: transparent;
  text-align: right;
}

.row__value {
  flex: 1 1 0;
  text-align: right;
  color: #8a8f99;
}

.row__avatar {
  margin-left: auto;
  width: 40px;
  height: 40px;
  border-radius: 50%;
  background: var(--brand-green-soft);
  color: #2f7a2c;
  font-size: 16px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
}

.hint {
  margin: 0 20px;
  color: #8a8f99;
  font-size: 12px;
}

.save {
  display: block;
  width: calc(100% - 32px);
  margin: 20px 16px 0;
  min-height: 46px;
  border: none;
  border-radius: 23px;
  background: #f2f3f5;
  color: #b0b5bd;
  font-size: 16px;
  font-weight: 600;
}

.save--active {
  background: var(--brand-green-soft);
  color: #2f7a2c;
}
</style>
