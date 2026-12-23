package org.telegram.ui;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.NiagramConfig;
import org.telegram.messenger.NiagramDeletedMessages;
import org.telegram.messenger.NiagramRestrictedAccess;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.TextDetailCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EmptyTextProgressView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.util.ArrayList;

/** The archive is local to its owner and does not reload deleted content from Telegram. */
public final class NiagramDeletedMessagesActivity extends BaseFragment {
    private final long archiveDialog;
    public NiagramDeletedMessagesActivity(){this(0);}
    public NiagramDeletedMessagesActivity(long dialog){archiveDialog=dialog;}
    private final ArrayList<NiagramDeletedMessages.Entry> entries = new ArrayList<>();
    private long owner, next;
    private int login, generation;
    private boolean loading;
    private Adapter adapter;
    private EmptyTextProgressView empty;

    @Override public boolean onFragmentCreate() {
        owner = getUserConfig().getClientUserId();
        login = getUserConfig().loginTime;
        return owner > 0 && (archiveDialog==0||!org.telegram.messenger.DialogObject.isEncryptedDialog(archiveDialog)) && NiagramRestrictedAccess.fullUi() && super.onFragmentCreate();
    }

    private boolean owns() {
        return !isFinished && getParentActivity() != null && !SharedConfig.appLocked
                && !SharedConfig.isWaitingForPasscodeEnter && NiagramRestrictedAccess.fullUi()
                && UserConfig.selectedAccount == currentAccount && !NiagramConfig.accountOff(currentAccount)
                && getUserConfig().isClientActivated() && getUserConfig().getClientUserId() == owner
                && getUserConfig().loginTime == login;
    }

    @Override public void onResume() {
        super.onResume();
        if (adapter != null && owns()) {
            generation++;
            loading = false;
            load(0);
        }
    }

    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(LocaleController.getString(R.string.NiagramDeletedArchive)+(archiveDialog==0?"":" · "+("fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"همین گفتگو":"This chat")));
        actionBar.createMenu().addItem(1, R.drawable.msg_delete)
                .setContentDescription(LocaleController.getString(R.string.NiagramDeletedClear));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
                else if (id == 1) confirmClear();
            }
        });
        FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));
        fragmentView = frame;
        RecyclerListView list = new RecyclerListView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        adapter = new Adapter(context);
        list.setAdapter(adapter);
        list.setOnItemClickListener((view, position) -> {
            if (position == entries.size() && next > 0) load(next);
        });
        frame.addView(list, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        empty = new EmptyTextProgressView(context);
        empty.setText(LocaleController.getString(R.string.NiagramDeletedEmpty));
        frame.addView(empty, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        list.setEmptyView(empty);
        empty.showProgress();
        list.post(() -> load(0));
        return fragmentView;
    }

    private void load(long before) {
        if (!owns() || loading) return;
        loading = true;
        final int request = ++generation;
        NiagramDeletedMessages.loadPage(currentAccount, owner, login, before,archiveDialog, page -> {
            if (!owns() || request != generation) return;
            loading = false;
            if (page == null) {
                empty.showTextView();
                BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(R.string.ErrorOccurred)).show();
                return;
            }
            if (before == 0) entries.clear();
            entries.addAll(page.entries);
            next = page.next;
            empty.showTextView();
            adapter.notifyDataSetChanged();
        });
    }

    private void confirmClear() {
        if (!owns() || loading) return;
        showDialog(new AlertDialog.Builder(getParentActivity())
                .setTitle(LocaleController.getString(R.string.NiagramDeletedClear))
                .setMessage(archiveDialog==0?LocaleController.getString(R.string.NiagramDeletedClearConfirm):("fa".equals(LocaleController.getInstance().getCurrentLocale().getLanguage())?"نسخه‌های محلی پیام‌های حذف‌شده و رسانه‌های خصوصیِ ذخیره‌شده فقط از همین گفتگو پاک شوند؟ این کار پیامی را از تلگرام حذف نمی‌کند.":"Delete local deleted-message snapshots and private media copies from this chat only? This does not delete Telegram messages."))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.Delete), (dialog, which) -> {
                    if (!owns() || loading) return;
                    loading = true;
                    int request = ++generation;
                    org.telegram.messenger.Utilities.Callback<Boolean> completed=success -> {
                        if (!owns() || generation != request) return;
                        loading = false;
                        if (Boolean.TRUE.equals(success)) {
                            entries.clear();
                            next = 0;
                            adapter.notifyDataSetChanged();
                            empty.showTextView();
                        } else {
                            BulletinFactory.of(this).createErrorBulletin(LocaleController.getString(R.string.ErrorOccurred)).show();
                        }
                    };
                    if(archiveDialog==0)NiagramDeletedMessages.clear(currentAccount,owner,login,completed);else NiagramDeletedMessages.clearDialog(currentAccount,owner,login,archiveDialog,completed);
                }).create());
    }

    private final class Adapter extends RecyclerListView.SelectionAdapter {
        private final Context context;
        Adapter(Context context) { this.context = context; }
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return holder.getItemViewType() == 1 && !loading;
        }
        @Override public int getItemCount() { return entries.size() + (next > 0 ? 1 : 0); }
        @Override public int getItemViewType(int position) { return position == entries.size() ? 1 : 0; }
        @Override public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int type) {
            View view = type == 1 ? new TextSettingsCell(context)
                    : new TextDetailCell(context, getResourceProvider(), true, true);
            return new RecyclerListView.Holder(view);
        }
        @Override public void onBindViewHolder(RecyclerView.ViewHolder holder, int position) {
            if (holder.getItemViewType() == 1) {
                ((TextSettingsCell) holder.itemView).setText(LocaleController.getString(R.string.NiagramDeletedMore), false);
                return;
            }
            NiagramDeletedMessages.Entry entry = entries.get(position);
            String body = entry.text == null ? "" : entry.text;
            if (entry.attachment) body = LocaleController.getString(R.string.NiagramDeletedAttachment) + "\n" + body;
            String detail = LocaleController.getString(R.string.NiagramDeletedMarker) + " · "
                    + LocaleController.formatDateAudio(entry.removedAt, false) + " · " + entry.dialog + "/" + entry.messageId;
            ((TextDetailCell) holder.itemView).setTextAndValue(body, detail, position + 1 < entries.size());
        }
    }
}
