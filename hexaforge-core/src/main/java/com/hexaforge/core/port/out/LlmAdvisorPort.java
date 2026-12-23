package com.hexaforge.core.port.out;

import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.ChangePlan;
import com.hexaforge.core.model.LlmConfig;

/**
 * Outbound port for requesting structured refactoring proposals from an LLM.
 */
public interface LlmAdvisorPort {

    ChangePlan proposeChanges(
        AuditReport auditReport,
        String endpointHint,
        LlmConfig config,
        String scrubbedContext
    );
}
