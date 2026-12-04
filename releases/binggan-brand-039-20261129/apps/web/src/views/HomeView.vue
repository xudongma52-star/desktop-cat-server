<script setup lang="ts">
import { ref } from 'vue'
import ArticleHomeFeed from '../components/ArticleHomeFeed.vue'
import PhotoCarousel from '../components/PhotoCarousel.vue'
import WritingActivityHeatmap from '../components/WritingActivityHeatmap.vue'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const reconnectRequested = ref(false)
const todayLabel = new Intl.DateTimeFormat('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }).format(new Date())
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

      <section v-if="!auth.readOnly" class="home-desktop" aria-label="桌面猫连接">
        <a class="desktop-reconnect" href="desktop-cat://reconnect" @click="reconnectRequested = true">重新连接当前桌面猫 <span aria-hidden="true">↗</span></a>
        <p v-if="reconnectRequested" role="status">请在浏览器提示中选择打开桌面猫。若没有提示，请<a href="/downloads/desktop-cat-windows-x64-setup.exe" download>下载支持网页重连的桌面猫</a>，安装后再点一次。</p>
      </section>

      </div>
  </div>
</template>

<style scoped>
.home-desktop { margin-block: clamp(42px, 6vw, 64px); padding-block: clamp(26px, 4vw, 35px); border-block: 1px solid #55594d30; }
.desktop-reconnect { display: inline-flex; align-items: center; gap: 12px; min-height: 48px; color: var(--corner-ink); text-underline-offset: 5px; }
.desktop-reconnect:hover { color: #755e48; }
.home-desktop p { margin: 6px 0 0; font-size: 13px; line-height: 1.65; }
</style>
