package com.hexaforge.adapters.analysis;

import com.github.javaparser.ParserConfiguration;
import com.github.javaparser.Position;
import com.github.javaparser.Range;
import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Node;
import com.github.javaparser.ast.PackageDeclaration;
import com.github.javaparser.ast.body.ClassOrInterfaceDeclaration;
import com.github.javaparser.ast.body.FieldDeclaration;
import com.github.javaparser.ast.body.MethodDeclaration;
import com.github.javaparser.ast.body.Parameter;
import com.github.javaparser.ast.body.VariableDeclarator;
import com.github.javaparser.ast.expr.AnnotationExpr;
import com.github.javaparser.ast.expr.Expression;
import com.github.javaparser.ast.expr.FieldAccessExpr;
import com.github.javaparser.ast.expr.LambdaExpr;
import com.github.javaparser.ast.expr.MethodCallExpr;
import com.github.javaparser.ast.expr.NameExpr;
import com.github.javaparser.ast.nodeTypes.NodeWithAnnotations;
import com.github.javaparser.ast.stmt.DoStmt;
import com.github.javaparser.ast.stmt.ForEachStmt;
import com.github.javaparser.ast.stmt.ForStmt;
import com.github.javaparser.ast.stmt.WhileStmt;
import com.hexaforge.core.model.AuditFinding;
import com.hexaforge.core.model.AuditReport;
import com.hexaforge.core.model.FindingCategory;
import com.hexaforge.core.model.FindingSeverity;
import com.hexaforge.core.port.out.CodeScannerPort;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * JavaParser-based AST implementation of {@link CodeScannerPort} enforcing Hexagonal Architecture
 * and read-path performance heuristics.
 */
public final class JavaParserCodeScanner implements CodeScannerPort {

    public static final int DEFAULT_MAX_METHOD_LINES = 35;
    private static final int MAX_CODE_SLICE_LINES = 15;
    private static final System.Logger LOGGER =
            System.getLogger(JavaParserCodeScanner.class.getName());

    private static final List<String> FORBIDDEN_DOMAIN_IMPORT_PREFIXES =
            List.of("org.springframework", "jakarta.persistence", "javax.persistence", "java.sql");

    private static final List<String> CONTROLLER_DATA_ACCESS_TYPES =
            List.of("Repository", "JdbcTemplate", "EntityManager");

    private static final List<String> DOWNSTREAM_TYPE_MARKERS =
            List.of(
                    "Repository",
                    "Client",
                    "Dao",
                    "Mapper",
                    "JdbcTemplate",
                    "EntityManager",
                    "RestTemplate",
                    "WebClient",
                    "RestClient");

    private static final List<String> LOOP_SCOPE_MARKERS =
            List.of("repository", "repo", "client", "dao", "mapper");

    private static final List<String> LOOP_METHOD_PREFIXES =
            List.of("find", "select", "query", "load", "fetch");

    static {
        StaticJavaParser.getParserConfiguration()
                .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
    }

    private final int maxMethodLines;

    public JavaParserCodeScanner() {
        this(DEFAULT_MAX_METHOD_LINES);
    }

    public JavaParserCodeScanner(int maxMethodLines) {
        if (maxMethodLines <= 0) {
            throw new IllegalArgumentException("maxMethodLines must be > 0");
        }
        this.maxMethodLines = maxMethodLines;
    }

    @Override
    public AuditReport scan(Path targetDirectory) {
        Objects.requireNonNull(targetDirectory, "targetDirectory must not be null");
        try {
            Path realRoot = targetDirectory.toRealPath();
            List<Path> javaFiles = SafeSourceWalker.walkJavaFiles(realRoot);
            List<RawFinding> rawFindings = new ArrayList<>();
            int parsedFiles = 0;

            for (Path file : javaFiles) {
                Optional<CompilationUnit> parsed = parseSafely(file);
                if (parsed.isEmpty()) {
                    continue;
                }
                parsedFiles++;
                String relativePath = SafeSourceWalker.relativeUnixPath(realRoot, file);
                List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                analyzeCompilationUnit(parsed.get(), relativePath, lines, rawFindings);
            }

            List<AuditFinding> findings = new ArrayList<>(rawFindings.size());
            for (int i = 0; i < rawFindings.size(); i++) {
                findings.add(rawFindings.get(i).toAuditFinding(String.format("HF-%03d", i + 1)));
            }

            return new AuditReport(realRoot.toString(), Instant.now(), parsedFiles, findings);
        } catch (IOException ex) {
            throw new UncheckedIOException("Failed to scan target directory: " + targetDirectory, ex);
        }
    }

