package org.telegram.ui;

import android.Manifest;
import android.annotation.TargetApi;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.voip.VoIPPreNotificationService;
import org.telegram.messenger.voip.VoIPService;
import org.telegram.ui.Components.voip.VoIPHelper;

import java.util.ArrayList;

@TargetApi(23)
public class VoIPPermissionActivity extends Activity {
    private org.telegram.messenger.NiagramRestrictedBackground.Lease niagramOrigin;
    private Intent niagramIntent;
    private VoIPService niagramService;
    private boolean niagramPreCall;

    private boolean niagramCurrentCall() {
        if (!org.telegram.messenger.NiagramRestrictedBackground.currentFull(niagramOrigin)) return false;
        if (!org.telegram.messenger.NiagramRestrictedAccess.featureActive()) return true;
        VoIPService current = VoIPService.getSharedInstance();
        return niagramPreCall ? current == null && VoIPPreNotificationService.niagramAcceptIntent(niagramIntent)
                : current == niagramService && current != null && current.niagramAcceptIntent(niagramIntent);
    }

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
        org.telegram.messenger.ApplicationLoader.postInitApplication();
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            Intent source = getIntent();
            int account = source == null ? org.telegram.messenger.UserConfig.selectedAccount : source.getIntExtra("nr_account", source.getIntExtra("account", org.telegram.messenger.UserConfig.selectedAccount));
            niagramIntent = source == null ? null : new Intent(source);
            niagramOrigin = org.telegram.messenger.NiagramRestrictedBackground.accept(niagramIntent, account);
            niagramService = VoIPService.getSharedInstance();
            niagramPreCall = niagramService == null;
            if (!niagramCurrentCall()) { finish(); return; }
            if (!org.telegram.messenger.NiagramRestrictedBackground.watch(this, new Intent(niagramIntent).putExtra("currentAccount", account))) { finish(); return; }

		final VoIPService service = VoIPService.getSharedInstance();
		final boolean isVideoCall = service != null ?
			service.privateCall != null && service.privateCall.video :
			VoIPPreNotificationService.isVideo();

		ArrayList<String> permissions = new ArrayList<>();
		if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
			permissions.add(Manifest.permission.RECORD_AUDIO);
		}
		if (isVideoCall && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
			permissions.add(Manifest.permission.CAMERA);
		}
		if (!permissions.isEmpty()) {
			try {
				requestPermissions(permissions.toArray(new String[0]), isVideoCall ? 102 : 101);
			} catch (Exception e) {
				FileLog.e(e);
			}
		}
        }
	}

	@Override
	public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) {
            if (!niagramCurrentCall()) { finish(); return; }
		if (requestCode == 101 || requestCode == 102) {
			boolean allGranted = true;
			for (int a = 0; a < grantResults.length; a++) {
				if (grantResults[a] != PackageManager.PERMISSION_GRANTED) {
					allGranted = false;
					break;
				}
			}
			if (grantResults.length > 0 && allGranted) {
				if (VoIPService.getSharedInstance() != null) {
					VoIPService.getSharedInstance().acceptIncomingCall();
				} else {
					VoIPPreNotificationService.answer(this);
				}
				finish();
				if (!org.telegram.messenger.NiagramRestrictedAccess.featureActive()) startActivity(new Intent(this, LaunchActivity.class).setAction("voip"));
			} else {
				if (!shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) {
					if (VoIPService.getSharedInstance() != null) {
						VoIPService.getSharedInstance().declineIncomingCall();
					} else {
						VoIPPreNotificationService.decline(this, VoIPService.DISCARD_REASON_HANGUP);
					}
					VoIPHelper.permissionDenied(this, this::finish, requestCode);
				} else {
					finish();
				}
			}
		}
        }
	}

    @Override protected void onResume() {
        super.onResume();
        synchronized (org.telegram.messenger.NiagramRestrictedAccess.class) { if (!niagramCurrentCall()) finish(); }
    }
    @Override protected void onDestroy() {
        org.telegram.messenger.NiagramRestrictedBackground.unwatch(this);
        super.onDestroy();
    }
}
