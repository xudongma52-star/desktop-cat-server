<script setup lang="ts">
const emit = defineEmits<{ ready: [] }>()
</script>

<template>
  <img class="corner-brand-mark" src="/binggan-cartoon.png" alt="" width="192" height="192"
    @load="emit('ready')" @error="emit('ready')" />
</template>