    private Optional<CompilationUnit> parseSafely(Path file) {
        try {
            synchronized (StaticJavaParser.class) {
                StaticJavaParser.getParserConfiguration()
                        .setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
                return Optional.of(StaticJavaParser.parse(file));
            }
        } catch (Exception ex) {
            LOGGER.log(
                    System.Logger.Level.WARNING,
                    "Skipping unparseable Java file {0}: {1}",
                    file,
                    ex.getMessage());
            return Optional.empty();
        }
    }

    private void analyzeCompilationUnit(
            CompilationUnit cu,
            String relativePath,
            List<String> lines,
            List<RawFinding> findings) {
        checkDomainImports(cu, relativePath, lines, findings);

        for (ClassOrInterfaceDeclaration type : cu.findAll(ClassOrInterfaceDeclaration.class)) {
            if (type.isInterface()) {
                continue;
            }
            Map<String, String> fieldTypes = collectFieldTypes(type);
            checkControllerRepositoryLeakage(type, fieldTypes, relativePath, lines, findings);
            checkMissingCacheBoundary(type, relativePath, lines, findings);

            for (MethodDeclaration method : type.getMethods()) {
                checkLongMethod(method, relativePath, lines, findings);
                checkNPlusOneQueries(method, relativePath, lines, findings);
                checkSequentialIo(method, fieldTypes, relativePath, lines, findings);
            }
        }
    }

    private void checkDomainImports(
            CompilationUnit cu,
            String relativePath,
            List<String> lines,
            List<RawFinding> findings) {
        String packageName =
                cu.getPackageDeclaration().map(PackageDeclaration::getNameAsString).orElse("");
        if (!isDomainOrModelPackage(packageName)) {
            return;
        }
        for (ImportDeclaration imp : cu.getImports()) {
            String imported = imp.getNameAsString();
            if (isForbiddenDomainImport(imported)) {
                int startLine = startLine(imp);
                int endLine = endLine(imp);
                findings.add(
                        new RawFinding(
                                FindingCategory.HEXAGONAL_LEAKAGE,
                                FindingSeverity.HIGH,
                                relativePath,
                                startLine,
                                endLine,
                                "hexagonal-domain-import",
                                "Domain package '%s' imports framework/persistence type '%s'"
                                        .formatted(packageName, imported),
                                extractCodeSlice(lines, startLine),
                                "Remove framework and persistence imports from domain/model classes and depend on pure Java domain types or outbound ports."));
            }
        }
    }

