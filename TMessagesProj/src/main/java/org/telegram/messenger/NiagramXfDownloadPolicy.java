package org.telegram.messenger;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Filename-only automatic-download opt-ins; explicit native user downloads stay separate. */
public final class NiagramXfDownloadPolicy {
    private static final Set<String> EXECUTABLE = new HashSet<>(Arrays.asList(
            "cmd", "bat", "com", "exe", "lnk", "msi", "ps1", "reg", "vb", "vbe", "vbs", "vbscript"));
    private static final Set<String> ARCHIVE = new HashSet<>(Arrays.asList(
            "apk", "zip", "7z", "tar", "gz", "zst", "iso", "xz", "lha", "lzh"));
    private NiagramXfDownloadPolicy() {}
    public static boolean suppressAutomatic(String filename) {
        boolean executable = NiagramXfConfig.globalBool("Win32ExecutableFiles", false);
        boolean archive = NiagramXfConfig.globalBool("ArchiveFiles", false);
        if ((!executable && !archive) || filename == null || filename.isEmpty()) return false;
        int dot = filename.lastIndexOf('.');
        if (dot < 0) return false;
        String extension = filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        return executable && EXECUTABLE.contains(extension) || archive && ARCHIVE.contains(extension);
    }
}
