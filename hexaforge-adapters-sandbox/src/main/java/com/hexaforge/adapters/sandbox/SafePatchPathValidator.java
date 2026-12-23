package com.hexaforge.adapters.sandbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Validates unified diff patch target paths against canonical target root boundaries
 * and blocks path traversal, absolute paths, drive prefixes, null bytes, and {@code .git} targets.
 */
public class SafePatchPathValidator {

    private static final String OLD_FILE_PREFIX = "--- ";
    private static final String NEW_FILE_PREFIX = "+++ ";
    private static final String DEV_NULL = "/dev/null";

    public Path validateTargetPath(Path targetRoot, String patchPath) {
        Objects.requireNonNull(targetRoot, "targetRoot must not be null");
        if (patchPath == null || patchPath.isBlank()) {
            throw new SecurityException("Patch path must not be null or blank");
        }
        if (patchPath.indexOf('\0') >= 0) {
            throw new SecurityException("Null byte is not allowed in patch path");
        }
        if (patchPath.startsWith("/") || patchPath.startsWith("\\")) {
            throw new SecurityException("Absolute patch path is not allowed: " + patchPath);
        }
        if (hasWindowsDrivePrefix(patchPath)) {
            throw new SecurityException("Windows drive letter is not allowed in patch path: " + patchPath);
        }
        if (Path.of(patchPath).isAbsolute()) {
            throw new SecurityException("Absolute patch path is not allowed: " + patchPath);
        }

        String[] segments = patchPath.replace('\\', '/').split("/");
        for (String segment : segments) {
            if ("..".equals(segment)) {
                throw new SecurityException("Path traversal ('..') is not allowed in patch path: " + patchPath);
            }
            if (".git".equalsIgnoreCase(segment)) {
                throw new SecurityException("Targeting .git metadata is not allowed: " + patchPath);
            }
        }

        Path realRoot = resolveRealRoot(targetRoot);
        Path normalized = realRoot.resolve(patchPath).normalize();
        if (!normalized.startsWith(realRoot)) {
            throw new SecurityException("Patch path escapes target root: " + patchPath);
        }

        verifyExistingAncestorContainment(realRoot, normalized, patchPath);
        return normalized;
    }

    public List<String> extractAndValidateUnifiedDiffPaths(Path targetRoot, String unifiedDiff) {
        Objects.requireNonNull(targetRoot, "targetRoot must not be null");
        if (unifiedDiff == null || unifiedDiff.isBlank()) {
            return List.of();
        }

        Set<String> validatedPaths = new LinkedHashSet<>();
        String[] lines = unifiedDiff.split("\\R");
        for (String line : lines) {
            if (line.startsWith(OLD_FILE_PREFIX)) {
                String candidate = extractHeaderPath(line.substring(OLD_FILE_PREFIX.length()), "a/");
                if (candidate != null) {
                    validateTargetPath(targetRoot, candidate);
                    validatedPaths.add(candidate);
                }
            } else if (line.startsWith(NEW_FILE_PREFIX)) {
                String candidate = extractHeaderPath(line.substring(NEW_FILE_PREFIX.length()), "b/");
                if (candidate != null) {
                    validateTargetPath(targetRoot, candidate);
                    validatedPaths.add(candidate);
                }
            }
        }
        return List.copyOf(validatedPaths);
    }

    private static String extractHeaderPath(String rawHeaderValue, String gitPrefix) {
        String raw = rawHeaderValue;
        int tabIdx = raw.indexOf('\t');
        if (tabIdx >= 0) {
            raw = raw.substring(0, tabIdx);
        }
        raw = raw.trim();
        if (raw.isEmpty() || DEV_NULL.equals(raw)) {
            return null;
        }
        if (raw.startsWith(gitPrefix)) {
            return raw.substring(gitPrefix.length());
        }
        return raw;
    }

    private static boolean hasWindowsDrivePrefix(String path) {
        return path.length() >= 2
            && Character.isLetter(path.charAt(0))
            && path.charAt(1) == ':';
    }

    private static Path resolveRealRoot(Path targetRoot) {
        try {
            return targetRoot.toRealPath();
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to resolve canonical target root: " + targetRoot, ex);
        }
    }

    private static void verifyExistingAncestorContainment(
        Path realRoot,
        Path normalizedTarget,
        String originalPatchPath
    ) {
        Path cursor = normalizedTarget;
        while (cursor != null && !Files.exists(cursor)) {
            cursor = cursor.getParent();
        }
        if (cursor == null) {
            throw new SecurityException("No existing ancestor within target root for: " + originalPatchPath);
        }
        try {
            Path realAncestor = cursor.toRealPath();
            if (!realAncestor.startsWith(realRoot)) {
                throw new SecurityException("Canonical path escapes target root: " + originalPatchPath);
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to resolve canonical path for: " + originalPatchPath, ex);
        }
    }
}
