package org.telegram.messenger;

import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;
import java.util.ArrayList;

/** Outgoing opt-in spacing with UTF16 entity ranges; source offsets/lengths are never rewritten. */
public final class NiagramXfOutgoingText {
    public static final class Result {
        public final String text;
        public final ArrayList<TLRPC.MessageEntity> entities;
        public final boolean changed;
        private Result(String text, ArrayList<TLRPC.MessageEntity> entities, boolean changed) {
            this.text = text; this.entities = entities; this.changed = changed;
        }
    }
    private NiagramXfOutgoingText() {}

    /** Native caller retains all ordinary/forward/secret/send eligibility checks and per-send opt-in choice. */
    public static Result apply(String text, ArrayList<TLRPC.MessageEntity> entities, boolean enabled) {
        return apply(text, entities, enabled, 65536);
    }
    public static Result apply(String text, ArrayList<TLRPC.MessageEntity> entities, boolean enabled, int nativeLengthLimit) {
        Result original = new Result(text, entities, false);
        if (!enabled || text == null || text.isEmpty() || text.startsWith("/") || text.length() > 65536) return original;
        String spaced = NiagramXfPangu.spacingText(text);
        if (text.equals(spaced) || nativeLengthLimit <= 0 || spaced.length() > nativeLengthLimit) return original;
        if (entities == null || entities.isEmpty()) return new Result(spaced, entities, true);
        if (entities.size() > 1024) return original;
        int[] positions = insertionMap(text, spaced);
        // Donor quote/bracket normalization can remove characters; formatted text keeps its exact original in that case.
        if (positions == null) return original;
        ArrayList<TLRPC.MessageEntity> copies = new ArrayList<>(entities.size());
        long totalBytes = 0;
        try {
            for (TLRPC.MessageEntity entity : entities) {
                if (entity == null || entity.offset < 0 || entity.length < 0
                        || (long) entity.offset + entity.length > text.length()) return original;
                SerializedData output = new SerializedData(); byte[] bytes;
                try { entity.serializeToStream(output); bytes = output.toByteArray(); }
                finally { output.cleanup(); }
                totalBytes += bytes.length;
                if (bytes.length > 65536 || totalBytes > 1048576) return original;
                SerializedData input = new SerializedData(bytes); TLRPC.MessageEntity copy;
                try {
                    copy = TLRPC.MessageEntity.TLdeserialize(input, input.readInt32(true), true);
                    if (copy == null || copy.getClass() != entity.getClass() || input.remaining() != 0
                            || copy.offset != entity.offset || copy.length != entity.length) return original;
                } finally { input.cleanup(); }
                copy.offset = positions[entity.offset];
                copy.length = entity.length == 0 ? 0 : positions[entity.offset + entity.length - 1] + 1 - copy.offset;
                copies.add(copy);
            }
        } catch (Exception invalid) { return original; }
        return new Result(spaced, copies, true);
    }
    public static TLRPC.TL_textWithEntities apply(TLRPC.TL_textWithEntities value, boolean enabled, int nativeLengthLimit) {
        if (value == null) return null;
        Result result = apply(value.text, value.entities, enabled, nativeLengthLimit);
        if (!result.changed) return value;
        TLRPC.TL_textWithEntities copy = new TLRPC.TL_textWithEntities();
        copy.text = result.text;
        if (result.entities != null) copy.entities.addAll(result.entities);
        return copy;
    }
    /** Position of each original UTF16 code unit; only new U+2009 insertions are accepted. */
    static int[] insertionMap(String original, String changed) {
        int[] positions = new int[original.length() + 1]; int old = 0, next = 0;
        while (old < original.length()) {
            if (next >= changed.length()) return null;
            if (original.charAt(old) == changed.charAt(next)) positions[old++] = next++;
            else if (changed.charAt(next) == '\u2009') next++;
            else return null;
        }
        while (next < changed.length() && changed.charAt(next) == '\u2009') next++;
        if (next != changed.length()) return null;
        positions[old] = changed.length(); return positions;
    }
}
