package io.github.saltanovas.bpmnfmt.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFileAttributeView;

/** Replaces files so that a crash or a full disk never leaves a half-written file behind. */
final class SafeFiles {
    private SafeFiles() {}

    /**
     * Writes the bytes to a new file next to the target, then moves it over the target in one step.
     * A link is followed, so the file it points to is replaced, not the link. The file keeps its
     * permissions where the system has POSIX permissions.
     */
    static void replace(Path file, byte[] bytes) throws IOException {
        Path target = file.toRealPath();
        Path temporary = Files
            .createTempFile(target.getParent(), "." + target.getFileName() + ".", ".tmp");
        try {
            Files.write(temporary, bytes);
            if (Files.getFileAttributeView(target, PosixFileAttributeView.class) != null) {
                Files.setPosixFilePermissions(temporary, Files.getPosixFilePermissions(target));
            }
            Files.move(
                temporary,
                target,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            );
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
