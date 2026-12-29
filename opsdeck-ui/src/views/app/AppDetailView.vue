<template>
  <PageContainer :title="service.serviceName || '服务详情'" :description="service.serviceCode">
    <template #extra>
      <el-button :icon="Back" @click="$router.push('/apps')">返回列表</el-button>
      <el-button type="primary" @click="$router.push(`/apps/${serviceId}/deploy`)">新建部署</el-button>
    </template>

    <ContentCard title="默认启动配置" class="section" v-loading="loading">
      <el-descriptions :column="2" border size="small">
        <el-descriptions-item label="版本 / 实例">
          {{ versions.length }} 个版本 · {{ instances.length }} 个实例
        </el-descriptions-item>
        <el-descriptions-item label="创建时间">
          <span class="mono">{{ service.createTime || '-' }}</span>
        </el-descriptions-item>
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
    </ContentCard>

    <ContentCard class="section">
      <el-tabs v-model="tab">
        <el-tab-pane name="instances">
          <template #label>实例（{{ instances.length }}）</template>
          <div class="tab-note">
            <span class="muted">
              一个服务可以部署到多台服务器、多个端口，每个组合就是一个实例；启停、日志、回滚都作用于单个实例。
            </span>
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
          <div class="tab-note">
            <el-button type="primary" :icon="Upload" @click="openUpload">上传 jar</el-button>
            <span class="muted">小版本号由平台分配；同一版本可上传多份，部署时按 #号 明确选择。</span>
          </div>
          <el-table :data="versions">
            <el-table-column label="版本" width="130">
              <template #default="{ row }">
                <span class="mono strong">{{ row.displayVersion || `${row.versionNo}#${row.buildNo}` }}</span>
              </template>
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
                <StatusTag :map="ENABLE_STATUS" :value="row.enabled ? 'ENABLED' : 'DISABLED'" />
              </template>
            </el-table-column>
            <el-table-column prop="uploadTime" label="上传时间" width="170" class-name="od-mono-col" />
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
          <el-table :data="releases">
            <el-table-column prop="createTime" label="时间" width="170" class-name="od-mono-col" />
            <el-table-column label="动作" width="110">
              <template #default="{ row }">
                <StatusTag :map="RELEASE_ACTION" :value="row.actionType" />
              </template>
            </el-table-column>
            <el-table-column label="结果" width="90">
              <template #default="{ row }">
                <StatusTag :map="RELEASE_RESULT" :value="row.result" />
              </template>
            </el-table-column>
            <el-table-column label="版本" width="130">
              <template #default="{ row }"><span class="mono">{{ versionNoOf(row.versionId) }}</span></template>
            </el-table-column>
            <el-table-column label="实例端口" width="100">
              <template #default="{ row }"><span class="mono">{{ portOf(row.instanceId) }}</span></template>
            </el-table-column>
            <el-table-column prop="failReason" label="失败原因" min-width="240" show-overflow-tooltip>
              <template #default="{ row }">{{ row.failReason || '-' }}</template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </ContentCard>

    <FormDialog v-model="uploadVisible" title="上传 jar" :width="520" :submit="doUpload">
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
      <el-progress v-if="progress > 0" :percentage="progress" />
    </FormDialog>
  </PageContainer>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Back, Upload } from '@element-plus/icons-vue'
import PageContainer from '../../components/PageContainer.vue'
import ContentCard from '../../components/ContentCard.vue'
import FormDialog from '../../components/FormDialog.vue'
import StatusTag from '../../components/StatusTag.vue'
import InstanceTable from '../instance/InstanceTable.vue'
import DeployTaskTable from '../deploy/DeployTaskTable.vue'
import { ENABLE_STATUS, RELEASE_ACTION, RELEASE_RESULT } from '../../constants/status'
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
const progress = ref(0)
const uploadForm = reactive({ versionNo: '', changeNote: '' })
const fileInput = ref()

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

function openUpload() {
  uploadForm.versionNo = ''
  uploadForm.changeNote = ''
  uploadForm.file = null
  progress.value = 0
  uploadVisible.value = true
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
    throw new Error('缺少版本号')
  }
  if (!uploadForm.file) {
    ElMessage.warning('请选择 jar 文件')
    throw new Error('缺少文件')
  }
  progress.value = 0
  await uploadVersion(serviceId, uploadForm.file, uploadForm.versionNo, uploadForm.changeNote, (p) => {
    progress.value = p
  })
  ElMessage.success('上传成功')
  uploadForm.versionNo = ''
  uploadForm.changeNote = ''
  uploadForm.file = null
  if (fileInput.value) fileInput.value.value = ''
  progress.value = 0
  versions.value = await listVersions(serviceId)
}

onMounted(load)
</script>

<style scoped>
.section {
  margin-bottom: var(--od-space-4);
}

.tab-note {
  display: flex;
  align-items: center;
  gap: var(--od-space-2);
  margin-bottom: var(--od-space-3);
}

.muted {
  color: var(--od-text-secondary);
  font-size: 12px;
}

.strong {
  font-weight: 600;
}

.link {
  margin-left: var(--od-space-3);
  color: var(--od-color-primary);
  font-size: 14px;
  text-decoration: none;
}

.small {
  font-size: 12px;
}
</style>
