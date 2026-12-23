package com.hexaforge.core.port.out;

import com.hexaforge.core.model.BenchmarkReport;
import java.nio.file.Path;

/**
 * Outbound port for exporting benchmark reports to Markdown and JSON files.
 */
public interface ReportWriterPort {

    void writeMarkdown(BenchmarkReport report, Path outputFile);

    void writeJson(BenchmarkReport report, Path outputFile);
}
