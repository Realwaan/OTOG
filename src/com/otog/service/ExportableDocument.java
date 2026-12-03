package com.otog.service;

import com.otog.exception.WalletException;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;

/**
 * Structural Bridge Abstraction representing a file-persisted document whose serialization
 * implementation is delegated to a pluggable {@link DocumentFormat}.
 */
public abstract class ExportableDocument {

    protected static final long MAX_IMPORT_FILE_BYTES = 10L * 1024L * 1024L;

    @FunctionalInterface
    protected interface BufferedWriterConsumer {
        void accept(BufferedWriter writer) throws IOException;
    }

    protected final DocumentFormat format;

    protected ExportableDocument(DocumentFormat format) {
        this.format = Objects.requireNonNull(format, "DocumentFormat bridge implementor cannot be null");
    }

    public DocumentFormat getFormat() {
        return format;
    }

    protected static void ensureParentDirectory(Path targetFile) throws IOException {
        Path parent = targetFile.toAbsolutePath().normalize().getParent();
        if (parent != null && !Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectories(parent);
        }
    }

    protected static Path validateAndNormalizePath(Path path, String label, boolean forWrite) {
        if (path == null) {
            throw new WalletException(label + " file path is required.");
        }
        for (Path segment : path) {
            if ("..".equals(segment.toString())) {
                throw new WalletException(label + " file path must not contain parent directory traversal ('..'): " + path);
            }
        }
        Path normalized = path.toAbsolutePath().normalize();
        if (normalized.getFileName() == null) {
            throw new WalletException(label + " file path must include a file name: " + normalized);
        }
        if (Files.isSymbolicLink(normalized)) {
            throw new WalletException(label + " file path must not be a symbolic link: " + normalized);
        }
        if (Files.isDirectory(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new WalletException(label + " path must be a regular file, not a directory: " + normalized);
        }
        if (forWrite) {
            if (Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
                throw new WalletException(label + " target path is not a regular file: " + normalized);
            }
            Path parent = normalized.getParent();
            if (parent != null && Files.exists(parent, LinkOption.NOFOLLOW_LINKS)
                    && !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) {
                throw new WalletException(label + " parent path is not a directory: " + parent);
            }
        }
        return normalized;
    }

    protected static Path requireWritableFile(Path targetFile, String label) {
        return validateAndNormalizePath(targetFile, label, true);
    }

    protected static Path requireExistingFile(Path sourceFile, String label) {
        Path normalized = validateAndNormalizePath(sourceFile, label, false);
        if (!Files.exists(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new WalletException(label + " file does not exist: " + normalized);
        }
        if (!Files.isRegularFile(normalized, LinkOption.NOFOLLOW_LINKS)) {
            throw new WalletException(label + " path is not a regular file: " + normalized);
        }
        try {
            long size = Files.size(normalized);
            if (size == 0L) {
                throw new WalletException(label + " file is empty: " + normalized);
            }
            if (size > MAX_IMPORT_FILE_BYTES) {
                throw new WalletException(label + " file exceeds maximum supported size: " + normalized);
            }
        } catch (IOException ex) {
            throw new WalletException("Failed to inspect " + label.toLowerCase() + " file: " + ex.getMessage(), ex);
        }
        return normalized;
    }

    protected static void writeAtomically(Path normalizedTarget, BufferedWriterConsumer writerAction) throws IOException {
        ensureParentDirectory(normalizedTarget);
        Path parent = normalizedTarget.getParent();
        Path tempFile = Files.createTempFile(parent, "." + normalizedTarget.getFileName() + ".", ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(tempFile, StandardCharsets.UTF_8)) {
                writerAction.accept(writer);
            }
            try {
                Files.move(tempFile, normalizedTarget,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tempFile, normalizedTarget, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException ex) {
            try {
                Files.deleteIfExists(tempFile);
            } catch (IOException cleanupEx) {
                ex.addSuppressed(cleanupEx);
            }
            throw ex;
        }
    }
}
