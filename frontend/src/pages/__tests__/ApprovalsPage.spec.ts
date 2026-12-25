import { describe, it, expect, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import ApprovalsPage from '@/pages/ApprovalsPage.vue'
import { approvalsApi } from '@/api/endpoints'
import type { ApprovalRequestDto } from '@/types/api'

const sampleApproval: ApprovalRequestDto = {
  id: 'appr-1',
  type: 'SEND_CLIENT_NOTIFICATION',
  status: 'PENDING',
  taskId: 'task-1',
  taskTitle: '星辰精密制造有限公司 2026-12 资料核查',
  taskCurrentState: 'HUMAN_APPROVAL',
  customerId: 'cust-1',
  customerCode: 'CLIENT-A',
  customerName: '星辰精密制造有限公司',
  billingPeriod: '2026-12',
  title: '发送 2026-12 缺失资料补交提醒',
  summary: '缺少银行流水、工资表',
  notificationId: 'notif-1',
  notificationSubject: '【资料补交提醒】星辰精密制造有限公司 2026-12',
  notificationContent: '尊敬的林总，请补充银行流水与工资表。',
  notificationAdapterMode: 'DEMO_PERSISTED',
  notificationSimulated: true,
  missingReport: {
    complete: false,
    requiredTotal: 4,
    satisfiedTotal: 2,
    missingItems: [
      { documentType: 'BANK_STATEMENT', requiredCount: 1, validCount: 0, reason: '缺少银行流水' }
    ],
    excludedDocuments: []
  },
  proposedPayload: null,
  currentPayload: null,
  requestedBy: 'system-workflow',
  decidedBy: null,
  decisionComment: null,
  createdAt: '2026-12-25T09:00:00Z',
  decidedAt: null
}

describe('ApprovalsPage.vue', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.restoreAllMocks()
  })

  it('loads pending approvals, renders Demo Adapter notice, and submits edited approval decision', async () => {
    vi.spyOn(approvalsApi, 'list').mockResolvedValue({
      items: [sampleApproval],
      page: 0,
      size: 50,
      totalElements: 1,
      totalPages: 1
    })

    const approveSpy = vi.spyOn(approvalsApi, 'approve').mockResolvedValue({
      approval: { ...sampleApproval, status: 'APPROVED' },
      taskState: 'WAIT_FOR_UPLOAD',
      taskExecutionStatus: 'WAITING_CLIENT',
      message: 'Approval granted'
    })

    const router = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/approvals', component: ApprovalsPage },
        { path: '/:pathMatch(.*)*', component: { template: '<div />' } }
      ]
    })
    await router.push('/approvals')
    await router.isReady()

    const wrapper = mount(ApprovalsPage, {
      global: {
        plugins: [createPinia(), router],
        stubs: {
          AppShell: { template: '<div><slot /></div>' }
        }
      }
    })

    await flushPromises()

    expect(wrapper.text()).toContain('发送 2026-12 缺失资料补交提醒')
    expect(wrapper.text()).toContain('Demo Adapter')
    expect(wrapper.text()).toContain('仅保存至系统，不会发送真实外部邮件')

    const approveBtn = wrapper.findAll('button').find((b) => b.text().includes('确认批准并继续执行'))
    expect(approveBtn).toBeDefined()
    await approveBtn!.trigger('click')
    await flushPromises()

    expect(approveSpy).toHaveBeenCalledWith(
      'appr-1',
      expect.objectContaining({
        editedNotificationSubject: sampleApproval.notificationSubject,
        editedNotificationContent: sampleApproval.notificationContent
      })
    )
  })
})
