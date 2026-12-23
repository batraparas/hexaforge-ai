package com.hexaforge.core.port.out;

import com.hexaforge.core.model.AuditReport;
import java.nio.file.Path;

/**
 * Outbound port for static AST and architecture scanning.
 */
public interface CodeScannerPort {

    AuditReport scan(Path targetDirectory);
}
