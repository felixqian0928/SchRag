<template>
  <div class="page" v-if="activity">
    <div class="page-header">
      <div>
        <h2 class="page-title">{{ activity.title }}</h2>
        <div class="page-subtitle">
          {{ activity.startTime || '时间待定' }} · {{ activity.location || '地点待定' }} · 创建人 {{ activity.creatorName }}
          <el-tag size="small" :type="activity.status === 'ARCHIVED' ? 'info' : 'success'" style="margin-left: 8px">
            {{ activity.status === 'ARCHIVED' ? '已归档' : '进行中' }}
          </el-tag>
        </div>
      </div>
      <div class="flex-gap">
        <el-button @click="router.push('/library')">素材库</el-button>
        <el-button v-if="store.canManage" @click="router.push(`/articles?activityId=${activity.id}`)">宣传稿</el-button>
        <el-button v-if="store.canManage && activity.status !== 'ARCHIVED'" type="warning" plain @click="archive">
          归档活动
        </el-button>
      </div>
    </div>

    <div v-reveal class="card-block overview-card">
      <p class="overview-desc">{{ activity.description || '暂无活动简介。可以在编辑活动时补充活动背景、环节与宣传要求。' }}</p>
      <div class="overview-grid">
        <div class="overview-item">
          <span>工作节点</span>
          <b>{{ activity.nodeCount }} <i>个</i></b>
        </div>
        <div class="overview-item">
          <span>已入库素材</span>
          <b>{{ activity.materialCount }} <i>份</i></b>
        </div>
        <div class="overview-item">
          <span>宣传稿</span>
          <b>{{ activity.articleCount }} <i>篇</i></b>
        </div>
        <div class="overview-item" :class="{ 'has-todo': activity.pendingCount > 0 }">
          <span>待审批</span>
          <b>{{ activity.pendingCount }} <i>项</i></b>
        </div>
      </div>
    </div>

    <div v-reveal="40" class="card-block">
      <div class="section-head">
        <div class="section-title">工作节点派工</div>
        <el-button v-if="store.canManage && activity.status !== 'ARCHIVED'" type="primary" size="small" @click="openNodeDialog()">
          新增节点
        </el-button>
      </div>
      <el-table :data="nodes" empty-text="还没有工作节点，先创建节点并指派学生">

        <el-table-column prop="name" label="节点名称" min-width="140" />
        <el-table-column label="类型" width="110">
          <template #default="{ row }">{{ nodeTypeText[row.type] || row.type }}</template>
        </el-table-column>
        <el-table-column label="工作时间" width="230">
          <template #default="{ row }">
            <span v-if="row.startTime || row.endTime" class="muted">
              {{ shortTime(row.startTime) }} ~ {{ shortTime(row.endTime) }}
            </span>
            <span v-else class="muted">未设置</span>
          </template>
        </el-table-column>
        <el-table-column label="工作队伍" min-width="200">
          <template #default="{ row }">
            <div class="team-list" style="cursor: pointer" @click="openTeam(row)">
              <el-tooltip v-for="(worker, index) in row.workers" :key="worker.userId"
                :content="`${worker.realName}${index === 0 ? '（主负责人）' : ''}${worker.forceAssigned ? ' · 时间冲突下指派' : ''}`">
                <el-avatar :size="26" :src="avatarUrl(worker.userId, worker.avatarPath)" class="team-avatar">
                  {{ worker.realName?.slice(0, 1) }}
                </el-avatar>
              </el-tooltip>
              <span v-if="!row.workers?.length" class="muted">未指派</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="nodeStatusType[row.status] as any">{{ nodeStatusText[row.status] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="materialCount" label="已提素材" width="90" />
        <el-table-column label="操作" width="300" align="right">
          <template #default="{ row }">
            <div class="ops-cell">

            <el-button v-if="store.canManage && activity && activity.status !== 'ARCHIVED'" text type="success"
              size="small" @click="openPlan(row)">选择工作者</el-button>
            <el-button v-if="store.canManage && activity && activity.status !== 'ARCHIVED'" text type="primary"
              size="small" @click="openNodeDialog(row)">编辑</el-button>
            <el-button v-if="canUpdate(row)" text size="small" @click="advance(row)">推进状态</el-button>
            <el-tooltip v-if="store.canManage && row.materialCount > 0"
              content="该节点下已有素材，节点不能删除，可改为编辑或不派工" placement="top">
              <span><el-button text type="danger" size="small" disabled>删除</el-button></span>
            </el-tooltip>
            <el-button v-else-if="store.canManage" text type="danger" size="small"
              @click="removeNode(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div v-reveal="60" class="card-block">
      <div class="section-head">
        <div class="section-title">已入库素材</div>
        <span class="muted">未审批的素材在「我的提交」和「审批中心」里</span>
      </div>
      <el-table :data="materials" empty-text="暂无已入库素材">
        <el-table-column prop="title" label="素材" min-width="180">
          <template #default="{ row }">
            <span v-if="row.status === 'DELETED'" class="deleted-title" :title="'已被删除：' + row.title">{{ row.title }}</span>
            <el-link v-else type="primary" @click="openPreview(row)">{{ row.title }}</el-link>
          </template>
        </el-table-column>
        <el-table-column prop="nodeName" label="节点" width="140" />
        <el-table-column label="类型" width="90">
          <template #default="{ row }">{{ fileTypeText[row.fileType] }}</template>
        </el-table-column>
        <el-table-column prop="uploaderName" label="上传人" width="120" />
        <el-table-column label="标签" min-width="200">
          <template #default="{ row }">
            <div class="tag-list">
              <el-tag v-for="tag in row.tags" :key="tag.name" size="small"
                :type="tag.source === 'AI' ? 'success' : 'info'">{{ tag.name }}</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="提交时间" width="170" />
        <el-table-column v-if="store.canManage" label="操作" width="90">
          <template #default="{ row }">
            <el-button v-if="row.status === 'APPROVED'" text type="danger" size="small"
              @click="deleteMaterial(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div v-reveal="80" class="card-block">
      <div class="section-head">
        <div class="section-title">宣传稿</div>
        <el-link type="primary" @click="router.push(`/articles?activityId=${activity.id}`)">查看全部</el-link>
      </div>
      <el-table :data="articles" empty-text="暂无宣传稿">
        <el-table-column prop="title" label="标题" min-width="200" />
        <el-table-column prop="authorName" label="撰写人" width="130" />
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="articleStatusType[row.status] as any">{{ articleStatusText[row.status] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="currentVersion" label="版本" width="80" />
        <el-table-column prop="updatedAt" label="更新时间" width="170" />
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="router.push(`/articles/${row.id}/edit`)">查看/编辑</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog append-to-body v-model="nodeDialog" :title="editingNodeId ? '编辑工作节点' : '新增工作节点'" width="560px">
      <el-form :model="nodeForm" label-width="100px">
        <el-form-item label="节点名称" required>
          <el-input v-model="nodeForm.name" placeholder="例如：现场实拍" />
        </el-form-item>
        <el-form-item label="节点类型" required>
          <el-select v-model="nodeForm.type" placeholder="请选择节点类型" style="width: 100%">
            <el-option v-for="(label, value) in nodeTypeText" :key="value" :label="label" :value="value" />
          </el-select>
        </el-form-item>
        <el-form-item label="工作时间">
          <el-date-picker v-model="nodeForm.range" type="datetimerange" range-separator="至"
            start-placeholder="开始时间" end-placeholder="结束时间" value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 100%" />
        </el-form-item>
        <el-form-item label="主负责人" required>
          <el-select v-model="nodeForm.assigneeId" filterable style="width: 100%" placeholder="选择主负责人">
            <el-option v-for="member in members" :key="member.userId" :label="member.realName" :value="member.userId">
              <span>{{ member.realName }}</span>
              <span class="muted" style="margin-left: 8px">{{ member.tags.slice(0, 2).join(' / ') }}</span>
            </el-option>
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="nodeForm.remark" type="textarea" :rows="2" placeholder="交付要求、所需技能等" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="nodeDialog = false">取消</el-button>
        <el-button type="primary" :loading="nodeSaving" @click="saveNode">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog append-to-body v-model="planDialog" title="选择工作者" width="860px" top="6vh">
      <div v-if="activeNode" class="plan-head">
        <div>
          <b>{{ activeNode.name }}</b>
          <span class="muted" style="margin-left: 8px">{{ nodeTypeText[activeNode.type] }}</span>
        </div>
        <div class="flex-gap">
          <span class="muted">检查时间段</span>
          <el-date-picker v-model="planRange" type="datetimerange" range-separator="至"
            start-placeholder="开始时间" end-placeholder="结束时间" value-format="YYYY-MM-DD HH:mm:ss"
            style="width: 380px" @change="loadPlan" />
          <el-button size="small" @click="loadPlan">刷新</el-button>
        </div>
      </div>

      <div v-loading="planLoading">
        <el-alert v-if="plan" :title="plan.aiGenerated ? 'AI 分析（仅供参考，最终由你确认）' : '本地规则分析'"
          :type="plan.aiGenerated ? 'success' : 'info'" :closable="false" show-icon style="margin-bottom: 12px">
          <div style="line-height: 1.8">
            <div><b>任务理解：</b>{{ plan.analysis }}</div>
            <div v-if="plan.keyPoints?.length"><b>人选要点：</b>{{ plan.keyPoints.join('；') }}</div>
            <div v-if="plan.requiredSkills?.length">
              <b>需要技能：</b>
              <el-tag v-for="skill in plan.requiredSkills" :key="skill" size="small" style="margin-right: 6px">
                {{ skill }}
              </el-tag>
            </div>
            <div class="muted" style="margin-top: 4px">{{ plan.notice }}</div>
          </div>
        </el-alert>

        <div v-for="group in groups" :key="group.key" class="candidate-group">
          <div class="group-title">
            <span class="dot" :style="{ background: group.color }"></span>
            <b>{{ group.title }}</b>
            <span class="muted">（{{ group.candidates.length }} 人）</span>
          </div>
          <div v-if="group.candidates.length === 0" class="muted" style="padding: 6px 0 12px 16px">暂无</div>
          <div v-for="candidate in group.candidates" :key="candidate.userId" class="candidate-row">
            <el-avatar :size="34" :src="avatarUrl(candidate.userId, candidate.avatarPath)">{{ candidate.realName?.slice(0, 1) }}</el-avatar>
            <div class="candidate-main">
              <div>
                <b>{{ candidate.realName }}</b>
                <el-tag v-if="candidate.recommended" size="small" type="success" effect="dark"
                  style="margin-left: 6px">AI 推荐</el-tag>
                <el-tag size="small" :type="availabilityType[candidate.availability] as any" style="margin-left: 6px">
                  {{ candidate.availabilityText }}
                </el-tag>
                <span class="muted" style="margin-left: 8px">匹配度 {{ candidate.matchScore }}</span>
              </div>
              <div class="tag-list" style="margin: 4px 0">
                <el-tag v-for="tag in candidate.tags" :key="tag" size="small" effect="plain">{{ tag }}</el-tag>
                <span v-if="!candidate.tags?.length" class="muted">未填写档案</span>
              </div>
              <div class="muted" style="font-size: 12px">
                {{ candidate.aiComment }}
                <template v-if="candidate.conflictNodes?.length">
                  · 该时间段已有：{{ candidate.conflictNodes.join('、') }}
                </template>
              </div>
            </div>
            <el-tag v-if="candidate.assigned" size="small" type="info" effect="plain">已指派</el-tag>
            <el-button v-else size="small" :type="candidate.availability === 'BUSY' ? 'warning' : 'primary'"
              plain @click="assign(candidate)">指派</el-button>
          </div>
        </div>
      </div>

      <template #footer>
        <div class="flex-between" style="width: 100%">
          <span class="muted">忙碌的学生仍可指派，但会先弹窗确认；被驳回/已完成的任务不占用可用时间</span>
          <el-button @click="planDialog = false">关闭</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog append-to-body v-model="teamDialog" title="工作队伍" width="520px">
      <div v-if="teamNode">
        <div class="muted" style="margin-bottom: 12px">主负责人不可直接移除，需在「编辑」里改派</div>
        <div v-for="(worker, index) in teamNode.workers" :key="worker.userId" class="candidate-row">
          <el-avatar :size="32" :src="avatarUrl(worker.userId, worker.avatarPath)">{{ worker.realName?.slice(0, 1) }}</el-avatar>
          <div class="candidate-main">
            <div>
              {{ worker.realName }}
              <el-tag v-if="index === 0" size="small" type="warning">主负责人</el-tag>
              <el-tag v-if="worker.forceAssigned" size="small" type="danger" effect="plain">冲突指派</el-tag>
            </div>
            <div class="muted" style="font-size: 12px">加入时间：{{ worker.assignedAt }}</div>
          </div>
          <el-button v-if="index > 0" size="small" text type="danger"
            @click="removeWorker(worker.userId)">移除</el-button>
        </div>
      </div>
    </el-dialog>

    <FilePreview v-model="previewVisible" :material="previewMaterial" />
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { activityApi, materialApi, nodeApi, profileApi } from '../api'
import { avatarUrl } from '../api/http'
import type {
  ActivityVO, ArticleVO, AssignmentPlanVO, CandidateVO, MaterialVO, MemberProfileVO, NodeVO
} from '../api/types'
import {
  articleStatusText, articleStatusType, availabilityType, fileTypeText, nodeStatusText, nodeStatusType,
  nodeTypeText
} from '../utils/labels'
import { useUserStore } from '../store/user'
import FilePreview from '../components/FilePreview.vue'

const route = useRoute()
const router = useRouter()
const store = useUserStore()

const activityId = computed(() => Number(route.params.id))
const activity = ref<ActivityVO | null>(null)
const nodes = ref<NodeVO[]>([])
const materials = ref<MaterialVO[]>([])
const articles = ref<ArticleVO[]>([])
const members = ref<MemberProfileVO[]>([])

const nodeDialog = ref(false)
const nodeSaving = ref(false)
const editingNodeId = ref<number | null>(null)
const nodeForm = reactive({
  name: '',
  type: '',
  assigneeId: undefined as number | undefined,
  range: [] as string[],
  remark: ''
})

const planDialog = ref(false)
const planLoading = ref(false)
const plan = ref<AssignmentPlanVO | null>(null)
const activeNode = ref<NodeVO | null>(null)
const planRange = ref<string[]>([])

const teamDialog = ref(false)
const teamNode = ref<NodeVO | null>(null)

const previewVisible = ref(false)
const previewMaterial = ref<MaterialVO | null>(null)

const groups = computed(() => {
  const candidates = plan.value?.candidates || []
  const idle = candidates.filter((c) => c.availability === 'IDLE')
  const recommended = idle.filter((c) => c.recommended)
  const others = idle.filter((c) => !c.recommended)
  return [
    { key: 'recommended', title: 'AI 推荐 · 可工作', color: '#67c23a', candidates: recommended },
    { key: 'idle', title: '可工作（空闲）', color: '#67c23a', candidates: others },
    { key: 'busy', title: '忙碌（可指派，需确认）', color: '#f56c6c',
      candidates: candidates.filter((c) => c.availability === 'BUSY') },
    { key: 'off', title: '不工作', color: '#909399', candidates: candidates.filter((c) => c.availability === 'OFF') }
  ]
})

function shortTime(value?: string) {
  if (!value) return '不限'
  return value.replace('T', ' ').slice(5, 16)
}

async function load() {
  const id = activityId.value
  const [detail, nodeList, materialList, articleList] = await Promise.all([
    activityApi.detail(id),
    activityApi.nodes(id),
    activityApi.materials(id),
    activityApi.articles(id)
  ])
  activity.value = detail
  nodes.value = nodeList
  // 已入库列表带上「已被删除」的留痕行，其余状态不展示
  materials.value = materialList.filter((item) => item.status === 'APPROVED' || item.status === 'DELETED')
  articles.value = articleList
  if (activeNode.value) {
    activeNode.value = nodeList.find((node) => node.id === activeNode.value?.id) || activeNode.value
  }
}

async function deleteMaterial(material: MaterialVO) {
  try {
    await ElMessageBox.confirm(
      `删除后该素材会从正式素材库和 AI 检索里移除，活动页保留「已被删除」记录，上传人也会收到通知。确认删除《${material.title}》？`,
      '删除素材', { type: 'warning', confirmButtonText: '确认删除', confirmButtonClass: 'el-button--danger' })
    await materialApi.remove(material.id)
    ElMessage.success('素材已删除')
    await load()
  } catch {
    // 取消
  }
}

async function loadMembers() {
  if (!store.canManage) return
  members.value = await profileApi.members()
}

function openNodeDialog(node?: NodeVO) {
  editingNodeId.value = node ? node.id : null
  nodeForm.name = node?.name || ''
  nodeForm.type = node?.type || ''
  nodeForm.assigneeId = node?.assigneeId
  nodeForm.range = node?.startTime && node?.endTime ? [node.startTime, node.endTime] : []
  nodeForm.remark = node?.remark || ''
  nodeDialog.value = true
}

async function saveNode() {
  if (!nodeForm.name.trim()) {
    ElMessage.warning('请填写节点名称')
    return
  }
  if (!nodeForm.type) {
    ElMessage.warning('请选择节点类型')
    return
  }
  if (!nodeForm.assigneeId) {
    ElMessage.warning('请选择主负责人')
    return
  }
  const payload = {
    name: nodeForm.name.trim(),
    type: nodeForm.type,
    assigneeId: nodeForm.assigneeId,
    startTime: nodeForm.range?.[0] || undefined,
    endTime: nodeForm.range?.[1] || undefined,
    remark: nodeForm.remark
  }
  nodeSaving.value = true
  try {
    if (editingNodeId.value) {
      await nodeApi.update(editingNodeId.value, payload)
      ElMessage.success('节点已更新')
    } else {
      await activityApi.createNode(activityId.value, payload)
      ElMessage.success('节点已创建，主负责人已收到通知')
    }
    nodeDialog.value = false
    await load()
  } finally {
    nodeSaving.value = false
  }
}

async function openPlan(node: NodeVO) {
  activeNode.value = node
  planRange.value = node.startTime && node.endTime ? [node.startTime, node.endTime] : []
  planDialog.value = true
  await loadPlan()
}

async function loadPlan() {
  if (!activeNode.value) return
  planLoading.value = true
  try {
    plan.value = await nodeApi.candidates(activeNode.value.id, {
      start: planRange.value?.[0] || undefined,
      end: planRange.value?.[1] || undefined
    })
  } finally {
    planLoading.value = false
  }
}

async function assign(candidate: CandidateVO) {
  if (!activeNode.value) return
  let force = false
  if (candidate.availability === 'BUSY') {
    const conflicts = candidate.conflictNodes.length ? `（${candidate.conflictNodes.join('、')}）` : ''
    try {
      await ElMessageBox.confirm(
        `该学生在对应时间段内有其他工作${conflicts}，请确认是否再指派 TA。`, '时间冲突提示',
        { type: 'warning', confirmButtonText: '仍然指派', cancelButtonText: '取消' }
      )
      force = true
    } catch {
      return
    }
  }
  try {
    await nodeApi.addWorker(activeNode.value.id, {
      userId: candidate.userId,
      force,
      startTime: planRange.value?.[0] || undefined,
      endTime: planRange.value?.[1] || undefined
    })
    ElMessage.success(`已把 ${candidate.realName} 加入工作队伍`)
    await Promise.all([loadPlan(), load()])
  } catch {
    // 统一提示
  }
}

function openTeam(node: NodeVO) {
  teamNode.value = node
  teamDialog.value = true
}

async function removeWorker(userId: number) {
  if (!teamNode.value) return
  await nodeApi.removeWorker(teamNode.value.id, userId)
  ElMessage.success('已移出工作队伍')
  teamDialog.value = false
  await load()
}

function canUpdate(_node: NodeVO) {
  return store.canManage
}

async function advance(node: NodeVO) {
  const next = node.status === 'ASSIGNED' ? 'IN_PROGRESS' : 'DONE'
  await nodeApi.updateStatus(node.id, next)
  ElMessage.success('节点状态已更新')
  await load()
}

async function removeNode(node: NodeVO) {
  try {
    await ElMessageBox.confirm(`确定删除节点「${node.name}」？`, '删除节点', { type: 'warning' })
    await nodeApi.remove(node.id)
    ElMessage.success('已删除')
    await load()
  } catch {
    // 取消
  }
}

function openPreview(material: MaterialVO) {
  previewMaterial.value = material
  previewVisible.value = true
}

async function archive() {
  if (!activity.value) return
  try {
    await ElMessageBox.confirm('归档后该活动不能再提交或审批，素材库仍可检索。确定归档？', '归档活动',
      { type: 'warning' })
    await activityApi.archive(activity.value.id)
    ElMessage.success('已归档')
    await load()
  } catch {
    // 取消或后端提示
  }
}

onMounted(async () => {
  await load()
  await loadMembers()
})
</script>

<style scoped>
.overview-card {
  padding-bottom: 16px;
}

.overview-desc {
  margin: 0 0 16px;
  font-size: 13.5px;
  line-height: 1.85;
  color: var(--ink-700);
}

.overview-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  padding-top: 16px;
  border-top: 1px dashed var(--line-1);
}

.overview-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.overview-item span {
  font-size: 12.5px;
  color: var(--ink-500);
}

.overview-item b {
  font-size: 19px;
  font-weight: 650;
  line-height: 1.2;
  letter-spacing: -0.02em;
  font-variant-numeric: tabular-nums;
  color: var(--ink-900);
}

.overview-item b i {
  font-size: 12px;
  font-style: normal;
  font-weight: 500;
  color: var(--ink-400);
}

.overview-item.has-todo b {
  color: var(--warn);
}

.ops-cell {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 2px 6px;
}

.ops-cell :deep(.el-button + .el-button) {
  margin-left: 0;
}

.team-list {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.team-avatar {
  cursor: default;
  border: 1px solid #ebeef5;
}

.deleted-title {
  color: #a8abb2;
  text-decoration: line-through;
  cursor: not-allowed;
  user-select: none;
}

.plan-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.candidate-group {
  margin-bottom: 10px;
}

.group-title {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 0;
  border-bottom: 1px solid #f0f2f5;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  display: inline-block;
}

.candidate-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 8px;
  border-bottom: 1px dashed #f0f2f5;
}

.candidate-main {
  flex: 1;
  min-width: 0;
}

.tag-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
</style>
