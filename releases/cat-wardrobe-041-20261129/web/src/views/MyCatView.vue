<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ApiError, getCatProfile, updateCatName, updateCatOutfit } from '../api/cat-profile'
import type { CatProfile } from '../api/cat-profile'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const profile = ref<CatProfile | null>(null)
const catName = ref('')
const profileError = ref('')
const profileNotice = ref('')
const savingProfile = ref(false)
const outfitBusy = ref(false)
const outfitError = ref('')
const outfitNotice = ref('')

async function toggleScarf() {
  if (auth.readOnly || !profile.value || savingProfile.value || outfitBusy.value) return
  const outfit = profile.value.outfitId === 'red-scarf' ? 'original' : 'red-scarf'
  outfitBusy.value = true
  outfitNotice.value = ''
  outfitError.value = ''
  try {
    profile.value = await updateCatOutfit(profile.value, outfit)
    outfitNotice.value = outfit === 'red-scarf' ? '已穿上红围巾。' : '已换回原来的装扮。'
  } catch (error) {
    if (error instanceof ApiError && error.status === 409) {
      try {
        profile.value = await getCatProfile()
        outfitError.value = '小猫资料刚有更新，请确认后再换装。'
      } catch (reloadError) {
        outfitError.value = reloadError instanceof Error ? reloadError.message : '小猫资料读取失败。'
      }
    } else {
      outfitError.value = error instanceof Error ? error.message : '换装失败，请重试。'
    }
  } finally {
    outfitBusy.value = false
  }
}

async function loadProfile() {
  try {
    profile.value = await getCatProfile()
    catName.value = profile.value.catName
  } catch (caught) {
    profileError.value = caught instanceof Error ? caught.message : '小猫资料暂时不可用。'
  }
}

async function saveCatName() {
  if (auth.readOnly || !profile.value || savingProfile.value || outfitBusy.value) return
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
      <button v-if="!auth.readOnly" type="submit" :disabled="!profile || savingProfile || outfitBusy">{{ savingProfile ? '保存中…' : '保存' }}</button>
      <p v-if="profileError" class="form-message error" role="alert">{{ profileError }}</p>
      <p v-else-if="profileNotice" class="form-message success" role="status">{{ profileNotice }}</p>
    </form>
    <section class="wardrobe" aria-labelledby="wardrobe-title">
      <h2 id="wardrobe-title">衣服库</h2>
      <article class="scarf-card">
        <div class="swatch"><img src="/cat-wardrobe/red-scarf.png" width="150" height="150" alt="戴红围巾的黑色小猫" /></div>
        <div class="garment">
          <h3>红围巾</h3>
          <p v-if="profile">{{ profile.outfitId === 'red-scarf' ? '正在穿戴' : '未穿戴' }}</p>
          <button v-if="!auth.readOnly" type="button" :disabled="!profile || outfitBusy || savingProfile" @click="toggleScarf">
            {{ outfitBusy ? '换装中…' : profile?.outfitId === 'red-scarf' ? '脱下围巾' : '穿上围巾' }}
          </button>
        </div>
      </article>
      <p v-if="outfitError" class="form-message error" role="alert">{{ outfitError }}</p>
      <p v-else-if="outfitNotice" class="form-message success" role="status">{{ outfitNotice }}</p>
    </section>
  </section>
</template>

<style scoped>
.cat-profile-form { display: grid; gap: 16px; max-width: 28rem; }
.cat-profile-form button { justify-self: start; }
.wardrobe { margin-block: 2.5rem; max-width: 34rem; }
.wardrobe h2 { margin: 0 0 1rem; font-size: 1.45rem; }
.scarf-card { display: grid; grid-template-columns: minmax(6rem, 42%) 1fr; overflow: hidden; border: 1px solid #ded3c8; border-radius: 16px; background: #fffcf8; color: #382d28; }
.swatch { display: grid; place-items: center; min-height: 10.5rem; background-color: #f0e4d7; background-image: repeating-linear-gradient(0deg, transparent 0 13px, #b09a7d18 13px 14px), repeating-linear-gradient(90deg, transparent 0 13px, #b09a7d18 13px 14px); }
.swatch img { width: min(90%, 9rem); height: auto; image-rendering: pixelated; }
.garment { align-self: center; padding: 1rem clamp(.8rem, 3vw, 1.65rem); }
.garment h3 { margin: 0; font-size: 1.2rem; }
.garment p { margin: .3rem 0 1rem; color: #67574d; font-size: .85rem; }
.garment button { padding: .5rem 1rem; background: #873343; color: white; border: 0; border-radius: 8px; cursor: pointer; }
.garment button:disabled { opacity: .6; cursor: default; }
</style>
