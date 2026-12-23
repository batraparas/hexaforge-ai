package com.hexaforge.core.port.in;

import com.hexaforge.core.model.AuditReport;
import java.nio.file.Path;

/**
 * Inbound port for running static architecture and performance audits.
 */
public interface AuditApiUseCase {

    AuditReport audit(Path targetDirectory);
}
