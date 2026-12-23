package org.telegram.messenger;

import java.util.Collection;
import java.util.Collections;
import java.util.NavigableSet;
import java.util.TreeSet;

/** Immutable canonical identity/allowlist. Never changes Telegram's stored dialogs or messages. */
public final class NiagramRestrictedPolicy {
    public static final int MAX_IDS = 4096;
    public final int account, login;
    public final long owner, revision;
    private final NavigableSet<Long> dialogs;
    private final NavigableSet<Integer> saved;

    public NiagramRestrictedPolicy(int account, long owner, int login, long revision,
            Collection<Long> dialogs, Collection<Integer> saved) {
        if (account < 0 || owner <= 0 || login < 0 || revision <= 0 || dialogs == null || saved == null
                || dialogs.size() > MAX_IDS || saved.size() > MAX_IDS) throw new IllegalArgumentException("Restricted policy identity/size");
        TreeSet<Long> dialogCopy = new TreeSet<>();
        for (Long id : dialogs) {
            if (id == null || id == 0) throw new IllegalArgumentException("Canonical dialog required");
            if (id != owner) dialogCopy.add(id); // Self never grants the entire Saved history.
        }
        TreeSet<Integer> savedCopy = new TreeSet<>();
        for (Integer id : saved) {
            if (id == null || id <= 0) throw new IllegalArgumentException("Positive Saved message required");
            savedCopy.add(id);
        }
        this.account = account; this.owner = owner; this.login = login; this.revision = revision;
        this.dialogs = Collections.unmodifiableNavigableSet(dialogCopy);
        this.saved = Collections.unmodifiableNavigableSet(savedCopy);
    }

    public boolean owns(int account, long owner, int login) {
        return this.account == account && this.owner == owner && this.login == login;
    }
    public boolean canViewDialog(long dialog) { return dialog == owner ? !saved.isEmpty() : dialogs.contains(dialog); }
    public boolean canViewMessage(long dialog, int mid) {
        return dialog == owner ? mid > 0 && saved.contains(mid) : canViewDialog(dialog);
    }
    public boolean canWriteDialog(long dialog) { return dialog == owner ? !saved.isEmpty() : dialogs.contains(dialog); }
    public NavigableSet<Long> dialogs() { return dialogs; }
    public NavigableSet<Integer> savedIds() { return saved; }
}