    private void checkControllerRepositoryLeakage(
            ClassOrInterfaceDeclaration type,
            Map<String, String> fieldTypes,
            String relativePath,
            List<String> lines,
            List<RawFinding> findings) {
        if (!hasAnyAnnotation(type, "RestController", "Controller")) {
            return;
        }

        Set<String> flaggedFieldNames = new LinkedHashSet<>();
        for (FieldDeclaration field : type.getFields()) {
            String elementType = field.getElementType().asString();
            if (containsAnyMarker(elementType, CONTROLLER_DATA_ACCESS_TYPES)) {
                for (VariableDeclarator var : field.getVariables()) {
                    flaggedFieldNames.add(var.getNameAsString());
                }
                int startLine = startLine(field);
                int endLine = endLine(field);
                findings.add(
                        new RawFinding(
                                FindingCategory.HEXAGONAL_LEAKAGE,
                                FindingSeverity.HIGH,
                                relativePath,
                                startLine,
                                endLine,
                                "hexagonal-controller-repository",
                                "Web controller '%s' directly holds data-access dependency '%s'"
                                        .formatted(type.getNameAsString(), elementType),
                                extractCodeSlice(lines, startLine),
                                "Move persistence access behind an application service or inbound/outbound port instead of injecting repositories or JDBC/JPA clients into controllers."));
            }
        }

        for (MethodDeclaration method : type.getMethods()) {
            Map<String, String> scopeTypes = collectMethodScopeTypes(method, fieldTypes);
            for (MethodCallExpr call : method.findAll(MethodCallExpr.class)) {
                Optional<String> receiver = extractReceiverName(call);
                if (receiver.isEmpty()) {
                    continue;
                }
                String receiverName = receiver.get();
                if (flaggedFieldNames.contains(receiverName)) {
                    continue;
                }
                String receiverType = scopeTypes.getOrDefault(receiverName, receiverName);
                if (containsAnyMarker(receiverType, CONTROLLER_DATA_ACCESS_TYPES)) {
                    int startLine = startLine(call);
                    int endLine = endLine(call);
                    findings.add(
                            new RawFinding(
                                    FindingCategory.HEXAGONAL_LEAKAGE,
                                    FindingSeverity.HIGH,
                                    relativePath,
                                    startLine,
                                    endLine,
                                    "hexagonal-controller-repository",
                                    "Web controller '%s' invokes data-access type '%s'"
                                            .formatted(type.getNameAsString(), receiverType),
                                    extractCodeSlice(lines, startLine),
                                    "Delegate data access to an application use-case port rather than calling repositories or JDBC/JPA clients directly from a controller."));
                }
            }
        }
    }

    private void checkLongMethod(
            MethodDeclaration method,
            String relativePath,
            List<String> lines,
            List<RawFinding> findings) {
        Optional<Range> range = method.getRange();
        if (range.isEmpty()) {
            return;
        }
        int startLine = range.get().begin.line;
        int endLine = range.get().end.line;
        int lineCount = endLine - startLine + 1;
        if (lineCount > maxMethodLines) {
            findings.add(
                    new RawFinding(
                            FindingCategory.LONG_METHOD,
                            FindingSeverity.MEDIUM,
                            relativePath,
                            startLine,
                            endLine,
                            "method-length-exceeded",
                            "Method '%s' spans %d lines, exceeding the %d-line threshold"
                                    .formatted(method.getNameAsString(), lineCount, maxMethodLines),
                            extractCodeSlice(lines, startLine),
                            "Split '%s' into smaller single-purpose methods or extract orchestration into a dedicated application service."
                                    .formatted(method.getNameAsString())));
        }
    }

    private void checkNPlusOneQueries(
            MethodDeclaration method,
            String relativePath,
            List<String> lines,
            List<RawFinding> findings) {
        for (MethodCallExpr call : method.findAll(MethodCallExpr.class)) {
            if (!isInsideLoopWithinMethod(call, method)) {
                continue;
            }
            if (isLikelyLoopIoCall(call)) {
                int startLine = startLine(call);
                int endLine = endLine(call);
                findings.add(
                        new RawFinding(
                                FindingCategory.N_PLUS_ONE_QUERY,
                                FindingSeverity.HIGH,
                                relativePath,
                                startLine,
                                endLine,
                                "n-plus-one-loop-call",
                                "Potential N+1 query/I/O call '%s' inside a loop in '%s'"
                                        .formatted(call, method.getNameAsString()),
                                extractCodeSlice(lines, startLine),
                                "Replace per-iteration lookups with a single batched query or bulk port call outside the loop."));
            }
        }
    }

