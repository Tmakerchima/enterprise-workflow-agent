import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import WorkflowGraph from '@/components/WorkflowGraph.vue'

describe('WorkflowGraph.vue', () => {
  const sampleSteps = [
    { stepName: 'LOAD_CUSTOMER', status: 'SUCCEEDED', attempt: 1, durationMs: 18, startedAt: '2026-12-25T10:00:00Z' },
    { stepName: 'LOAD_REQUIREMENTS', status: 'SUCCEEDED', attempt: 1, durationMs: 14, startedAt: '2026-12-25T10:00:01Z' },
    { stepName: 'INSPECT_DOCUMENTS', status: 'SUCCEEDED', attempt: 1, durationMs: 120, startedAt: '2026-12-25T10:00:02Z' },
    { stepName: 'CLASSIFY_DOCUMENTS', status: 'SUCCEEDED', attempt: 2, durationMs: 240, startedAt: '2026-12-25T10:00:03Z' },
    { stepName: 'VALIDATE_COMPLETENESS', status: 'SUCCEEDED', attempt: 1, durationMs: 32, startedAt: '2026-12-25T10:00:04Z' },
    { stepName: 'GENERATE_MISSING_LIST', status: 'SUCCEEDED', attempt: 1, durationMs: 15, startedAt: '2026-12-25T10:00:05Z' },
    { stepName: 'GENERATE_NOTIFICATION', status: 'SUCCEEDED', attempt: 1, durationMs: 95, startedAt: '2026-12-25T10:00:06Z' }
  ]

  it('renders all 13 main pipeline nodes and 3 exception nodes with correct visual states', () => {
    const wrapper = mount(WorkflowGraph, {
      props: {
        currentState: 'HUMAN_APPROVAL',
        steps: sampleSteps,
        selectedNode: 'HUMAN_APPROVAL'
      }
    })

    const loadCustomer = wrapper.find('[data-node-id="LOAD_CUSTOMER"]')
    expect(loadCustomer.exists()).toBe(true)
    expect(loadCustomer.attributes('data-node-state')).toBe('succeeded')

    const classify = wrapper.find('[data-node-id="CLASSIFY_DOCUMENTS"]')
    expect(classify.attributes('data-node-state')).toBe('succeeded')
    expect(classify.text()).toContain('#2')
    expect(classify.text()).toContain('240ms')

    const humanApproval = wrapper.find('[data-node-id="HUMAN_APPROVAL"]')
    expect(humanApproval.attributes('data-node-state')).toBe('waiting_human')

    const completed = wrapper.find('[data-node-id="COMPLETED"]')
    expect(completed.attributes('data-node-state')).toBe('pending')

    expect(wrapper.find('[data-node-id="WAITING_MANUAL_DOCUMENT_REVIEW"]').exists()).toBe(true)
    expect(wrapper.find('[data-node-id="APPROVAL_REJECTED"]').exists()).toBe(true)
    expect(wrapper.find('[data-node-id="FAILED"]').exists()).toBe(true)
  })

  it('marks FAILED and COMPLETED states properly and emits select event on click', async () => {
    const wrapper = mount(WorkflowGraph, {
      props: {
        currentState: 'FAILED',
        steps: [
          ...sampleSteps,
          { stepName: 'SEND_NOTIFICATION', status: 'FAILED', attempt: 3, durationMs: 50, startedAt: '2026-12-25T10:00:07Z' }
        ],
        selectedNode: null
      }
    })

    expect(wrapper.find('[data-node-id="FAILED"]').attributes('data-node-state')).toBe('failed')
    expect(wrapper.find('[data-node-id="SEND_NOTIFICATION"]').attributes('data-node-state')).toBe('failed')

    await wrapper.find('[data-node-id="CLASSIFY_DOCUMENTS"]').trigger('click')
    expect(wrapper.emitted('select')).toEqual([['CLASSIFY_DOCUMENTS']])
  })

  it('renders historical WAITING pause steps as succeeded once the task has progressed or completed', () => {
    const wrapper = mount(WorkflowGraph, {
      props: {
        currentState: 'COMPLETED',
        steps: [
          ...sampleSteps,
          { stepName: 'HUMAN_APPROVAL', status: 'WAITING', attempt: 1, durationMs: 0, startedAt: '2026-12-25T10:00:07Z' },
          { stepName: 'SEND_NOTIFICATION', status: 'SUCCEEDED', attempt: 1, durationMs: 12, startedAt: '2026-12-25T10:00:08Z' },
          { stepName: 'WAIT_FOR_UPLOAD', status: 'WAITING', attempt: 1, durationMs: 0, startedAt: '2026-12-25T10:00:09Z' },
          { stepName: 'RECHECK', status: 'SUCCEEDED', attempt: 1, durationMs: 19, startedAt: '2026-12-25T10:01:00Z' },
          { stepName: 'COMPLETED', status: 'SUCCEEDED', attempt: 1, durationMs: 8, startedAt: '2026-12-25T10:01:05Z' }
        ],
        selectedNode: 'COMPLETED'
      }
    })

    expect(wrapper.find('[data-node-id="HUMAN_APPROVAL"]').attributes('data-node-state')).toBe('succeeded')
    expect(wrapper.find('[data-node-id="WAIT_FOR_UPLOAD"]').attributes('data-node-state')).toBe('succeeded')
    expect(wrapper.find('[data-node-id="RECHECK"]').attributes('data-node-state')).toBe('succeeded')
    expect(wrapper.find('[data-node-id="COMPLETED"]').attributes('data-node-state')).toBe('succeeded')
  })

  it('keeps active pause node waiting_human while prior historical pause node is succeeded', () => {
    const wrapper = mount(WorkflowGraph, {
      props: {
        currentState: 'WAIT_FOR_UPLOAD',
        steps: [
          ...sampleSteps,
          { stepName: 'HUMAN_APPROVAL', status: 'WAITING', attempt: 1, durationMs: 0, startedAt: '2026-12-25T10:00:07Z' },
          { stepName: 'SEND_NOTIFICATION', status: 'SUCCEEDED', attempt: 1, durationMs: 12, startedAt: '2026-12-25T10:00:08Z' },
          { stepName: 'WAIT_FOR_UPLOAD', status: 'WAITING', attempt: 1, durationMs: 0, startedAt: '2026-12-25T10:00:09Z' }
        ],
        selectedNode: 'WAIT_FOR_UPLOAD'
      }
    })

    expect(wrapper.find('[data-node-id="HUMAN_APPROVAL"]').attributes('data-node-state')).toBe('succeeded')
    expect(wrapper.find('[data-node-id="WAIT_FOR_UPLOAD"]').attributes('data-node-state')).toBe('waiting_human')
  })
})
