package org.telegram.ui;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import org.telegram.ui.Components.voip.VoIPHelper;

public class VoIPFeedbackActivity extends Activity {
    private org.telegram.messenger.NiagramRestrictedBackground.Lease niagramOrigin;
	@Override
	protected void onCreate(Bundle savedInstanceState) {
		getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
		super.onCreate(savedInstanceState);
        org.telegram.messenger.ApplicationLoader.postInitApplication();
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            android.content.Intent origin = getIntent();
            int account = origin == null ? org.telegram.messenger.UserConfig.selectedAccount : origin.getIntExtra("nr_account", origin.getIntExtra("account", org.telegram.messenger.UserConfig.selectedAccount));
            niagramOrigin = org.telegram.messenger.NiagramRestrictedBackground.accept(origin, account);
            if (niagramOrigin == null || (org.telegram.messenger.NiagramRestrictedAccess.featureActive()
                    && (origin.getLongExtra("call_id", 0) == 0 || origin.getStringExtra("nr_call_generation") == null
                    || origin.getStringExtra("nr_call_generation").isEmpty() || origin.getIntExtra("account", account) != account))) { finish(); return; }
            if (!org.telegram.messenger.NiagramRestrictedBackground.watch(this, new android.content.Intent(origin).putExtra("currentAccount", account))) { finish(); return; }

		overridePendingTransition(0, 0);

		setContentView(new View(this));

		VoIPHelper.showRateAlert(this, this::finish, getIntent().getBooleanExtra("call_video", false), getIntent().getLongExtra("call_id", 0), getIntent().getLongExtra("call_access_hash", 0), (org.telegram.messenger.NiagramRestrictedAccess.featureActive() ? account : getIntent().getIntExtra("account", 0)), false, niagramOrigin);
        }
	}

	@Override
	public void finish() {
		super.finish();
		overridePendingTransition(0, 0);
	}

    @Override protected void onResume() {
        super.onResume();
        if (!org.telegram.messenger.NiagramRestrictedBackground.currentFull(niagramOrigin)) finish();
    }
    @Override protected void onDestroy() {
        org.telegram.messenger.NiagramRestrictedBackground.unwatch(this);
        super.onDestroy();
    }
}
