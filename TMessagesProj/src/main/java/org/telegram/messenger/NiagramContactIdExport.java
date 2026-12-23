package org.telegram.messenger;

import android.content.Context;
import android.net.Uri;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.telegram.tgnet.TLRPC;

/** Exports current account contacts sorted by numeric ID (oldest first) via SAF using Rust row formatting. */
public final class NiagramContactIdExport {
    public static final int FORMAT_CSV = 0;
    public static final int FORMAT_TXT = 1;
    public static final int FORMAT_JSON = 2;

    public interface Callback {
        void done(int exportedCount, String error);
    }

    public static final class Row {
        public final long id;
        public final String name;
        public final String username;
        public final String phone;
        public final boolean premium;

        public Row(long id, String name, String username, String phone, boolean premium) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.username = username == null ? "" : username;
            this.phone = phone == null ? "" : phone;
            this.premium = premium;
        }
    }

    private NiagramContactIdExport() {}

    public static String mimeType(int format) {
        if (format == FORMAT_JSON) return "application/json";
        if (format == FORMAT_TXT) return "text/plain";
        return "text/csv";
    }

    public static String defaultFileName(int format, boolean roundOnly) {
        String prefix = roundOnly ? "niagram-round-id-contacts" : "niagram-contacts-by-id";
        String ext = format == FORMAT_JSON ? ".json" : format == FORMAT_TXT ? ".txt" : ".csv";
        return prefix + ext;
    }

    /** Captures a consistent snapshot of contacts on the UI thread (respecting account/lock boundaries). */
    public static ArrayList<Row> snapshot(int account, boolean roundOnly) {
        if (!NiagramContactFileImport.canOpen(account)) {
            return new ArrayList<>();
        }
        ContactsController contacts = ContactsController.getInstance(account);
        MessagesController messages = MessagesController.getInstance(account);
        long selfId = UserConfig.getInstance(account).getClientUserId();
        ArrayList<Row> rows = new ArrayList<>();
        HashSet<Long> seen = new HashSet<>();
        for (TLRPC.TL_contact contact : new ArrayList<>(contacts.contacts)) {
            if (contact == null || contact.user_id <= 0 || contact.user_id == selfId || !seen.add(contact.user_id)) {
                continue;
            }
            if (roundOnly && !NiagramContactsSort.isRoundId(contact.user_id)) {
                continue;
            }
            TLRPC.User user = messages.getUser(contact.user_id);
            String fullName = user != null ? UserObject.getUserName(user) : "";
            String username = user != null ? UserObject.getPublicUsername(user) : "";
            String phone = user != null && user.phone != null && !user.phone.isEmpty()
                    ? (user.phone.startsWith("+") ? user.phone : "+" + user.phone)
                    : "";
            boolean premium = user != null && user.premium;
            rows.add(new Row(contact.user_id, fullName, username == null ? "" : username, phone, premium));
        }
        if (roundOnly) {
            rows.sort((a, b) -> NiagramRustBridge.compareContactsByRoundId(a.id, b.id));
        } else {
            rows.sort((a, b) -> NiagramRustBridge.compareContactsByIdAge(a.id, b.id));
        }
        return rows;
    }

    /** Writes snapshot rows to the user-selected SAF URI off the UI thread, calling {@code callback} on UI. */
    public static void writeAsync(
            Context context,
            Uri uri,
            int format,
            List<Row> rows,
            NiagramContactFileImport.Scope scope,
            Callback callback) {
        final Context app = context.getApplicationContext();
        final ArrayList<Row> copy = new ArrayList<>(rows);
        Utilities.globalQueue.postRunnable(() -> {
            if (scope == null || !scope.current()) {
                AndroidUtilities.runOnUIThread(() -> callback.done(0, "Account or lock state changed."));
                return;
            }
            int written = 0;
            String err = null;
            try (OutputStream raw = app.getContentResolver().openOutputStream(uri, "w")) {
                if (raw == null) {
                    throw new IOException("Cannot open output stream");
                }
                try (BufferedWriter out = new BufferedWriter(new OutputStreamWriter(raw, StandardCharsets.UTF_8))) {
                    if (format == FORMAT_CSV) {
                        out.write('\uFEFF'); // UTF-8 BOM for clean Persian display in Excel
                        out.write("rank,id,digits,is_round,round_score,round_reason,name,username,phone,is_premium\n");
                    } else if (format == FORMAT_JSON) {
                        out.write("[\n");
                    }
                    for (int i = 0; i < copy.size(); i++) {
                        if (!scope.current()) {
                            throw new IOException("Account or lock state changed");
                        }
                        Row row = copy.get(i);
                        String line = NiagramRustBridge.formatContactExportRow(
                                format, i + 1, row.id, row.name, row.username, row.phone, row.premium);
                        out.write(line);
                        if (format == FORMAT_JSON && i + 1 < copy.size()) {
                            out.write(',');
                        }
                        out.write('\n');
                        written++;
                    }
                    if (format == FORMAT_JSON) {
                        out.write("]\n");
                    }
                    out.flush();
                }
            } catch (Exception ex) {
                err = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            }
            final int count = written;
            final String failure = err;
            AndroidUtilities.runOnUIThread(() -> callback.done(count, failure));
        });
    }
}
