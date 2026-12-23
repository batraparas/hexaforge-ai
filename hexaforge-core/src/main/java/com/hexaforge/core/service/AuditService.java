package com.hexaforge.core.service;

import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.port.in.AuditApiUseCase;
import com.hexaforge.core.port.out.CodeScannerPort;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Use-case service that runs static architecture and performance audits.
 */
public final class AuditService implements AuditApiUseCase {

    private final CodeScannerPort codeScannerPort;

    public AuditService(CodeScannerPort codeScannerPort) {
        this.codeScannerPort = Objects.requireNonNull(codeScannerPort, "codeScannerPort must not be null");
    }

    @Override
    public AuditReport audit(Path targetDirectory) {
        Objects.requireNonNull(targetDirectory, "targetDirectory must not be null");
        return codeScannerPort.scan(targetDirectory);
    }
}
