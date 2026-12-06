<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ApiError, getCatProfile, updateCatName } from '../api/cat-profile'
import type { CatProfile } from '../api/cat-profile'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const profile = ref<CatProfile | null>(null)
const catName = ref('')
const profileError = ref('')
const profileNotice = ref('')
const savingProfile = ref(false)

async function loadProfile() {
  try {
    profile.value = await getCatProfile()
    catName.value = profile.value.catName
  } catch (caught) {
    profileError.value = caught instanceof Error ? caught.message : '小猫资料暂时不可用。'
  }
}

async function saveCatName() {
  if (auth.readOnly || !profile.value || savingProfile.value) return
  profileError.value = ''
  profileNotice.value = ''
  savingProfile.value = true
  try {
    profile.value = await updateCatName(profile.value, catName.value)
    catName.value = profile.value.catName
    profileNotice.value = '已保存。'
  } catch (caught) {
    if (caught instanceof ApiError && caught.code === 'CAT_PROFILE_VERSION_CONFLICT') {
      profileError.value = '资料已在别处更新，已为你载入最新内容，请再确认一次。'
      await loadProfile()
    } else if (caught instanceof Error) {
      profileError.value = caught.message
    } else {
      profileError.value = '保存失败，请稍后再试。'
    }
  } finally {
    savingProfile.value = false
  }
}

onMounted(loadProfile)
</script>

<template>
  <section class="content-page narrow-page">
    <header class="page-heading"><h1>我的小猫</h1></header>
    <form class="cat-profile-form" @submit.prevent="saveCatName">
      <label class="field" for="cat-name">
        <span>小猫名字</span>
        <input id="cat-name" v-model="catName" maxlength="20" :disabled="auth.readOnly || !profile || savingProfile" autocomplete="off" />
      </label>
      <button v-if="!auth.readOnly" type="submit" :disabled="!profile || savingProfile">{{ savingProfile ? '保存中…' : '保存' }}</button>
      <p v-if="profileError" class="form-message error" role="alert">{{ profileError }}</p>
      <p v-else-if="profileNotice" class="form-message success" role="status">{{ profileNotice }}</p>
    </form>
  </section>
</template>

<style scoped>
.cat-profile-form { display: grid; gap: 16px; max-width: 28rem; }
.cat-profile-form button { justify-self: start; }
</style>
