package com.ewa.workflow;

import com.ewa.common.ApiException;
import com.ewa.domain.enums.WorkflowState;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

@Component
public class WorkflowStateMachine {

    private final Map<WorkflowState, Set<WorkflowState>> transitions = new EnumMap<>(WorkflowState.class);

    public WorkflowStateMachine() {
        transitions.put(WorkflowState.START,
                EnumSet.of(WorkflowState.LOAD_CUSTOMER, WorkflowState.CANCELLED, WorkflowState.FAILED));
        transitions.put(WorkflowState.LOAD_CUSTOMER,
                EnumSet.of(WorkflowState.LOAD_REQUIREMENTS, WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.LOAD_REQUIREMENTS,
                EnumSet.of(WorkflowState.INSPECT_DOCUMENTS, WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.INSPECT_DOCUMENTS,
                EnumSet.of(WorkflowState.CLASSIFY_DOCUMENTS, WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.CLASSIFY_DOCUMENTS,
                EnumSet.of(WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW, WorkflowState.VALIDATE_COMPLETENESS,
                        WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.WAITING_MANUAL_DOCUMENT_REVIEW,
                EnumSet.of(WorkflowState.VALIDATE_COMPLETENESS, WorkflowState.RECHECK,
                        WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.VALIDATE_COMPLETENESS,
                EnumSet.of(WorkflowState.GENERATE_MISSING_LIST, WorkflowState.HUMAN_APPROVAL,
                        WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.GENERATE_MISSING_LIST,
                EnumSet.of(WorkflowState.GENERATE_NOTIFICATION, WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.GENERATE_NOTIFICATION,
                EnumSet.of(WorkflowState.HUMAN_APPROVAL, WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.HUMAN_APPROVAL,
                EnumSet.of(WorkflowState.SEND_NOTIFICATION, WorkflowState.COMPLETED,
                        WorkflowState.APPROVAL_REJECTED, WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.SEND_NOTIFICATION,
                EnumSet.of(WorkflowState.WAIT_FOR_UPLOAD, WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.WAIT_FOR_UPLOAD,
                EnumSet.of(WorkflowState.RECHECK, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.RECHECK,
                EnumSet.of(WorkflowState.INSPECT_DOCUMENTS, WorkflowState.FAILED, WorkflowState.CANCELLED));
        transitions.put(WorkflowState.APPROVAL_REJECTED,
                EnumSet.of(WorkflowState.RECHECK, WorkflowState.CANCELLED, WorkflowState.HUMAN_APPROVAL));
        transitions.put(WorkflowState.FAILED,
                EnumSet.of(
                        WorkflowState.LOAD_CUSTOMER,
                        WorkflowState.LOAD_REQUIREMENTS,
                        WorkflowState.INSPECT_DOCUMENTS,
                        WorkflowState.CLASSIFY_DOCUMENTS,
                        WorkflowState.VALIDATE_COMPLETENESS,
                        WorkflowState.GENERATE_MISSING_LIST,
                        WorkflowState.GENERATE_NOTIFICATION,
                        WorkflowState.SEND_NOTIFICATION,
                        WorkflowState.RECHECK,
                        WorkflowState.CANCELLED
                ));
        transitions.put(WorkflowState.COMPLETED, EnumSet.noneOf(WorkflowState.class));
        transitions.put(WorkflowState.CANCELLED, EnumSet.noneOf(WorkflowState.class));
    }

    public boolean canTransition(WorkflowState from, WorkflowState to) {
        if (from == to) {
            return true;
        }
        Set<WorkflowState> allowed = transitions.get(from);
        return allowed != null && allowed.contains(to);
    }

    public void assertValidTransition(WorkflowState from, WorkflowState to) {
        if (!canTransition(from, to)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATE_TRANSITION",
                    "Illegal workflow state transition from " + from + " to " + to
            );
        }
    }
}
