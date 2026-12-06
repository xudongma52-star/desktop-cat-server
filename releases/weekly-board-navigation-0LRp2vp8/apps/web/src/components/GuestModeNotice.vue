<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref } from 'vue'

const dialog = ref<HTMLDialogElement | null>(null)
function showNotice() {
  dialog.value?.showModal()
}
onMounted(() => {
  if (document.readyState === 'complete') showNotice()
  else window.addEventListener('load', showNotice, { once: true })
})
onBeforeUnmount(() => window.removeEventListener('load', showNotice))
</script>

<template>
  <dialog ref="dialog" class="guest-notice" aria-labelledby="guest-notice-title" aria-describedby="guest-notice-description">
    <h2 id="guest-notice-title">当前是游客模式</h2>
    <p id="guest-notice-description">你可以浏览网站内容。多项功能仅供只读，写作、编辑和发起问答等操作需要注册。</p>
    <p>如需注册，请联系作者 QQ <strong>31604332444</strong> 申请注册邀请码。</p>
    <form method="dialog"><button autofocus>继续浏览</button></form>
  </dialog>
</template>

<style scoped>
.guest-notice { width: min(25rem, calc(100% - 2rem)); box-sizing: border-box; margin: auto; padding: 1.6rem; color: #303c32; background: #faf8f1; border: 1px solid #c9cbbf; border-radius: 14px; }
.guest-notice::backdrop { background: rgb(35 42 35 / 40%); }
.guest-notice h2 { margin: 0 0 .8rem; font-size: 1.3rem; }
.guest-notice p { margin: .65rem 0; line-height: 1.65; }
.guest-notice strong { user-select: all; }
.guest-notice form { margin-top: 1rem; text-align: right; }
.guest-notice button { border: 0; border-radius: 6px; padding: .6rem 1rem; background: #42563f; color: white; cursor: pointer; }
</style>
