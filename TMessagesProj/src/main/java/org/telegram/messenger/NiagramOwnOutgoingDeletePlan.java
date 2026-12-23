package org.telegram.messenger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

/** Resilient collection of exact, scoped outgoing message IDs from search/history scans. */
final class NiagramOwnOutgoingDeletePlan {
    static final int PAGE_SIZE = 100;

    enum PeerKind { PRIVATE, BASIC_GROUP, SUPERGROUP }

    enum Audience { THIS_ACCOUNT, EVERYONE }

    enum Status { SCANNING, COMPLETE, EMPTY, ABORTED }

    static final class Scope {
        final int account;
        final long ownerId;
        final int loginTime;
        final PeerKind peerKind;
        final long dialogId;
        final Audience audience;

        Scope(int account, long ownerId, int loginTime, PeerKind peerKind, long dialogId, Audience audience) {
            if (account < 0 || ownerId <= 0 || loginTime <= 0 || peerKind == null || audience == null
                    || (peerKind == PeerKind.PRIVATE ? dialogId <= 0 || dialogId == ownerId : dialogId >= 0)
                    || peerKind == PeerKind.SUPERGROUP && audience != Audience.EVERYONE) {
                throw new IllegalArgumentException("Invalid own-message search scope");
            }
            this.account = account;
            this.ownerId = ownerId;
            this.loginTime = loginTime;
            this.peerKind = peerKind;
            this.dialogId = dialogId;
            this.audience = audience;
        }
    }

    static final class Row {
        final int id;
        final PeerKind peerKind;
        final long dialogId;
        final long authorId;
        final boolean outgoing;
        final boolean eligibleForMe;
        final boolean eligibleForEveryone;

        Row(int id, PeerKind peerKind, long dialogId, long authorId, boolean outgoing,
            boolean eligibleForMe, boolean eligibleForEveryone) {
            this.id = id;
            this.peerKind = peerKind;
            this.dialogId = dialogId;
            this.authorId = authorId;
            this.outgoing = outgoing;
            this.eligibleForMe = eligibleForMe;
            this.eligibleForEveryone = eligibleForEveryone;
        }
    }

    static final class Snapshot {
        final List<Integer> idsForMe;
        final List<Integer> idsForEveryone;
        final int skipped;
        final boolean inexact;

        Snapshot(List<Integer> idsForMe, List<Integer> idsForEveryone, int skipped, boolean inexact) {
            this.idsForMe = Collections.unmodifiableList(new ArrayList<>(idsForMe));
            this.idsForEveryone = Collections.unmodifiableList(new ArrayList<>(idsForEveryone));
            this.skipped = skipped;
            this.inexact = inexact;
        }

        boolean isEmpty() {
            return idsForMe.isEmpty() && idsForEveryone.isEmpty();
        }
    }

    private final Scope scope;
    private final ArrayList<Integer> forMe = new ArrayList<>();
    private final ArrayList<Integer> forEveryone = new ArrayList<>();
    private final HashSet<Integer> seenIds = new HashSet<>();
    private Status status = Status.SCANNING;
    private int nextOffset;
    private int rowsSeen;
    private int skipped;
    private boolean inexactSeen;

    NiagramOwnOutgoingDeletePlan(Scope scope) {
        this.scope = scope;
    }

    int nextOffset() {
        return nextOffset;
    }

    int rowsSeen() {
        return rowsSeen;
    }

    int eligibleCount() {
        return scope.peerKind == PeerKind.SUPERGROUP ? forEveryone.size() : forMe.size();
    }

    int skippedCount() {
        return skipped;
    }

    boolean wasInexact() {
        return inexactSeen;
    }

    Status accept(int offset, boolean inexact, List<Row> rows, int pageMinId, boolean morePossible) {
        if (status != Status.SCANNING) return status;
        if (offset != nextOffset || rows == null) return cancel();
        if (inexact) inexactSeen = true;

        int minSeen = nextOffset == 0 ? Integer.MAX_VALUE : nextOffset;
        boolean madeProgress = false;
        for (Row row : rows) {
            if (row == null || row.id <= 0) {
                continue;
            }
            if (row.id < minSeen) {
                minSeen = row.id;
                madeProgress = true;
            }
            if (!seenIds.add(row.id)) {
                continue;
            }
            rowsSeen++;
            if (row.peerKind != scope.peerKind || row.dialogId != scope.dialogId
                    || row.authorId != scope.ownerId || !row.outgoing) {
                skipped++;
                continue;
            }
            if (row.eligibleForMe) {
                forMe.add(row.id);
                if (row.eligibleForEveryone) {
                    forEveryone.add(row.id);
                }
            } else if (row.eligibleForEveryone) {
                forEveryone.add(row.id);
            } else {
                skipped++;
            }
        }
        if (pageMinId > 0 && pageMinId < minSeen) {
            minSeen = pageMinId;
            madeProgress = true;
        }
        // History fallback filters to owned rows before accept(), so an empty `rows` page can still
        // contain ordinary messages that advanced the cursor; only stop when the page made no progress.
        if (!morePossible || !madeProgress || minSeen == Integer.MAX_VALUE) {
            status = (forMe.isEmpty() && forEveryone.isEmpty()) ? Status.EMPTY : Status.COMPLETE;
            return status;
        }
        nextOffset = minSeen;
        return status;
    }

    Snapshot snapshot() {
        return status == Status.COMPLETE || status == Status.EMPTY
                ? new Snapshot(forMe, forEveryone, skipped, inexactSeen)
                : null;
    }

    Status cancel() {
        status = Status.ABORTED;
        forMe.clear();
        forEveryone.clear();
        seenIds.clear();
        return status;
    }
}
