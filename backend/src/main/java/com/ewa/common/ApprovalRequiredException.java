package com.ewa.common;

import org.springframework.http.HttpStatus;

public class ApprovalRequiredException extends ApiException {

    public ApprovalRequiredException(String message) {
        super(HttpStatus.CONFLICT, "APPROVAL_REQUIRED", message);
    }
}
