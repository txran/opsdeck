<template>
  <div class="page" v-loading="loading">
    <el-card class="head-card">
      <div class="head">
        <div>
          <div class="title">
            {{ service.serviceName }}
            <span class="code mono">{{ service.serviceCode }}</span>
          </div>
          <div class="meta">
            <span>默认端口：{{ service.defaultPort || '-' }}</span>
            <span>版本：{{ versions.length }}</span>
            <span>实例：{{ instances.length }}</span>
            <span>创建时间：{{ service.createTime }}</span>
          </div>
        </div>
        <div class="actions">
          <el-button :icon="Back" @click="$router.push('/apps')">返回列表</el-button>
          <el-button type="primary" @click="$router.push(`/apps/${serviceId}/deploy`)">新建部署</el-button>
        </div>
      </div>

      <el-descriptions :column="2" border size="small" class="config">
        <el-descriptions-item label="启动命令模板">
          <span class="mono small">{{ service.startCmdTemplate || defaultCmd }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="JVM 参数">
          <span class="mono small">{{ service.defaultJvmArgs || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="程序参数">
          <span class="mono small">{{ service.defaultProgArgs || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="环境变量">
          <span class="mono small">{{ service.envJson || '-' }}</span>
        </el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-card class="body-card">
      <el-tabs v-model="tab">
        <el-tab-pane name="instances">
          <template #label>实例（{{ instances.length }}）</template>
          <div class="toolbar">
            <span class="muted">
              一个服务可以部署到多台服务器、多个端口，每个组合就是一个实例；启停、日志、回滚都作用于单个实例。
            </span>
            <div class="grow" />
            <el-button
              v-if="!instances.length"
              type="primary"
              @click="$router.push(`/apps/${serviceId}/deploy`)"
            >
              部署第一个实例
            </el-button>
          </div>
          <InstanceTable :rows="instances" show-service @changed="loadInstances" />
        </el-tab-pane>

        <el-tab-pane name="versions">
          <template #label>版本库（{{ versions.length }}）</template>
          <div class="toolbar">
            <el-button type="primary" :icon="Upload" @click="uploadVisible = true">上传 jar</el-button>
            <span class="muted">小版本号由平台分配；同一版本可上传多份，部署时按 #号 明确选择。</span>
          </div>
          <el-table :data="versions" border stripe size="small">
            <el-table-column label="版本" width="130">
              <template #default="{ row }"><span class="mono strong">{{ row.displayVersion || `${row.versionNo}#${row.buildNo}` }}</span></template>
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
            <el-table-column prop="changeNote" label="变更说明" min-width="160" show-overflow-tooltip />
            <el-table-column label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="row.enabled ? 'success' : 'info'" disable-transitions>
                  {{ row.enabled ? '启用' : '禁用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="uploadTime" label="上传时间" width="170" />
            <el-table-column label="操作" width="280" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="$router.push(`/apps/${serviceId}/deploy?versionId=${row.id}`)">部署</el-button>
                <el-button link type="primary" @click="toggle(row)">{{ row.enabled ? '禁用' : '启用' }}</el-button>
                <a class="link" :href="versionDownloadUrl(row.id)">下载</a>
                <el-button v-if="!row.enabled" link type="warning" @click="clean(row)">清理文件</el-button>
                <el-button link type="danger" @click="removeVersionRow(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane name="deployTasks">
          <template #label>部署任务</template>
          <DeployTaskTable :service-id="serviceId" />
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
            <el-table-column label="版本" width="130">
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
          <el-input v-model="uploadForm.versionNo" placeholder="1.0.0" maxlength="64" class="mono" />
        </el-form-item>
        <el-form-item label="jar 文件" required>
          <input ref="fileInput" type="file" accept=".jar" @change="onFileChange" />
        </el-form-item>
        <el-form-item label="变更说明">
          <el-input v-model="uploadForm.changeNote" type="textarea" :rows="2" maxlength="1000" />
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
import DeployTaskTable from '../deploy/DeployTaskTable.vue'
import { getService, listReleases } from '../../api/service'
import {
  cleanVersionFile,
  listVersions,
  removeVersion,
  setVersionEnabled,
  uploadVersion,
  versionDownloadUrl
} from '../../api/version'
import { pageInstances } from '../../api/instance'

const route = useRoute()
const serviceId = route.params.id

const defaultCmd = '{jdk}/bin/java {jvm} -jar {jar} --server.port={port} {args}'

const loading = ref(false)
const VALID_TABS = ['instances', 'versions', 'deployTasks', 'releases']
const tab = ref(VALID_TABS.includes(route.query.tab) ? route.query.tab : 'instances')
const service = ref({})
const versions = ref([])
const instances = ref([])
const releases = ref([])

const uploadVisible = ref(false)
const uploading = ref(false)
const progress = ref(0)
const uploadForm = reactive({ versionNo: '', changeNote: '' })
const fileInput = ref()

const ACTION_LABEL = { DEPLOY: '部署', ROLLBACK: '回滚', START: '启动', STOP: '停止', ADOPT: '纳管', RESTART: '重启' }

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
  return hit ? (hit.displayVersion || `${hit.versionNo}#${hit.buildNo}`) : '-'
}

function portOf(instanceId) {
  const hit = instances.value.find((i) => String(i.id) === String(instanceId))
  return hit ? hit.port : '-'
}

async function load() {
  loading.value = true
  try {
    const [detail, versionList, releasePage] = await Promise.all([
      getService(serviceId),
      listVersions(serviceId),
      listReleases(serviceId, { pageNum: 1, pageSize: 200 })
    ])
    service.value = detail || {}
    versions.value = versionList || []
    releases.value = (releasePage && releasePage.list) || []
  } finally {
    loading.value = false
  }
  loadInstances()
}

async function loadInstances() {
  const data = await pageInstances({ pageNum: 1, pageSize: 200, serviceId })
  instances.value = data.list || []
}

async function toggle(row) {
  await setVersionEnabled(row.id, !row.enabled)
  ElMessage.success(row.enabled ? '已禁用' : '已启用')
  versions.value = await listVersions(serviceId)
}

async function clean(row) {
  const ok = await ElMessageBox.confirm(
    `清理版本 ${row.displayVersion} 的物理文件？被实例引用的版本不能清理。`,
    '清理文件',
    { type: 'warning' }
  ).catch(() => false)
  if (!ok) return
  await cleanVersionFile(row.id)
  ElMessage.success('文件已清理（记录保留）')
}

async function removeVersionRow(row) {
  const ok = await ElMessageBox.confirm(
    `删除版本 ${row.displayVersion} 的记录？jar 文件不会被删除；如需释放磁盘，请先禁用版本并「清理文件」，再删除记录（记录删除后清理入口会消失）。`,
    '删除版本',
    { type: 'warning' }
  ).catch(() => false)
  if (!ok) return
  await removeVersion(row.id)
  ElMessage.success('已删除记录')
  versions.value = await listVersions(serviceId)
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
    await uploadVersion(serviceId, uploadForm.file, uploadForm.versionNo, uploadForm.changeNote, (p) => {
      progress.value = p
    })
    ElMessage.success('上传成功')
    uploadVisible.value = false
    uploadForm.versionNo = ''
    uploadForm.changeNote = ''
    uploadForm.file = null
    if (fileInput.value) fileInput.value.value = ''
    versions.value = await listVersions(serviceId)
  } finally {
    uploading.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.page {
  padding: 16px;
}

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

.strong {
  font-weight: 600;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.grow {
  flex: 1;
}

.link {
  color: #409eff;
  margin-left: 12px;
  font-size: 14px;
}
</style>
