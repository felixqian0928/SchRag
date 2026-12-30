<template>
  <div class="auth-page">
    <FloatingDecor variant="auth" />
    <div class="auth-shell">
      <section class="auth-hero">
        <div class="hero-badge"><i />多模态 RAG · 校园媒体协同</div>
        <h1>一次校园活动<br />从建项到发布都在这</h1>
        <p class="hero-lead">
          活动立项、节点分工、素材识别入库、稿件撰写与审批，全流程在一个工作台里闭环，每一步都留痕可回溯。
        </p>
        <ul class="hero-points">
          <li>
            <span class="pt-ico">🗂️</span>
            <div>
              <b>活动建项与节点分工</b>
              <span>把一次活动拆成可追踪的工作节点，责任到人、进度一目了然</span>
            </div>
          </li>
          <li>
            <span class="pt-ico">🎞️</span>
            <div>
              <b>多模态素材识别</b>
              <span>图片、视频、文档自动抽帧与打标，审核通过才进入正式素材库</span>
            </div>
          </li>
          <li>
            <span class="pt-ico">✍️</span>
            <div>
              <b>稿件协同与审批留痕</b>
              <span>基于素材库检索成稿，AI 只给建议，定稿与修改都由人确认</span>
            </div>
          </li>
        </ul>
        <p class="hero-note">素材需审批通过才进正式素材库，AI 只提供建议，定稿与发布都由人确认。</p>
      </section>

      <section class="auth-card">
        <div class="auth-head">
          <div class="auth-mark">媒</div>
          <div>
            <b>校园媒体协作中心</b>
            <span>活动建项 · 素材协同 · 审批留痕</span>
          </div>
        </div>
        <div class="auth-card-head">
          <h2>{{ tab === 'login' ? '欢迎回来 👋' : '创建账号 ✨' }}</h2>
          <p>{{ tab === 'login'
            ? '使用组织账号登录，继续未完成的活动与稿件'
            : '注册只决定身份（学生 / 老师），需用邀请码申请加入组织' }}</p>
        </div>

        <el-tabs v-model="tab">
          <el-tab-pane label="登录" name="login">
            <el-form :model="loginForm" label-position="top" @submit.prevent>
              <el-form-item label="账号">
                <el-input v-model="loginForm.username" size="large" placeholder="请输入账号">
                  <template #prefix><el-icon><User /></el-icon></template>
                </el-input>
              </el-form-item>
              <el-form-item label="密码">
                <el-input
                  v-model="loginForm.password"
                  size="large"
                  type="password"
                  show-password
                  placeholder="请输入密码"
                  @keyup.enter="doLogin"
                >
                  <template #prefix><el-icon><Lock /></el-icon></template>
                </el-input>
              </el-form-item>
              <el-button type="primary" size="large" style="width: 100%; margin-top: 4px"
                :loading="store.loading" @click="doLogin">
                登录
              </el-button>
            </el-form>
            <div class="demo-hint">
              <div>演示账号 <code>owner</code> 超级管理员 · <code>admin</code> 管理员 · <code>student</code> 学生</div>
              <div>密码均为 <code>123456</code> · 组织邀请码 <code>CAMPUS2025</code></div>
            </div>
          </el-tab-pane>

          <el-tab-pane label="注册账号" name="register">
            <el-form :model="registerForm" label-position="top" @submit.prevent>
              <el-form-item label="注册身份">
                <el-radio-group v-model="registerForm.role" size="large">
                  <el-radio-button label="STUDENT">学生</el-radio-button>
                  <el-radio-button label="TEACHER">老师</el-radio-button>
                </el-radio-group>
                <span class="muted" style="margin-left: 10px; font-size: 12px">
                  {{ registerForm.role === 'TEACHER'
                    ? '老师默认没有管理权限，需要超级管理员另外授予'
                    : '学生被授予管理员权限后也能审批与管理部门' }}
                </span>
              </el-form-item>
              <div class="avatar-row">
                <el-upload :auto-upload="false" :show-file-list="false" accept="image/*" :on-change="onAvatarChange">
                  <el-avatar :size="60" :src="avatarPreview">
                    {{ registerForm.realName ? registerForm.realName.slice(0, 1) : '头' }}
                  </el-avatar>
                  <div class="muted" style="font-size: 12px; text-align: center; margin-top: 4px">选择头像</div>
                </el-upload>
                <div class="avatar-fields">
                  <el-form-item label="账号">
                    <el-input v-model="registerForm.username" size="large" placeholder="3-32 个字符" />
                  </el-form-item>
                  <el-form-item label="真实姓名" style="margin-bottom: 0">
                    <el-input v-model="registerForm.realName" size="large" placeholder="请输入真实姓名" />
                  </el-form-item>
                </div>
              </div>

              <el-row :gutter="12">
                <el-col :span="12">
                  <el-form-item label="性别">
                    <el-select v-model="registerForm.gender" size="large" style="width: 100%">
                      <el-option label="男" value="MALE" />
                      <el-option label="女" value="FEMALE" />
                      <el-option label="其他" value="OTHER" />
                    </el-select>
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item label="学号/工号">
                    <el-input v-model="registerForm.studentNo" size="large" placeholder="例如 20230001" />
                  </el-form-item>
                </el-col>
              </el-row>

              <el-form-item label="所属二级学院">
                <el-input v-model="registerForm.college" size="large" placeholder="例如 新闻传播学院" />
              </el-form-item>

              <el-row :gutter="12">
                <el-col :span="12">
                  <el-form-item :label="registerForm.role === 'STUDENT' ? '专业（必填）' : '所授专业'">
                    <el-input v-model="registerForm.major" size="large" placeholder="例如 广播电视编导" />
                  </el-form-item>
                </el-col>
                <el-col :span="12">
                  <el-form-item :label="registerForm.role === 'STUDENT' ? '班级（必填）' : '所带班级'">
                    <el-input v-model="registerForm.className" size="large" placeholder="例如 编导2301" />
                  </el-form-item>
                </el-col>
              </el-row>

              <el-form-item label="密码">
                <el-input v-model="registerForm.password" size="large" type="password" show-password
                  placeholder="至少 6 位" />
              </el-form-item>
              <el-button type="primary" size="large" style="width: 100%" :loading="registering" @click="doRegister">
                注册
              </el-button>
            </el-form>
            <div class="demo-hint">
              自助注册只决定身份（学生 / 老师），不决定权限；注册后需用组织邀请码申请加入，审核通过后才算正式成员。
            </div>
          </el-tab-pane>
        </el-tabs>
      </section>
    </div>
    <div class="auth-foot">
      © {{ year }} 校园媒体智慧协作系统 · 素材需审批通过才进正式素材库，AI 只提供建议
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type UploadFile } from 'element-plus'
import { Lock, User } from '@element-plus/icons-vue'
import FloatingDecor from '../components/FloatingDecor.vue'
import { useUserStore } from '../store/user'
import { authApi } from '../api'

