package com.ewa.controller;

import com.ewa.dto.EvaluationDtos;
import com.ewa.evaluation.AgentEvaluationService;
import com.ewa.security.AuthenticatedUser;
import com.ewa.security.SecurityContextHelper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/evaluation")
public class EvaluationController {

    private final AgentEvaluationService evaluationService;
    private final SecurityContextHelper securityContextHelper;

    public EvaluationController(AgentEvaluationService evaluationService, SecurityContextHelper securityContextHelper) {
        this.evaluationService = evaluationService;
        this.securityContextHelper = securityContextHelper;
    }

    @GetMapping("/scenarios")
    public List<EvaluationDtos.EvaluationScenarioDto> scenarios() {
        securityContextHelper.requireCurrentUser();
        return evaluationService.listScenarios();
    }

    @PostMapping("/run")
    public EvaluationDtos.EvaluationRunReportDto run(
            @RequestBody(required = false) EvaluationDtos.EvaluationRunRequest request
    ) {
        AuthenticatedUser user = securityContextHelper.requireCurrentUser();
        List<String> ids = request != null ? request.scenarioIds() : null;
        return evaluationService.runSuite(user, ids);
    }
}
