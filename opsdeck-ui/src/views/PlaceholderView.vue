<template>
  <PageContainer>
    <ContentCard>
      <el-empty :description="`「${route.meta?.title}」在后续里程碑实现`" />
    </ContentCard>
  </PageContainer>
</template>

<script setup>
import { useRoute } from 'vue-router'
import PageContainer from '../components/PageContainer.vue'
import ContentCard from '../components/ContentCard.vue'

const route = useRoute()
</script>
