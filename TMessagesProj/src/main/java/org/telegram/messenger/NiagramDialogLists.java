package org.telegram.messenger;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.IntFunction;
import java.util.function.LongPredicate;
import org.telegram.tgnet.TLRPC;

/** Display lists for BGram's hidden area. Raw controller/history arrays stay intact. */
public final class NiagramDialogLists {
    private static final AccountCache[] accounts = new AccountCache[NiagramAccounts.CAPACITY];

    private static final class AccountCache {
        final long owner;
        final IdentityHashMap<ArrayList<TLRPC.Dialog>, Projection[]> sources = new IdentityHashMap<>();
        AccountCache(long owner) { this.owner = owner; }
    }
    private static final class Projection {
        final TLRPC.Dialog[] input;
        final long[] ids;
        final ArrayList<TLRPC.Dialog> display;
        Projection(ArrayList<TLRPC.Dialog> next) {
            input = next.toArray(new TLRPC.Dialog[0]);
            ids = new long[input.length];
            for (int i = 0; i < input.length; i++) ids[i] = input[i].id;
            display = new ArrayList<>(next);
        }
        boolean same(ArrayList<TLRPC.Dialog> next) {
            if (input.length != next.size()) return false;
            for (int i = 0; i < input.length; i++) if (input[i] != next.get(i) || ids[i] != next.get(i).id) return false;
            return true;
        }
    }

    private NiagramDialogLists() {}

    public static synchronized ArrayList<TLRPC.Dialog> project(int account, ArrayList<TLRPC.Dialog> source,
            boolean hiddenOnly, IntFunction<ArrayList<TLRPC.Dialog>> folders) {
        return project(account, source, hiddenOnly, folders, null);
    }

    public static synchronized ArrayList<TLRPC.Dialog> project(int account, ArrayList<TLRPC.Dialog> source,
            boolean hiddenOnly, IntFunction<ArrayList<TLRPC.Dialog>> folders, LongPredicate excluded) {
        NiagramAccounts.requireSlot(account);
        UserConfig config = UserConfig.getInstance(account);
        if (source == null || !config.isClientActivated() || config.getClientUserId() <= 0) return new ArrayList<>();
        Set<String> hidden;
        try { hidden = NiagramDialogFlags.snapshot(account, true); }
        catch (IllegalStateException unavailable) { FileLog.e(unavailable); return new ArrayList<>(); }
        boolean hideArchive = !hiddenOnly && NiagramXfConfig.globalBool("HideArchive",false);
        if (hidden.isEmpty() && !hiddenOnly && excluded == null && !hideArchive) return source;
        ArrayList<TLRPC.Dialog> next = new ArrayList<>();
        for (int i = 0; i < source.size(); i++) {
            TLRPC.Dialog dialog = source.get(i);
            if (dialog == null || excluded != null && excluded.test(dialog.id)) continue;
            if (dialog instanceof TLRPC.TL_dialogFolder) {
                TLRPC.TL_dialogFolder folder = (TLRPC.TL_dialogFolder) dialog;
                if (folder.folder == null || folders == null) continue;
                if (hideArchive && folder.folder.id == 1) continue;
                if (hidden.isEmpty() && !hiddenOnly && excluded == null) { next.add(dialog); continue; }
                ArrayList<TLRPC.Dialog> children = folders.apply(folder.folder.id);
                boolean present = false;
                if (children != null) for (int j = 0; j < children.size(); j++) {
                    TLRPC.Dialog child = children.get(j);
                    if (child != null && !(child instanceof TLRPC.TL_dialogFolder)
                            && (excluded == null || !excluded.test(child.id))
                            && hidden.contains(Long.toString(child.id)) == hiddenOnly) { present = true; break; }
                }
                if (present) next.add(dialog);
            } else if (hidden.contains(Long.toString(dialog.id)) == hiddenOnly) next.add(dialog);
        }
        long owner = config.getClientUserId();
        AccountCache cache = accounts[account];
        if (cache == null || cache.owner != owner) accounts[account] = cache = new AccountCache(owner);
        Projection[] views = cache.sources.get(source);
        if (views == null) {
            if (cache.sources.size() >= 64) cache.sources.clear();
            cache.sources.put(source, views = new Projection[2]);
        }
        int mode = hiddenOnly ? 1 : 0;
        if (views[mode] == null || !views[mode].same(next)) views[mode] = new Projection(next);
        return views[mode].display;
    }
}
