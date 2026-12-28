<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { maskPhone } from '@/utils/auth'

/** 个人信息（只读）：头像首字、昵称、脱敏手机号；不加编辑输入与保存按钮 */
const router = useRouter()
const auth = useAuthStore()

const phoneMasked = computed(() => (auth.phone ? maskPhone(auth.phone) : '—'))
</script>

<template>
  <div class="ktv-page profile-page">
    <header class="k-topbar">
      <button
        type="button"
        class="k-iconbtn"
        aria-label="返回"
        @click="router.back()"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 5 8 12l6.5 7" /></svg>
      </button>
      <span class="k-topbar__title">个人信息</span>
      <span class="k-spacer" />
    </header>

    <section class="k-card profile-card">
      <div class="profile-row">
        <span>头像</span>
        <div class="profile-ava">{{ auth.nickname.slice(0, 1) }}</div>
      </div>
      <div class="profile-row">
        <span>昵称</span>
        <b class="txt">{{ auth.nickname }}</b>
      </div>
      <div class="profile-row">
        <span>手机号</span>
        <b>{{ phoneMasked }}</b>
      </div>
    </section>
  </div>
</template>

<style scoped>
.profile-page {
  padding-bottom: 32px;
}

.profile-card {
  margin: 8px 16px 0;
  padding: 4px 16px;
}

.profile-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 60px;
  font-size: 14px;
}

.profile-row + .profile-row {
  border-top: 1px solid var(--line);
}

.profile-row span {
  color: var(--t2);
}

.profile-row b {
  font-weight: 600;
  color: var(--t1);
  font-family: var(--num);
  word-break: break-all;
  text-align: right;
}

.profile-row b.txt {
  font-family: var(--font);
}

.profile-ava {
  width: 42px;
  height: 42px;
  border-radius: 50%;
  background: var(--ink);
  color: #fff;
  font-size: 16px;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
}
</style>