    private void checkSequentialIo(
            MethodDeclaration method,
            Map<String, String> fieldTypes,
            String relativePath,
            List<String> lines,
            List<RawFinding> findings) {
        Map<String, String> scopeTypes = collectMethodScopeTypes(method, fieldTypes);
        Set<String> distinctDownstreamScopes = new LinkedHashSet<>();
        int firstLine = Integer.MAX_VALUE;
        int lastLine = Integer.MIN_VALUE;

        for (MethodCallExpr call : method.findAll(MethodCallExpr.class)) {
            if (isInsideLoopWithinMethod(call, method) || isInsideLambdaWithinMethod(call, method)) {
                continue;
            }
            Optional<String> receiver = extractReceiverName(call);
            if (receiver.isEmpty()) {
                continue;
            }
            String receiverName = receiver.get();
            String receiverType = scopeTypes.getOrDefault(receiverName, "");
            if (isDownstreamScope(receiverName, receiverType)) {
                distinctDownstreamScopes.add(receiverName);
                firstLine = Math.min(firstLine, startLine(call));
                lastLine = Math.max(lastLine, endLine(call));
            }
        }

        if (distinctDownstreamScopes.size() >= 2) {
            findings.add(
                    new RawFinding(
                            FindingCategory.SEQUENTIAL_IO,
                            FindingSeverity.MEDIUM,
                            relativePath,
                            firstLine,
                            lastLine,
                            "sequential-downstream-calls",
                            "Method '%s' makes sequential calls across %d downstream scopes (%s)"
                                    .formatted(
                                            method.getNameAsString(),
                                            distinctDownstreamScopes.size(),
                                            String.join(", ", distinctDownstreamScopes)),
                            extractCodeSlice(lines, firstLine),
                            "Batch related lookups or execute independent downstream client calls concurrently using CompletableFuture."));
        }
    }

    private void checkMissingCacheBoundary(
            ClassOrInterfaceDeclaration type,
            String relativePath,
            List<String> lines,
            List<RawFinding> findings) {
        boolean classCacheable = hasAnyAnnotation(type, "Cacheable");
        if (classCacheable) {
            return;
        }
        for (MethodDeclaration method : type.getMethods()) {
            if (hasAnyAnnotation(method, "GetMapping") && !hasAnyAnnotation(method, "Cacheable")) {
                int startLine = startLine(method);
                int endLine = endLine(method);
                findings.add(
                        new RawFinding(
                                FindingCategory.MISSING_CACHE_BOUNDARY,
                                FindingSeverity.LOW,
                                relativePath,
                                startLine,
                                endLine,
                                "missing-cache-boundary",
                                "GET endpoint '%s' lacks a @Cacheable boundary"
                                        .formatted(method.getNameAsString()),
                                extractCodeSlice(lines, startLine),
                                "Introduce a @Cacheable boundary or cache-aside read port for idempotent GET reads."));
            }
        }
    }

    private static boolean isDomainOrModelPackage(String packageName) {
        if (packageName.isEmpty()) {
            return false;
        }
        return Arrays.stream(packageName.split("\\."))
                .anyMatch(segment -> segment.equals("domain") || segment.equals("model"));
    }

    private static boolean isForbiddenDomainImport(String imported) {
        return FORBIDDEN_DOMAIN_IMPORT_PREFIXES.stream()
                .anyMatch(prefix -> imported.equals(prefix) || imported.startsWith(prefix + "."));
    }

