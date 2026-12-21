<template>
  <div class="page password-page">
    <el-card>
      <template #header>
        <div>
          <div class="title">修改密码</div>
          <div class="muted">首次登录或管理员重置后必须修改密码。</div>
        </div>
      </template>
      <el-form label-width="120px" class="form">
        <el-form-item label="旧密码">
          <el-input v-model="form.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="form.newPassword" type="password" show-password />
          <div class="muted small">至少 10 位，包含大小写字母、数字、特殊字符中的至少 3 类。</div>
        </el-form-item>
        <el-form-item label="确认新密码">
          <el-input v-model="form.confirm" type="password" show-password />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
          <el-button @click="$router.push('/dashboard')">返回看板</el-button>
        </el-form-item>
      </el-form>
    </el-card>
  </div>
</template>

<script setup>
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { changePassword } from '../../api/auth'
import { useAuthStore } from '../../store/auth'
import { encryptPassword } from '../../utils/crypto'

const router = useRouter()
const auth = useAuthStore()
const saving = ref(false)
const form = reactive({ oldPassword: '', newPassword: '', confirm: '' })

async function submit() {
  if (!form.oldPassword || !form.newPassword) {
    ElMessage.warning('请填写旧密码和新密码')
    return
  }
  if (form.newPassword !== form.confirm) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  saving.value = true
  try {
    const [oldPasswordCipher, newPasswordCipher] = await Promise.all([
      encryptPassword(form.oldPassword),
      encryptPassword(form.newPassword)
    ])
    await changePassword({ oldPasswordCipher, newPasswordCipher })
    await auth.fetchMe()
    ElMessage.success('密码已修改')
    router.replace('/dashboard')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.password-page {
  max-width: 720px;
}

.title {
  font-size: 16px;
  font-weight: 600;
}

.muted {
  color: #909399;
  font-size: 12px;
  margin-top: 4px;
}

.small {
  font-size: 12px;
}
</style>