const router = useRouter()
const route = useRoute()
const store = useUserStore()

const tab = ref('login')
const registering = ref(false)
const loginForm = reactive({ username: 'owner', password: '123456' })
const registerForm = reactive({
  username: '', realName: '', password: '', role: 'STUDENT' as 'STUDENT' | 'TEACHER',
  gender: 'MALE', studentNo: '', college: '', major: '', className: ''
})
const avatarFile = ref<File | null>(null)
const avatarPreview = ref('')

const year = new Date().getFullYear()

function onAvatarChange(file: UploadFile) {
  if (!file.raw) return
  if (file.raw.size > 5 * 1024 * 1024) {
    ElMessage.warning('头像不能超过 5MB')
    return
  }
  avatarFile.value = file.raw
  avatarPreview.value = URL.createObjectURL(file.raw)
}

async function doLogin() {
  if (!loginForm.username || !loginForm.password) {
    ElMessage.warning('请输入账号和密码')
    return
  }
  try {
    await store.login(loginForm.username.trim(), loginForm.password)
    ElMessage.success(`欢迎回来，${store.displayName}`)
    if (store.user && store.user.role !== 'OWNER' && store.user.joinStatus !== 'ACTIVE') {
      router.replace('/join')
      return
    }
    const redirect = (route.query.redirect as string) || '/'
    router.replace(redirect)
  } catch {
    // 错误提示已由 axios 拦截器统一处理
  }
}

async function doRegister() {
  if (!registerForm.username || !registerForm.realName || !registerForm.password) {
    ElMessage.warning('请填写账号、姓名和密码')
    return
  }
  if (!registerForm.studentNo.trim() || !registerForm.college.trim()) {
    ElMessage.warning(registerForm.role === 'STUDENT'
      ? '请填写学号与所属二级学院'
      : '请填写工号与所属学院')
    return
  }
  if (registerForm.role === 'STUDENT' && (!registerForm.major.trim() || !registerForm.className.trim())) {
    ElMessage.warning('学生注册需要填写专业与班级')
    return
  }
  const form = new FormData()
  form.append('username', registerForm.username.trim())
  form.append('password', registerForm.password)
  form.append('realName', registerForm.realName.trim())
  form.append('role', registerForm.role)
  form.append('gender', registerForm.gender)
  form.append('studentNo', registerForm.studentNo.trim())
  form.append('college', registerForm.college.trim())
  if (registerForm.major.trim()) form.append('major', registerForm.major.trim())
  if (registerForm.className.trim()) form.append('className', registerForm.className.trim())
  if (avatarFile.value) form.append('avatar', avatarFile.value)

  registering.value = true
  try {
    await authApi.register(form)
    ElMessage.success('注册成功，请登录后用组织邀请码申请加入')
    loginForm.username = registerForm.username
    loginForm.password = registerForm.password
    tab.value = 'login'
  } catch {
    // 已统一提示
  } finally {
    registering.value = false
  }
}
</script>

<style scoped>
.avatar-row {
  display: flex;
  gap: 16px;
  align-items: flex-start;
  margin-bottom: 6px;
}

.avatar-fields {
  flex: 1;
}

.avatar-row :deep(.el-upload) {
  display: block;
  text-align: center;
}

.auth-card :deep(.el-tabs__header) {
  margin-bottom: 18px;
}
</style>
