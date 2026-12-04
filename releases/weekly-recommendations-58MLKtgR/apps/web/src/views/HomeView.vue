<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ApiError, getCatProfile, updateCatName } from '../api/cat-profile'
import type { CatProfile } from '../api/cat-profile'
import ArticleHomeFeed from '../components/ArticleHomeFeed.vue'
import PhotoCarousel from '../components/PhotoCarousel.vue'
import WritingActivityHeatmap from '../components/WritingActivityHeatmap.vue'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const reconnectRequested = ref(false)
const profile = ref<CatProfile | null>(null)
const catName = ref('')
const profileError = ref('')
const profileNotice = ref('')
const savingProfile = ref(false)
const todayLabel = new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }).format(new Date())

async function loadProfile() {
  profileError.value = ''
  try {
    profile.value = await getCatProfile()
    catName.value = profile.value.catName
  } catch {
    profileError.value = '小猫资料暂时不可用。'
  }
}

async function saveCatName() {
  if (!profile.value || savingProfile.value) return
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
    } else if (caught instanceof ApiError) {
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
  <div class="home-view">
      <section class="corner-intro" aria-label="草木浮雕">
        <!-- 旧首屏文案保留在源码；全屏浮雕由外层场景呈现，业务入口改由 Menu 进入。 -->
        <div class="corner-intro-copy" aria-hidden="true" inert>
          <h1 id="corner-intro-title"><span class="corner-title-line"><span class="corner-title-text">我们的小日子，</span></span><span class="corner-title-line"><span class="corner-title-text">和一只小猫。</span></span></h1>
          <div class="corner-intro-actions">
            <RouterLink v-if="!auth.readOnly" class="corner-primary-action" to="/records/new">写下今天 <span aria-hidden="true">↗</span></RouterLink>
            <RouterLink class="corner-text-action" to="/records">翻翻记录 <span aria-hidden="true">→</span></RouterLink>
          </div>
        </div>
        <div class="corner-intro-footer" aria-hidden="true" inert>
          <span>今天 · {{ todayLabel }}</span>
          <a href="#home-memories">往下看看 <span aria-hidden="true">↓</span></a>
        </div>
      </section>

      <div id="home-memories" class="corner-home-sections">
      <WritingActivityHeatmap />

      <PhotoCarousel />

      <ArticleHomeFeed />

      <div class="home-companion-settings">
        <section v-if="!auth.readOnly" class="home-desktop" aria-label="桌面猫连接">
          <a class="desktop-reconnect" href="desktop-cat://reconnect" @click="reconnectRequested = true">重新连接当前桌面猫 <span aria-hidden="true">↗</span></a>
          <p v-if="reconnectRequested" role="status">请在浏览器提示中选择打开桌面猫。若没有提示，请<a href="/downloads/desktop-cat-0.3.8-x64-setup.exe" download>下载支持网页重连的桌面猫</a>，安装后再点一次。</p>
        </section>

        <section class="home-cat-profile" aria-labelledby="profile-title">
          <h2 id="profile-title"><label for="cat-name">小猫名字</label></h2>
          <form class="cat-name-form" @submit.prevent="saveCatName">
            <div class="cat-name-input-row">
              <input id="cat-name" v-model="catName" maxlength="20" :disabled="auth.readOnly || !profile || savingProfile" placeholder="小猫名字" autocomplete="off" />
              <button v-if="!auth.readOnly" type="submit" :disabled="!profile || savingProfile">{{ savingProfile ? '保存中…' : '保存' }} <span aria-hidden="true">↗</span></button>
            </div>
            <p v-if="profileError" class="form-message error" role="alert">{{ profileError }}</p>
            <p v-else-if="profileNotice" class="form-message success" role="status">{{ profileNotice }}</p>
          </form>
        </section>
      </div>

      </div>
  </div>
</template>

<style scoped>
.home-companion-settings { display: grid; grid-template-columns: 1fr 2fr; gap: clamp(32px, 6vw, 96px); margin-block: 64px; padding-block: 35px; border-block: 1px solid #55594d30; }
.home-companion-settings h2 { margin: 0; color: var(--corner-ink); font-family: 'Songti SC', 'SimSun', serif; font-size: 24px; font-weight: 400; }
.home-desktop { align-self: start; }
.desktop-reconnect { display: inline-flex; align-items: center; gap: 12px; min-height: 48px; color: var(--corner-ink); text-underline-offset: 5px; }
.desktop-reconnect:hover { color: #755e48; }
.home-desktop p { margin: 6px 0 0; font-size: 13px; line-height: 1.65; }
.home-cat-profile:only-child { grid-column: 1 / -1; }
.home-cat-profile { display: grid; grid-template-columns: auto minmax(0, 1fr); align-items: start; gap: 30px; }
.home-cat-profile h2 { line-height: 48px; white-space: nowrap; }
.cat-name-input-row { display: flex; align-items: center; gap: 25px; border-bottom: 1px solid #55594d55; }
.cat-name-input-row input { min-width: 0; min-height: 48px; flex: 1; padding: 9px 0; color: var(--corner-ink); border: 0; border-radius: 0; background: transparent; font-family: 'Songti SC', 'SimSun', serif; font-size: 23px; }
.cat-name-input-row input:disabled { opacity: .8; }
.cat-name-input-row button { flex-shrink: 0; gap: 20px; min-height: 44px; padding: 8px 0 8px 12px; border-radius: 0; color: var(--corner-ink); background: transparent; }
.cat-name-input-row button:hover { color: #8d7156; background: transparent; }
@media (max-width: 700px) {
  .home-companion-settings { grid-template-columns: 1fr; gap: 24px; margin-block: 42px; padding-block: 26px; }
  .home-cat-profile { gap: 24px; }
  .home-companion-settings h2 { font-size: 21px; }
  .cat-name-input-row { gap: 10px; }
  .cat-name-input-row input { font-size: 21px; }
  .cat-name-input-row button { gap: 8px; }
}
</style>
