<template>
  <div class="page">
    <el-card>
      <el-empty :description="`「${route.meta?.title}」在后续里程碑实现`" />
    </el-card>
  </div>
</template>

<script setup>
import { useRoute } from 'vue-router'

const route = useRoute()
</script>
