package com.hexaforge.adapters.analysis;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Safely walks Java source files under a target root while enforcing canonical path containment,
 * directory exclusions, and file size limits.
 */
public final class SafeSourceWalker {

    public static final long MAX_FILE_SIZE_BYTES = 2L * 1024L * 1024L;

    private static final Set<String> SKIPPED_DIRECTORIES = Set.of("target", ".git", ".mvn", "node_modules");

    private SafeSourceWalker() {
    }

    /**
     * Collects all readable {@code .java} files under {@code targetDirectory}, skipping build/VCS/test
     * directories, files larger than 2 MB, and any symlink escaping {@code targetDirectory}.
     */
    public static List<Path> walkJavaFiles(Path targetDirectory) throws IOException {
        Objects.requireNonNull(targetDirectory, "targetDirectory must not be null");
        if (!Files.isDirectory(targetDirectory)) {
            throw new IllegalArgumentException("targetDirectory is not a directory: " + targetDirectory);
        }

        Path realRoot = targetDirectory.toRealPath();
        List<Path> collected = new ArrayList<>();

        Files.walkFileTree(
                realRoot,
                new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs)
                            throws IOException {
                        if (dir.equals(realRoot)) {
                            return FileVisitResult.CONTINUE;
                        }
                        if (!isWithinRoot(dir, realRoot)) {
                            return FileVisitResult.SKIP_SUBTREE;
                        }
                        if (shouldSkipDirectory(realRoot, dir)) {
                            return FileVisitResult.SKIP_SUBTREE;
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                            throws IOException {
                        if (!file.getFileName().toString().endsWith(".java")) {
                            return FileVisitResult.CONTINUE;
                        }
                        if (!Files.isRegularFile(file) || !isWithinRoot(file, realRoot)) {
                            return FileVisitResult.CONTINUE;
                        }
                        Path realFile = file.toRealPath();
                        if (Files.size(realFile) > MAX_FILE_SIZE_BYTES) {
                            return FileVisitResult.CONTINUE;
                        }
                        collected.add(realFile);
                        return FileVisitResult.CONTINUE;
                    }
                });

        collected.sort(Comparator.comparing(path -> toUnixPath(realRoot.relativize(path))));
        return List.copyOf(collected);
    }

    /**
     * Returns the normalized forward-slash relative path from {@code realRoot} to {@code file}.
     */
    public static String relativeUnixPath(Path realRoot, Path file) {
        return toUnixPath(realRoot.relativize(file));
    }

    private static boolean shouldSkipDirectory(Path realRoot, Path dir) {
        String name = dir.getFileName().toString();
        if (SKIPPED_DIRECTORIES.contains(name)) {
            return true;
        }
        String rel = toUnixPath(realRoot.relativize(dir));
        return rel.equals("src/test") || rel.endsWith("/src/test");
    }

    private static boolean isWithinRoot(Path candidate, Path realRoot) {
        try {
            return candidate.toRealPath().startsWith(realRoot);
        } catch (IOException ex) {
            return false;
        }
    }

    private static String toUnixPath(Path path) {
        return path.toString().replace('\\', '/');
    }
}
