<template>
  <div class="page" v-loading="loading">
    <el-card class="head-card">
      <div class="head">
        <div>
          <div class="title">
            {{ app.appName }}
            <span class="code mono">{{ app.appCode }}</span>
          </div>
          <div class="meta">
            <span>分组：{{ app.groupName || '-' }}</span>
            <span>默认端口：{{ app.defaultPort || '-' }}</span>
            <span>创建时间：{{ app.createTime }}</span>
          </div>
          <div class="desc">{{ app.description || '暂无描述' }}</div>
        </div>
        <div class="actions">
          <el-button :icon="Back" @click="$router.push('/apps')">返回列表</el-button>
          <el-button type="primary" @click="$router.push({ path: '/deploy-tasks', query: { appId: appId, create: '1' } })">
            新建部署
          </el-button>
        </div>
      </div>

      <el-descriptions :column="2" border size="small" class="config">
        <el-descriptions-item label="启动命令模板">
          <span class="mono small">{{ app.startCmdTemplate || defaultCmd }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="JVM 参数">
          <span class="mono small">{{ app.defaultJvmArgs || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="程序参数">
          <span class="mono small">{{ app.defaultProgArgs || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="环境变量">
          <span class="mono small">{{ app.envJson || '-' }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-card class="body-card">
      <el-tabs v-model="tab">
        <el-tab-pane name="instances">
          <template #label>实例（{{ instances.length }}）</template>
          <div class="toolbar">
            <span class="muted">
              一个服务可以部署到多台服务器、多个端口，每个组合就是一个实例；下面的启停、日志、回滚都作用于单个实例。
            </span>
            <div class="grow" />
            <el-button
              v-if="!instances.length"
              type="primary"
              @click="$router.push({ path: '/deploy-tasks', query: { appId: appId, create: '1' } })"
            >
              部署第一个实例
            </el-button>
          </div>
          <InstanceTable :rows="instances" @changed="loadInstances" />
        </el-tab-pane>

        <el-tab-pane name="versions">
          <template #label>版本（{{ versions.length }}）</template>
          <div class="toolbar">
            <el-button type="primary" :icon="Upload" @click="uploadVisible = true">上传 jar</el-button>
            <span class="muted">jar 在服务级统一维护，部署时选版本；禁用后不能再用于新部署，不影响已运行实例。</span>
          </div>
          <el-table :data="versions" border stripe size="small">
            <el-table-column prop="versionNo" label="版本号" width="120">
              <template #default="{ row }"><span class="mono">{{ row.versionNo }}</span></template>
            </el-table-column>
            <el-table-column prop="fileName" label="文件名" min-width="200" show-overflow-tooltip />
            <el-table-column label="大小" width="100">
              <template #default="{ row }">{{ humanSize(row.fileSize) }}</template>
            </el-table-column>
            <el-table-column label="MD5" width="150">
              <template #default="{ row }">
                <el-tooltip :content="row.fileMd5 || '-'" placement="top">
                  <span class="mono">{{ (row.fileMd5 || '').slice(0, 10) }}</span>
                </el-tooltip>
              </template>
            </el-table-column>
            <el-table-column prop="changeNote" label="变更说明" min-width="180" show-overflow-tooltip />
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.enabled ? 'success' : 'info'" disable-transitions>
                  {{ row.enabled ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="uploadTime" label="上传时间" width="170" />
            <el-table-column label="操作" width="160" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="toggle(row)">{{ row.enabled ? '禁用' : '启用' }}</el-button>
                <el-button link type="danger" @click="removeVersionRow(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane name="releases">
          <template #label>发布记录</template>
          <el-table :data="releases" border stripe size="small">
            <el-table-column prop="createTime" label="时间" width="170" />
            <el-table-column label="动作" width="110">
              <template #default="{ row }">
                <el-tag :type="actionTag(row.actionType)" disable-transitions>{{ actionLabel(row.actionType) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="结果" width="90">
              <template #default="{ row }">
                <el-tag :type="row.result === 'SUCCESS' ? 'success' : 'danger'" disable-transitions>
                  {{ row.result === 'SUCCESS' ? '成功' : '失败' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="版本" width="110">
              <template #default="{ row }">{{ versionNoOf(row.versionId) }}</template>
            </el-table-column>
            <el-table-column label="实例端口" width="100">
              <template #default="{ row }">{{ portOf(row.instanceId) }}</template>
            </el-table-column>
            <el-table-column prop="failReason" label="失败原因" min-width="240" show-overflow-tooltip>
              <template #default="{ row }">{{ row.failReason || '-' }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <el-dialog v-model="uploadVisible" title="上传 jar" width="520px" :close-on-click-modal="false">
      <el-form label-width="90px">
        <el-form-item label="版本号" required>
          <el-input v-model="uploadForm.versionNo" placeholder="1.0.0" maxlength="32" class="mono" />
        </el-form-item>
        <el-form-item label="jar 文件" required>
          <input ref="fileInput" type="file" accept=".jar" @change="onFileChange" />
        </el-form-item>
        <el-form-item label="变更说明">
          <el-input v-model="uploadForm.changeNote" type="textarea" :rows="2" maxlength="255" />
        </el-form-item>
      </el-form>
      <el-progress v-if="uploading" :percentage="progress" />
      <template #footer>
        <el-button @click="uploadVisible = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="doUpload">上传</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, Upload } from '@element-plus/icons-vue'
import InstanceTable from '../instance/InstanceTable.vue'
import { getService, listReleases } from '../../api/service'
import { listVersions, removeVersion, setVersionEnabled, uploadVersion } from '../../api/version'
import { pageInstances } from '../../api/instance'

const route = useRoute()
const appId = route.params.id

const defaultCmd = '{jdk}/bin/java {jvm} -jar {jar} --server.port={port} {args}'

const loading = ref(false)
// 默认停在实例：用户点进服务，最想先看到的是「这个服务现在跑在哪」
const VALID_TABS = ['instances', 'versions', 'releases']
const tab = ref(VALID_TABS.includes(route.query.tab) ? route.query.tab : 'instances')
const app = ref({})
const versions = ref([])
const instances = ref([])
const releases = ref([])

const uploadVisible = ref(false)
const uploading = ref(false)
const progress = ref(0)
const uploadForm = reactive({ versionNo: '', changeNote: '' })
const fileInput = ref()

const ACTION_LABEL = { DEPLOY: '部署', ROLLBACK: '回滚', START: '启动', STOP: '停止' }

function actionLabel(type) {
  return ACTION_LABEL[type] || type
}

function actionTag(type) {
  if (type === 'ROLLBACK') return 'warning'
  if (type === 'STOP') return 'info'
  return 'primary'
}

function humanSize(bytes) {
  if (!bytes) return '-'
  if (bytes < 1024 * 1024) return `${Math.round(bytes / 1024)}KB`
  return `${(bytes / 1024 / 1024).toFixed(1)}MB`
}

function versionNoOf(versionId) {
  const hit = versions.value.find((v) => String(v.id) === String(versionId))
  return hit ? hit.versionNo : '-'
}

function portOf(instanceId) {
  const hit = instances.value.find((i) => String(i.id) === String(instanceId))
  return hit ? hit.port : '-'
}

async function load() {
  loading.value = true
  try {
    const [detail, versionList, releaseList] = await Promise.all([
      getService(appId),
      listVersions(appId),
      listReleases(appId)
    ])
    app.value = detail || {}
    versions.value = versionList || []
    releases.value = releaseList || []
  } finally {
    loading.value = false
  }
  loadInstances()
}

async function loadInstances() {
  const data = await pageInstances({ pageNum: 1, pageSize: 200, appId })
  instances.value = data.list || []
}

async function toggle(row) {
  await setVersionEnabled(appId, row.id, !row.enabled)
  ElMessage.success(row.enabled ? '已禁用' : '已启用')
  versions.value = await listVersions(appId)
}

async function removeVersionRow(row) {
  const ok = await ElMessageBox.confirm(`删除版本 ${row.versionNo}？平台上的 jar 会一并删除。`, '删除确认', {
    type: 'warning'
  }).catch(() => false)
  if (!ok) return
  await removeVersion(appId, row.id)
  ElMessage.success('已删除')
  versions.value = await listVersions(appId)
}

function onFileChange(event) {
  const file = event.target.files?.[0]
  if (file) {
    uploadForm.file = file
    if (!uploadForm.versionNo) {
      uploadForm.versionNo = file.name.replace(/\.jar$/i, '').split('-').pop()
    }
  }
}

async function doUpload() {
  if (!uploadForm.versionNo) {
    ElMessage.warning('请填写版本号')
    return
  }
  if (!uploadForm.file) {
    ElMessage.warning('请选择 jar 文件')
    return
  }
  uploading.value = true
  progress.value = 0
  try {
    await uploadVersion(appId, uploadForm.file, uploadForm.versionNo, uploadForm.changeNote, (p) => {
      progress.value = p
    })
    ElMessage.success('上传成功')
    uploadVisible.value = false
    uploadForm.versionNo = ''
    uploadForm.changeNote = ''
    uploadForm.file = null
    if (fileInput.value) fileInput.value.value = ''
    versions.value = await listVersions(appId)
  } finally {
    uploading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.head-card {
  margin-bottom: 12px;
}

.head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
}

.title {
  font-size: 18px;
  font-weight: 600;
}

.code {
  margin-left: 8px;
  font-size: 13px;
  color: #909399;
  font-weight: 400;
}

.meta {
  margin-top: 6px;
  color: #606266;
  font-size: 13px;
  display: flex;
  gap: 20px;
}

.desc {
  margin-top: 6px;
  color: #909399;
  font-size: 13px;
}

.config {
  margin-top: 14px;
}

.small {
  font-size: 12px;
}

.muted {
  color: #909399;
  font-size: 12px;
}
</style>