    private static boolean hasAnyAnnotation(NodeWithAnnotations<?> node, String... names) {
        for (AnnotationExpr annotation : node.getAnnotations()) {
            String simpleName = annotation.getName().getIdentifier();
            for (String target : names) {
                if (simpleName.equals(target)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Map<String, String> collectFieldTypes(ClassOrInterfaceDeclaration type) {
        Map<String, String> map = new HashMap<>();
        for (FieldDeclaration field : type.getFields()) {
            String typeName = field.getElementType().asString();
            for (VariableDeclarator var : field.getVariables()) {
                map.put(var.getNameAsString(), typeName);
            }
        }
        return map;
    }

    private static Map<String, String> collectMethodScopeTypes(
            MethodDeclaration method, Map<String, String> fieldTypes) {
        Map<String, String> map = new HashMap<>(fieldTypes);
        for (Parameter param : method.getParameters()) {
            map.put(param.getNameAsString(), param.getType().asString());
        }
        for (VariableDeclarator local : method.findAll(VariableDeclarator.class)) {
            map.put(local.getNameAsString(), local.getType().asString());
        }
        return map;
    }

    private static Optional<String> extractReceiverName(MethodCallExpr call) {
        Optional<Expression> scopeOpt = call.getScope();
        if (scopeOpt.isEmpty()) {
            return Optional.empty();
        }
        Expression scope = scopeOpt.get();
        if (scope instanceof NameExpr nameExpr) {
            return Optional.of(nameExpr.getNameAsString());
        }
        if (scope instanceof FieldAccessExpr fieldAccess
                && fieldAccess.getScope().isThisExpr()) {
            return Optional.of(fieldAccess.getNameAsString());
        }
        return Optional.empty();
    }

    private static boolean isInsideLoopWithinMethod(Node node, MethodDeclaration boundary) {
        Optional<Node> current = node.getParentNode();
        while (current.isPresent()) {
            Node parent = current.get();
            if (parent == boundary) {
                return false;
            }
            if (parent instanceof ForStmt
                    || parent instanceof ForEachStmt
                    || parent instanceof WhileStmt
                    || parent instanceof DoStmt) {
                return true;
            }
            current = parent.getParentNode();
        }
        return false;
    }

    private static boolean isInsideLambdaWithinMethod(Node node, MethodDeclaration boundary) {
        Optional<Node> current = node.getParentNode();
        while (current.isPresent()) {
            Node parent = current.get();
            if (parent == boundary) {
                return false;
            }
            if (parent instanceof LambdaExpr) {
                return true;
            }
            current = parent.getParentNode();
        }
        return false;
    }

    private static boolean isLikelyLoopIoCall(MethodCallExpr call) {
        String scopeLower =
                call.getScope()
                        .map(scope -> scope.toString().toLowerCase(Locale.ROOT))
                        .orElse("");
        if (LOOP_SCOPE_MARKERS.stream().anyMatch(scopeLower::contains)) {
            return true;
        }
        String methodLower = call.getNameAsString().toLowerCase(Locale.ROOT);
        return LOOP_METHOD_PREFIXES.stream().anyMatch(methodLower::startsWith);
    }

    private static boolean isDownstreamScope(String receiverName, String receiverType) {
        String nameLower = receiverName.toLowerCase(Locale.ROOT);
        if (LOOP_SCOPE_MARKERS.stream().anyMatch(nameLower::contains)) {
            return true;
        }
        return !receiverType.isEmpty() && containsAnyMarker(receiverType, DOWNSTREAM_TYPE_MARKERS);
    }

    private static boolean containsAnyMarker(String value, List<String> markers) {
        for (String marker : markers) {
            if (value.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    private static int startLine(Node node) {
        return node.getBegin().map(pos -> pos.line).orElse(1);
    }

    private static int endLine(Node node) {
        return node.getEnd().map(pos -> pos.line).orElse(startLine(node));
    }

    private static String extractCodeSlice(List<String> lines, int startLine) {
        if (lines.isEmpty()) {
            return "";
        }
        int safeStart = Math.max(1, Math.min(startLine, lines.size()));
        int from = Math.max(1, safeStart - 2);
        int to = Math.min(lines.size(), from + MAX_CODE_SLICE_LINES - 1);
        StringBuilder sb = new StringBuilder();
        for (int line = from; line <= to; line++) {
            if (line > from) {
                sb.append('\n');
            }
            sb.append(lines.get(line - 1));
        }
        return sb.toString();
    }

    private record RawFinding(
            FindingCategory category,
            FindingSeverity severity,
            String filePath,
            int startLine,
            int endLine,
            String rule,
            String message,
            String codeSlice,
            String recommendation) {

        AuditFinding toAuditFinding(String id) {
            return new AuditFinding(
                    id,
                    category,
                    severity,
                    filePath,
                    startLine,
                    endLine,
                    rule,
                    message,
                    codeSlice,
                    recommendation);
        }
    }
}
