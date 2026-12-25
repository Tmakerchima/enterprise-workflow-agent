package com.ewa.controller;

import com.ewa.domain.enums.CustomerStatus;
import com.ewa.domain.enums.TaxpayerType;
import com.ewa.dto.CustomerDtos;
import com.ewa.dto.PageResponse;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import com.ewa.service.CustomerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/customers")
public class CustomerController {

    private final CustomerService customerService;
    private final SecurityContextHelper securityContextHelper;

    public CustomerController(CustomerService customerService, SecurityContextHelper securityContextHelper) {
        this.customerService = customerService;
        this.securityContextHelper = securityContextHelper;
    }

    @GetMapping
    public PageResponse<CustomerDtos.CustomerSummaryDto> list(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) CustomerStatus status,
            @RequestParam(required = false) TaxpayerType taxpayerType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return customerService.search(user.organizationId(), search, status, taxpayerType, page, size);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<CustomerDtos.CustomerDetailDto> create(
            @Valid @RequestBody CustomerDtos.CreateCustomerRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        CustomerDtos.CustomerDetailDto created = customerService.create(user, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{id}")
    public CustomerDtos.CustomerDetailDto detail(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return customerService.getDetail(user.organizationId(), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<CustomerDtos.UpdateCustomerResponse> update(
            @PathVariable String id,
            @Valid @RequestBody CustomerDtos.UpdateCustomerRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        CustomerDtos.UpdateCustomerResponse resp = customerService.updateCustomer(user, id, request);
        HttpStatus status = resp.approvalRequired() ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status).body(resp);
    }

    @GetMapping("/{id}/requirements")
    public List<CustomerDtos.CustomerRequirementDto> getRequirements(@PathVariable String id) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        return customerService.getRequirements(user.organizationId(), id);
    }

    @PutMapping("/{id}/requirements")
    @PreAuthorize("hasAnyRole('ADMIN', 'OPERATOR')")
    public ResponseEntity<CustomerDtos.UpdateRequirementsResponse> updateRequirements(
            @PathVariable String id,
            @Valid @RequestBody CustomerDtos.UpdateRequirementsRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        CustomerDtos.UpdateRequirementsResponse resp = customerService.updateRequirements(user, id, request);
        HttpStatus status = resp.approvalRequired() ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status).body(resp);
    }
}
