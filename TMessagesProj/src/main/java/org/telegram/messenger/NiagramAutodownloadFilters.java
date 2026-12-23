package org.telegram.messenger;

import android.content.SharedPreferences;

import org.telegram.tgnet.TLRPC;

import java.util.Locale;
import java.util.regex.Pattern;

public final class NiagramAutodownloadFilters {
    public static final String SKIP_WINDOWS_EXECUTABLES = "NIAGRAM_SKIP_WINDOWS_EXECUTABLE_AUTODOWNLOAD";
    public static final String SKIP_ARCHIVES = "NIAGRAM_SKIP_ARCHIVE_AUTODOWNLOAD";
    static final int WINDOWS_EXECUTABLES = 1;
    static final int ARCHIVES = 2;
    private static final Pattern SPLIT_VOLUME = Pattern.compile("[0-9]{3}");

    private NiagramAutodownloadFilters() {}

    static int activeRules(int account) {
        SharedPreferences preferences = NiagramConfig.account(account);
        return (preferences.getBoolean(SKIP_WINDOWS_EXECUTABLES, false) ? WINDOWS_EXECUTABLES : 0)
                | (preferences.getBoolean(SKIP_ARCHIVES, false) ? ARCHIVES : 0);
    }

    static boolean blocks(int rules, TLRPC.Document document) {
        return rules != 0 && document != null
                && blocks(rules, FileLoader.getDocumentFileName(document), document.mime_type);
    }

    static boolean blocks(int rules, String filename, String mimeType) {
        if (rules == 0) {
            return false;
        }
        String name = filename == null ? "" : filename.trim().toLowerCase(Locale.ROOT);
        String mime = mimeType == null ? "" : mimeType;
        int mimeParameters = mime.indexOf(';');
        if (mimeParameters >= 0) {
            mime = mime.substring(0, mimeParameters);
        }
        mime = mime.trim().toLowerCase(Locale.ROOT);
        String extension = extension(name);
        return (rules & WINDOWS_EXECUTABLES) != 0 && isWindowsExecutable(extension, mime)
                || (rules & ARCHIVES) != 0 && isArchive(name, extension, mime);
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(dot + 1) : "";
    }

    private static boolean isWindowsExecutable(String extension, String mime) {
        switch (mime) {
            case "application/vnd.microsoft.portable-executable":
            case "application/vnd.microsoft.windows-installer":
            case "application/x-msdownload":
            case "application/x-msi":
            case "application/x-ms-installer":
            case "application/x-msdos-program":
            case "application/x-dosexec":
            case "application/x-ms-dos-executable":
                return true;
        }
        switch (extension) {
            case "exe":
            case "msi":
            case "msp":
            case "com":
            case "scr":
            case "dll":
            case "cpl":
            case "ocx":
                return true;
            default:
                return false;
        }
    }

    private static boolean isArchive(String name, String extension, String mime) {
        switch (mime) {
            case "application/zip":
            case "application/x-zip":
            case "application/x-zip-compressed":
                // Office files, application packages and ebooks can use a ZIP container.
                return !isZipBasedDocument(extension);
            case "application/vnd.rar":
            case "application/x-rar":
            case "application/x-rar-compressed":
            case "application/x-7z-compressed":
            case "application/x-tar":
            case "application/x-compressed-tar":
            case "application/gzip":
            case "application/x-gzip":
            case "application/x-bzip":
            case "application/x-bzip2":
            case "application/x-bzip-compressed-tar":
            case "application/x-xz":
            case "application/x-xz-compressed-tar":
            case "application/zstd":
            case "application/x-zstd":
            case "application/x-lz4":
            case "application/x-lzma":
            case "application/x-lzip":
            case "application/x-cpio":
            case "application/x-archive":
            case "application/vnd.ms-cab-compressed":
                return true;
        }
        return isArchiveExtension(extension) || SPLIT_VOLUME.matcher(extension).matches()
                && isArchiveExtension(extension(name.substring(0, name.lastIndexOf('.'))));
    }

    private static boolean isArchiveExtension(String extension) {
        switch (extension) {
            case "zip":
            case "zipx":
            case "rar":
            case "7z":
            case "tar":
            case "gz":
            case "tgz":
            case "bz":
            case "bz2":
            case "tbz":
            case "tbz2":
            case "xz":
            case "txz":
            case "zst":
            case "tzst":
            case "lz":
            case "lzma":
            case "lz4":
            case "cab":
            case "arc":
            case "cpio":
                return true;
            default:
                return false;
        }
    }

    private static boolean isZipBasedDocument(String extension) {
        switch (extension) {
            case "apk":
            case "apks":
            case "xapk":
            case "aab":
            case "jar":
            case "war":
            case "ear":
            case "docx":
            case "docm":
            case "xlsx":
            case "xlsm":
            case "pptx":
            case "pptm":
            case "odt":
            case "ods":
            case "odp":
            case "epub":
            case "tgs":
                return true;
            default:
                return false;
        }
    }
}
