package com.hexaforge.adapters.sandbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SafePatchPathValidatorTest {

    @TempDir
    Path tempDir;

    private final SafePatchPathValidator validator = new SafePatchPathValidator();

    @Test
    void acceptsValidRelativePathWithinTargetRoot() throws IOException {
        Path realRoot = tempDir.toRealPath();
        Files.createDirectories(realRoot.resolve("src/main/java"));

        Path resolved = validator.validateTargetPath(tempDir, "src/main/java/OrderService.java");
        assertThat(resolved).isEqualTo(realRoot.resolve("src/main/java/OrderService.java"));
        assertThat(resolved.startsWith(realRoot)).isTrue();
    }

    @Test
    void rejectsTraversalDotGitAbsoluteDriveLetterAndNullBytePaths() {
        for (String malicious : List.of(
            "../secret",
            "src/../../secret.txt",
            ".git/config",
            ".git\\HEAD",
            "nested/.git/hooks/post-checkout",
            "/etc/passwd",
            "\\Windows\\System32\\drivers\\etc\\hosts",
            "C:\\Windows\\win.ini",
            "D:/secrets/key.pem",
            "src/OrderService.java\0.txt"
        )) {
            assertThatThrownBy(() -> validator.validateTargetPath(tempDir, malicious))
                .as("Should reject malicious path: %s", malicious)
                .isInstanceOf(SecurityException.class);
        }
    }

    @Test
    void parsesAndValidatesUnifiedDiffHeadersSkippingDevNull() {
        String unifiedDiff = """
            --- /dev/null
            +++ b/src/main/java/NewPort.java\t2026-12-23 18:00:00
            @@ -0,0 +1,3 @@
            +package com.example;
            --- a/src/main/java/OrderService.java
            +++ b/src/main/java/OrderService.java
            @@ -1,1 +1,1 @@
            -old
            +new
            """;

        List<String> paths = validator.extractAndValidateUnifiedDiffPaths(tempDir, unifiedDiff);
        assertThat(paths).containsExactly(
            "src/main/java/NewPort.java",
            "src/main/java/OrderService.java"
        );
    }

    @Test
    void rejectsMaliciousPathInsideUnifiedDiffHeader() {
        String maliciousDiff = """
            --- a/src/main/java/OrderService.java
            +++ b/../../.ssh/authorized_keys
            @@ -1,1 +1,1 @@
            -a
            +ssh-rsa AAAA
            """;

        assertThatThrownBy(() -> validator.extractAndValidateUnifiedDiffPaths(tempDir, maliciousDiff))
            .isInstanceOf(SecurityException.class);
    }
}
