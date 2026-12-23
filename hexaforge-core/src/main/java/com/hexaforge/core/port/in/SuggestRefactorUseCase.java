package com.hexaforge.core.port.in;

import com.hexaforge.core.model.ChangePlan;
import com.hexaforge.core.model.LlmConfig;
import java.nio.file.Path;

/**
 * Inbound port for generating scrubbed, structured refactoring suggestions.
 */
public interface SuggestRefactorUseCase {

    ChangePlan suggest(Path targetDirectory, String endpointHint, LlmConfig config);
}
