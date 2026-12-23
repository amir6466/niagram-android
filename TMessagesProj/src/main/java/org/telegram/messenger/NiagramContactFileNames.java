package org.telegram.messenger;

/** One visible name policy shared by contact-file preview and its exact RPC payload. */
public final class NiagramContactFileNames {
    private NiagramContactFileNames() {}

    /** Parsed entries already contain trimmed, non-null names and a canonical phone. */
    public static String firstName(NiagramContactFileParser.Entry entry) {
        return entry.firstName.isEmpty() && entry.lastName.isEmpty() ? entry.phone : entry.firstName;
    }

    public static String displayName(NiagramContactFileParser.Entry entry) {
        String first=firstName(entry),last=entry.lastName;
        if(first.isEmpty())return last;
        return last.isEmpty()?first:first+" "+last;
    }
}
