/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.messenger;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import org.telegram.ui.LaunchActivity;

public class OpenChatReceiver extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ApplicationLoader.postInitApplication();
        Intent intent = getIntent();
        final int niagramIntentAccount = intent == null ? UserConfig.selectedAccount : intent.getIntExtra("nr_account", intent.getIntExtra("currentAccount", UserConfig.selectedAccount));
        if (NiagramRestrictedBackground.accept(intent, niagramIntentAccount) == null) { finish(); return; }
        if (intent == null) {
            finish();
            return;
        }
        if (intent.getAction() == null || !intent.getAction().startsWith("com.tmessages.openchat")) {
            finish();
            return;
        }
        try {
            long chatId = intent.getLongExtra("chatId", intent.getIntExtra("chatId", 0));
            long userId = intent.getLongExtra("userId", intent.getIntExtra("userId", 0));
            int encId = intent.getIntExtra("encId", 0);
            if (chatId == 0 && userId == 0 && encId == 0) {
                return;
            }
        } catch (Throwable e) {
            FileLog.e(e);
            return;
        }
        Intent intent2 = new Intent(this, LaunchActivity.class);
        intent2.setAction(intent.getAction());
        intent2.putExtras(intent);
        if (intent.hasExtra("nr_session")) intent2.putExtra("currentAccount", niagramIntentAccount);
        startActivity(intent2);
        finish();

        /*

         */
    }
}
