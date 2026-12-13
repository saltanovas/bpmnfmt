package io.github.saltanovas.bpmnfmt.cli;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The files a command line names: files as given, and the matching files in folders.
 *
 * <p>
 * Folders are searched recursively, in a stable order. Hidden folders (whose name starts with a
 * dot, such as {@code .git}) are skipped. Patterns are globs matched against the path relative to
 * the folder that was given, with {@code /} between folders on every system; {@code **} crosses
 * folders. A file named directly on the command line is always processed.
 */
final class FileFinder {
    private static final List<String> DEFAULT_INCLUDE = List.of("{*.bpmn,**/*.bpmn}");

    private FileFinder() {}

    static List<Path> find(List<Path> paths, List<String> include, List<String> exclude) {
        Set<Path> result = new LinkedHashSet<>();
        for (Path path : paths) {
            if (Files.isDirectory(path)) {
                result.addAll(search(path, include.isEmpty() ? DEFAULT_INCLUDE : include, exclude));
            } else {
                result.add(path.normalize());
            }
        }
        return List.copyOf(result);
    }

    private static List<Path> search(Path folder, List<String> include, List<String> exclude) {
        List<PathMatcher> included = matchers(folder, include);
        List<PathMatcher> excluded = matchers(folder, exclude);
        List<Path> found = new ArrayList<>();
        try {
            Files.walkFileTree(folder, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
                    boolean isHidden = !dir.equals(folder)
                                       && dir.getFileName().toString().startsWith(".");
                    return isHidden ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    Path relative = folder.relativize(file);
                    if (
                        attributes.isRegularFile()
                        && included.stream().anyMatch(matcher -> matcher.matches(relative))
                        && excluded.stream().noneMatch(matcher -> matcher.matches(relative))
                    ) {
                        found.add(file.normalize());
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot search " + folder, e);
        }
        found.sort(null);
        return found;
    }

    private static List<PathMatcher> matchers(Path folder, List<String> globs) {
        return globs.stream()
            .map(glob -> folder.getFileSystem().getPathMatcher("glob:" + glob))
            .toList();
    }
}
