package org.telegram.messenger;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/** One supported contact file in a ZIP. Member names never become filesystem paths. */
final class NiagramContactArchive {
    static final long MAX_ARCHIVE_BYTES = 256L << 20;
    private static final long MAX_MEMBER_BYTES = 512L << 20;

    private NiagramContactArchive() {}

    private static NiagramContactFileParser.ParseFailure failure(NiagramContactFileParser.Code code) {
        return new NiagramContactFileParser.ParseFailure(code, 0);
    }

    private static int u16(byte[] data, int p) {
        return (data[p] & 255) | ((data[p + 1] & 255) << 8);
    }

    private static long u32(byte[] data, int p) {
        return u16(data, p) | ((long) u16(data, p + 2) << 16);
    }

    // ZipFile indexes its central directory on construction. Bound that allocation first.
    private static void checkDirectory(File archive) throws IOException {
        try (RandomAccessFile input = new RandomAccessFile(archive, "r")) {
            long size = input.length();
            byte[] tail = new byte[(int) Math.min(size, 22 + 65535)];
            input.seek(size - tail.length);
            input.readFully(tail);
            for (int p = tail.length - 22; p >= 0; p--) {
                if (u32(tail, p) != 0x06054b50L || p + 22 + u16(tail, p + 20) != tail.length) continue;
                if (u16(tail, p + 4) != 0 || u16(tail, p + 6) != 0) break;
                int count = u16(tail, p + 10);
                if (u16(tail, p + 8) != count) break;
                if (count != 1) throw failure(NiagramContactFileParser.Code.ARCHIVE_CONTENTS);
                long directoryBytes = u32(tail, p + 12);
                long directoryOffset = u32(tail, p + 16);
                // One central header plus its three unsigned 16-bit variable fields.
                if (directoryBytes < 46 || directoryBytes > 46L + 3L * 65535
                        || directoryOffset + directoryBytes != size - tail.length + p) break;
                byte[] header = new byte[46];
                input.seek(directoryOffset);
                input.readFully(header);
                if (u32(header, 0) != 0x02014b50L || u32(header, 42) != 0
                        || directoryBytes != 46L + u16(header, 28) + u16(header, 30) + u16(header, 32)) break;
                // Check that exactly one local data record ends at the central directory.
                byte[] local = new byte[30];
                input.seek(0);
                input.readFully(local);
                long payloadEnd = 30L + u16(local, 26) + u16(local, 28) + u32(header, 20);
                long descriptorBytes = directoryOffset - payloadEnd;
                if (u32(local, 0) != 0x04034b50L || u16(local, 6) != u16(header, 8)
                        || u16(local, 8) != u16(header, 10)) break;
                if ((u16(local, 6) & 8) == 0 ? descriptorBytes != 0
                        : descriptorBytes != 12 && descriptorBytes != 16) break;
                return;
            }
        }
        throw failure(NiagramContactFileParser.Code.INVALID_ARCHIVE);
    }

    static String unpack(File archive, File member, BooleanSupplier cancel) throws IOException {
        NiagramContactFileParser.check(cancel);
        try {
            checkDirectory(archive);
            try (ZipFile directory = new ZipFile(archive);
                 ZipInputStream stream = new ZipInputStream(new BufferedInputStream(new FileInputStream(archive)))) {
                if (directory.size() != 1) throw failure(NiagramContactFileParser.Code.ARCHIVE_CONTENTS);
                ZipEntry entry = directory.entries().nextElement();
                String name = entry.getName().toLowerCase(Locale.ROOT);
                if (name.startsWith("/") || name.indexOf('\\') >= 0 || ("/" + name + "/").contains("/../")
                        || name.indexOf(':') >= 0 || entry.isDirectory() || !(name.endsWith(".vcf") || name.endsWith(".csv")
                        || name.endsWith(".txt") || name.endsWith(".xlsx"))) {
                    throw failure(NiagramContactFileParser.Code.ARCHIVE_CONTENTS);
                }
                if (entry.getSize() > MAX_MEMBER_BYTES) throw failure(NiagramContactFileParser.Code.ARCHIVE_SIZE);
                ZipEntry local = stream.getNextEntry();
                if (entry.getSize() < 0 || local == null || !entry.getName().equals(local.getName())) {
                    throw failure(NiagramContactFileParser.Code.INVALID_ARCHIVE);
                }
                CRC32 crc = new CRC32();
                NiagramContactFileParser.copy(new CheckedInputStream(stream, crc), member, cancel,
                        entry.getSize(), NiagramContactFileParser.Code.INVALID_ARCHIVE);
                if (crc.getValue() != entry.getCrc() || member.length() != entry.getSize()
                        || stream.getNextEntry() != null) throw failure(NiagramContactFileParser.Code.INVALID_ARCHIVE);
                return name;
            }
        } catch (EOFException | ZipException | IllegalArgumentException invalid) {
            throw failure(NiagramContactFileParser.Code.INVALID_ARCHIVE);
        }
    }
}
