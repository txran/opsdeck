<template>
  <PageContainer title="无权限">
    <ContentCard>
      <el-result icon="warning" title="无权限访问" sub-title="当前账号没有这个页面的权限，请联系超级管理员。">
        <template #extra>
          <el-button type="primary" @click="$router.replace('/dashboard')">返回看板</el-button>
        </template>
      </el-result>
    </ContentCard>
  </PageContainer>
</template>

<script setup>
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
</script>
