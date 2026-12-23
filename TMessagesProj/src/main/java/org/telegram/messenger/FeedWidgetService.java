package org.telegram.messenger;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import androidx.core.content.FileProvider;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

public class FeedWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new FeedRemoteViewsFactory(getApplicationContext(), intent);
    }
}

class FeedRemoteViewsFactory implements RemoteViewsService.RemoteViewsFactory, NotificationCenter.NotificationCenterDelegate {

    private ArrayList<MessageObject> messages = new ArrayList<>();
    private Context mContext;
    private volatile NiagramRestrictedBackground.Lease backgroundLease;
    private long dialogId;
    private int classGuid;
    private volatile NiagramRestrictedBackground.Lease pendingLease;
    private AccountInstance accountInstance;
    private CountDownLatch countDownLatch = new CountDownLatch(1);

    public FeedRemoteViewsFactory(Context context, Intent intent) {
        mContext = context;
        backgroundLease = NiagramRestrictedBackground.captureWidget(context, intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID));
        int appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        SharedPreferences preferences = context.getSharedPreferences("shortcut_widget", Activity.MODE_PRIVATE);
        int accountId = preferences.getInt("account" + appWidgetId, -1);
        if (accountId >= 0) {
            dialogId = preferences.getLong("dialogId" + appWidgetId, 0);
            accountInstance = AccountInstance.getInstance(accountId);
        }
    }

    public void onCreate() {
        ApplicationLoader.postInitApplication();
    }

    public void onDestroy() {

    }

    public int getCount() {
        if (!NiagramRestrictedBackground.currentFull(backgroundLease)) return 0;
        return messages.size();
    }

    protected void grantUriAccessToWidget(Context context, Uri uri) {
        Intent intent= new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_HOME);
        List<ResolveInfo> resInfoList = context.getPackageManager().queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY);
        for (ResolveInfo resolveInfo : resInfoList) {
            String packageName = resolveInfo.activityInfo.packageName;
            NiagramRestrictedBackground.grantWidgetUri(backgroundLease, context, packageName, uri);
        }
    }

    public RemoteViews getViewAt(int position) {
        final NiagramRestrictedBackground.Lease lease = backgroundLease;
        if (!NiagramRestrictedBackground.currentFull(lease)) return NiagramRestrictedBackground.blankWidget(mContext);
        RemoteViews result = buildRestrictedCheckedViewAt(position);
        return NiagramRestrictedBackground.currentFull(lease) ? result : NiagramRestrictedBackground.blankWidget(mContext);
    }

    private RemoteViews buildRestrictedCheckedViewAt(int position) {
        MessageObject messageObject = messages.get(position);
        String name;

        RemoteViews rv = new RemoteViews(mContext.getPackageName(), R.layout.feed_widget_item);
        if (messageObject.type == MessageObject.TYPE_TEXT) {
            rv.setTextViewText(R.id.feed_widget_item_text, messageObject.messageText);
            rv.setViewVisibility(R.id.feed_widget_item_text, View.VISIBLE);
        } else {
            if (TextUtils.isEmpty(messageObject.caption)) {
                rv.setViewVisibility(R.id.feed_widget_item_text, View.GONE);
            } else {
                rv.setTextViewText(R.id.feed_widget_item_text, messageObject.caption);
                rv.setViewVisibility(R.id.feed_widget_item_text, View.VISIBLE);
            }
        }

        if (messageObject.photoThumbs == null || messageObject.photoThumbs.isEmpty()) {
            rv.setViewVisibility(R.id.feed_widget_item_image, View.GONE);
        } else {
            TLRPC.PhotoSize size = FileLoader.getClosestPhotoSizeWithSize(messageObject.photoThumbs, AndroidUtilities.getPhotoSize());
            File f = FileLoader.getInstance(UserConfig.selectedAccount).getPathToAttach(size);
            if (f.exists()) {
                rv.setViewVisibility(R.id.feed_widget_item_image, View.VISIBLE);
                Uri uri = FileProvider.getUriForFile(mContext, ApplicationLoader.getApplicationId() + ".provider", f);
                grantUriAccessToWidget(mContext, uri);
                rv.setImageViewUri(R.id.feed_widget_item_image, uri);
            } else {
                rv.setViewVisibility(R.id.feed_widget_item_image, View.GONE);
            }
        }

        Bundle extras = new Bundle();
        extras.putLong("chatId", -messageObject.getDialogId());
        extras.putInt("message_id", messageObject.getId());
        extras.putInt("currentAccount", accountInstance.getCurrentAccount());

        Intent fillInIntent = new Intent();
        fillInIntent.putExtras(extras);
        rv.setOnClickFillInIntent(R.id.shortcut_widget_item, fillInIntent);

        return rv;
    }

    public RemoteViews getLoadingView() {
        return null;
    }

    public int getViewTypeCount() {
        return 1;
    }

    public long getItemId(int position) {
        return position;
    }

    public boolean hasStableIds() {
        return true;
    }

    public void onDataSetChanged() {
        backgroundLease = null;
        final NiagramRestrictedBackground.Lease loadLease = accountInstance == null ? null : NiagramRestrictedBackground.captureFull(accountInstance.getCurrentAccount());
        if (!NiagramRestrictedBackground.currentFull(loadLease)) return;
        if (accountInstance == null || !accountInstance.getUserConfig().isClientActivated()) {
            messages.clear();
            return;
        }
        messages.clear();
        countDownLatch = new CountDownLatch(1);
        AndroidUtilities.runOnUIThread(() -> {
            if (!NiagramRestrictedBackground.currentFull(loadLease)) { countDownLatch.countDown(); return; }
            accountInstance.getNotificationCenter().addWeakObserver(FeedRemoteViewsFactory.this, NotificationCenter.messagesDidLoad);
            classGuid = ConnectionsManager.generateClassGuid();
            pendingLease = loadLease;
            accountInstance.getMessagesController().loadMessages(dialogId, 0, false, 20, 0, 0, true, 0, classGuid, 0, 0, 0, 0, 0, 1, false);
        });
        try {
            countDownLatch.await();
        } catch (Exception e) {
            FileLog.e(e);
        }
    }

    @SuppressWarnings("unchecked")
    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (!NiagramRestrictedBackground.currentFull(pendingLease)) { messages.clear(); countDownLatch.countDown(); return; }
        if (id == NotificationCenter.messagesDidLoad) {
            int guid = (Integer) args[10];
            if (guid == classGuid && NiagramRestrictedBackground.currentFull(pendingLease)) {
                messages.clear();
                ArrayList<MessageObject> messArr = (ArrayList<MessageObject>) args[2];
                messages.addAll(messArr);
                backgroundLease = pendingLease;
                countDownLatch.countDown();
            }
        }
    }
}
